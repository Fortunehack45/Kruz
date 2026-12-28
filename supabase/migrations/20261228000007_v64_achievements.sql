-- v64: Unified Kruz Achievements & Medal System (Difficulty Categories, Stacked Tiers,
-- Server-Side Triggers, Instant Push Integration, Backfill, and v62/v63 Compatibility).

-- 1. Configurable OG cutoff column on singleton public.app_settings
ALTER TABLE public.app_settings
  ADD COLUMN IF NOT EXISTS og_achievement_cutoff timestamptz NOT NULL DEFAULT '2027-03-31T23:59:59Z'::timestamptz;

-- 2. Canonical Achievements Catalog
CREATE TABLE IF NOT EXISTS public.achievements (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  slug text UNIQUE NOT NULL,
  name text NOT NULL,
  category text NOT NULL,
  difficulty text NOT NULL CHECK (difficulty IN ('starter', 'easy', 'medium', 'hard', 'legendary')),
  difficulty_rank integer NOT NULL CHECK (difficulty_rank BETWEEN 1 AND 5),
  description text NOT NULL,
  emblem_key text NOT NULL,
  enamel_top text NOT NULL,
  enamel_bottom text NOT NULL,
  base_rim text NOT NULL CHECK (base_rim IN ('steel', 'bronze', 'silver', 'gold', 'obsidian')),
  is_stacked boolean NOT NULL DEFAULT false,
  tier_thresholds jsonb NOT NULL DEFAULT '[]'::jsonb,
  reward_kz numeric NOT NULL DEFAULT 0,
  sort_order integer NOT NULL DEFAULT 100,
  is_active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_achievements_active_sort
  ON public.achievements (is_active, difficulty_rank ASC, sort_order ASC);

-- 3. Per-user Achievements Progress & Showcase Pins
CREATE TABLE IF NOT EXISTS public.user_achievements (
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  achievement_id uuid NOT NULL REFERENCES public.achievements(id) ON DELETE CASCADE,
  progress integer NOT NULL DEFAULT 0,
  target integer NOT NULL DEFAULT 1,
  tier_level integer NOT NULL DEFAULT 0,
  current_rim text NOT NULL DEFAULT 'locked' CHECK (current_rim IN ('locked', 'steel', 'bronze', 'silver', 'gold', 'obsidian')),
  unlocked_at timestamptz NULL,
  tier_updated_at timestamptz NULL,
  is_pinned boolean NOT NULL DEFAULT false,
  pin_order integer NOT NULL DEFAULT 99,
  earned_meta jsonb NOT NULL DEFAULT '{}'::jsonb,
  notified_tier integer NOT NULL DEFAULT 0,
  updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, achievement_id)
);

CREATE INDEX IF NOT EXISTS idx_user_achievements_profile_pinned
  ON public.user_achievements (user_id, is_pinned DESC, pin_order ASC, unlocked_at DESC NULLS LAST);

CREATE INDEX IF NOT EXISTS idx_user_achievements_unlocked
  ON public.user_achievements (user_id, tier_level)
  WHERE tier_level > 0;

-- 4. Strict RLS (public read of catalog & unlocked badges on non-suspended profiles; zero client writes)
ALTER TABLE public.achievements ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_achievements ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Anyone can read active achievements" ON public.achievements;
CREATE POLICY "Anyone can read active achievements"
  ON public.achievements
  FOR SELECT
  TO anon, authenticated
  USING (is_active = true);

DROP POLICY IF EXISTS "Users can view own achievements progress" ON public.user_achievements;
CREATE POLICY "Users can view own achievements progress"
  ON public.user_achievements
  FOR SELECT
  TO authenticated
  USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "Public can view unlocked achievements on active profiles" ON public.user_achievements;
CREATE POLICY "Public can view unlocked achievements on active profiles"
  ON public.user_achievements
  FOR SELECT
  TO anon, authenticated
  USING (
    tier_level > 0
    AND EXISTS (
      SELECT 1 FROM public.profiles p
      WHERE p.id = user_achievements.user_id
        AND COALESCE(p.account_status, 'active') <> 'suspended'
        AND COALESCE(p.is_banned, false) = false
    )
  );

-- 5. Seed Complete Unified Achievement Catalog (Difficulty-ordered: Starter -> Easy -> Medium -> Hard -> Legendary)
INSERT INTO public.achievements (
  slug, name, category, difficulty, difficulty_rank, description,
  emblem_key, enamel_top, enamel_bottom, base_rim, is_stacked, tier_thresholds, sort_order
)
VALUES
  -- STARTER (Rank 1 — Steel)
  ('freshman', 'Freshman', 'started', 'starter', 1, 'Complete your profile photo, bio, campus, and handle.',
   'freshman', '#475569', '#1E293B', 'steel', false,
   '[{"tier":1,"label":"x1","threshold":1,"rim":"steel","title":"Freshman"}]'::jsonb, 10),
  ('ice_breaker', 'Ice Breaker', 'started', 'starter', 1, 'Publish your first post, Squad thread, or Reel.',
   'spark', '#FF6A45', '#B52E10', 'steel', false,
   '[{"tier":1,"label":"x1","threshold":1,"rim":"steel","title":"Ice Breaker"}]'::jsonb, 20),
  ('first_word', 'First Word', 'started', 'starter', 1, 'Leave your first reply or comment on someone else''s post.',
   'chat', '#0F766E', '#134E4A', 'steel', false,
   '[{"tier":1,"label":"x1","threshold":1,"rim":"steel","title":"First Word"}]'::jsonb, 30),
  ('squad_up', 'Squad Up', 'squads', 'starter', 1, 'Join your first Squad community.',
   'squad', '#6366F1', '#3730A3', 'steel', false,
   '[{"tier":1,"label":"x1","threshold":1,"rim":"steel","title":"Squad Up"}]'::jsonb, 40),
  ('storyteller', 'Storyteller', 'live', 'starter', 1, 'Post your first Story on Kruz.',
   'camera', '#0EA5E9', '#0369A1', 'steel', false,
   '[{"tier":1,"label":"x1","threshold":1,"rim":"steel","title":"Storyteller"}]'::jsonb, 50),
  ('mic_check', 'Mic Check', 'live', 'starter', 1, 'Join a live audio Space as a listener or speaker.',
   'mic', '#2563EB', '#1E3A8A', 'steel', false,
   '[{"tier":1,"label":"x1","threshold":1,"rim":"steel","title":"Mic Check"}]'::jsonb, 60),

  -- EASY (Rank 2 — Bronze)
  ('social_butterfly', 'Social Butterfly', 'started', 'easy', 2, 'Follow 10 accounts on Kruz.',
   'users_plus', '#3B82F6', '#1E40AF', 'bronze', false,
   '[{"tier":1,"label":"x1","threshold":10,"rim":"bronze","title":"Social Butterfly"}]'::jsonb, 110),
  ('community_explorer', 'Community Explorer', 'squads', 'easy', 2, 'Join 5 different Squad communities.',
   'compass', '#7C3AED', '#4C1D95', 'bronze', false,
   '[{"tier":1,"label":"x1","threshold":5,"rim":"bronze","title":"Community Explorer"}]'::jsonb, 120),
  ('streak_flame', 'Streak Flame', 'streaks', 'easy', 2, 'Keep an active daily streak across posts, replies, or KZ check-ins.',
   'streak', '#FF6A45', '#B52E10', 'bronze', true,
   '[{"tier":1,"label":"x1","threshold":5,"rim":"steel","title":"5-Day Spark"},{"tier":2,"label":"x2","threshold":20,"rim":"bronze","title":"Campus Regular"},{"tier":3,"label":"x3","threshold":30,"rim":"silver","title":"Monthly Fixture"},{"tier":4,"label":"x4","threshold":365,"rim":"gold","title":"Campus Legend"}]'::jsonb, 130),
  ('first_supporter', 'First Supporter', 'creator', 'easy', 2, 'Send your first tip or P2P wallet transfer to a friend.',
   'heart', '#E11D48', '#881337', 'bronze', false,
   '[{"tier":1,"label":"x1","threshold":1,"rim":"bronze","title":"First Supporter"}]'::jsonb, 140),
  ('on_air', 'On Air', 'live', 'easy', 2, 'Host your first live audio Space on Kruz.',
   'mic', '#0EA5E9', '#0369A1', 'bronze', false,
   '[{"tier":1,"label":"x1","threshold":1,"rim":"bronze","title":"On Air"}]'::jsonb, 150),

  -- MEDIUM (Rank 3 — Silver)
  ('conversation_starter', 'Conversation Starter', 'squads', 'medium', 3, 'Have a single post receive 25 replies from unique users.',
   'chat', '#0D9488', '#115E59', 'silver', false,
   '[{"tier":1,"label":"x1","threshold":25,"rim":"silver","title":"Conversation Starter"}]'::jsonb, 210),
  ('viral_reach', 'Going Viral', 'engagement', 'medium', 3, 'Earn likes, upvotes, and qualified views on a single post or Reel.',
   'viral', '#EC4899', '#9D174D', 'silver', true,
   '[{"tier":1,"label":"x1","threshold":10,"rim":"steel","title":"First Applause"},{"tier":2,"label":"x2","threshold":100,"rim":"bronze","title":"Crowd Pleaser"},{"tier":3,"label":"x3","threshold":1000,"rim":"silver","title":"Going Viral"},{"tier":4,"label":"x4","threshold":10000,"rim":"gold","title":"Breakout Star"}]'::jsonb, 220),
  ('main_character', 'Main Character', 'live', 'medium', 3, 'Share Stories across 10 different days.',
   'camera', '#8B5CF6', '#4C1D95', 'silver', false,
   '[{"tier":1,"label":"x1","threshold":10,"rim":"silver","title":"Main Character"}]'::jsonb, 230),
  ('vibe_connector', 'Vibe Connector', 'live', 'medium', 3, 'Complete 5 Vibe matches with at least one message exchanged.',
   'spark', '#6366F1', '#312E81', 'silver', false,
   '[{"tier":1,"label":"x1","threshold":5,"rim":"silver","title":"Vibe Connector"}]'::jsonb, 240),
  ('head_turner', 'Head Turner', 'special', 'medium', 3, 'Receive 100 unique profile visits.',
   'eye', '#0D9488', '#115E59', 'silver', false,
   '[{"tier":1,"label":"x1","threshold":100,"rim":"silver","title":"Head Turner"}]'::jsonb, 250),
  ('early_backer', 'Early Backer', 'creator', 'medium', 3, 'Buy shares in a post on the Post Market.',
   'trend', '#10B981', '#065F46', 'silver', false,
   '[{"tier":1,"label":"x1","threshold":1,"rim":"silver","title":"Early Backer"}]'::jsonb, 260),
  ('tipped', 'Tipped!', 'creator', 'medium', 3, 'Receive real tips directly from fellow Kruz users.',
   'coin', '#16A34A', '#14532D', 'silver', true,
   '[{"tier":1,"label":"x1","threshold":1,"rim":"bronze","title":"First Tip"},{"tier":2,"label":"x2","threshold":5,"rim":"silver","title":"Tipped x2"},{"tier":3,"label":"x3","threshold":25,"rim":"gold","title":"Tipped x3"}]'::jsonb, 270),
  ('verified', 'Verified', 'creator', 'medium', 3, 'Hold an active Verified, Organization, or Gov badge on Kruz.',
   'verified', '#2563EB', '#1E3A8A', 'silver', false,
   '[{"tier":1,"label":"x1","threshold":1,"rim":"silver","title":"Verified"}]'::jsonb, 280),

  -- HARD (Rank 4 — Gold)
  ('squad_builder', 'Campus Mayor', 'squads', 'hard', 4, 'Build a Squad community that attracts real members.',
   'crown', '#7C3AED', '#4C1D95', 'gold', true,
   '[{"tier":1,"label":"x1","threshold":10,"rim":"bronze","title":"Founder"},{"tier":2,"label":"x2","threshold":100,"rim":"gold","title":"Campus Mayor"}]'::jsonb, 310),
  ('debate_driver', 'Debate Driver', 'squads', 'hard', 4, 'Leave 100 replies or comments across Squad discussions.',
   'chat', '#0F766E', '#134E4A', 'gold', false,
   '[{"tier":1,"label":"x1","threshold":100,"rim":"gold","title":"Debate Driver"}]'::jsonb, 320),
  ('full_house_story', 'Full House Story', 'live', 'hard', 4, 'Have a single Story reach 100 unique viewers.',
   'eye', '#F97316', '#9A3412', 'gold', false,
   '[{"tier":1,"label":"x1","threshold":100,"rim":"gold","title":"Full House Story"}]'::jsonb, 330),
  ('stage_presence', 'Stage Presence', 'live', 'hard', 4, 'Host a Space with 25+ peak listeners or save 5 recorded replays.',
   'mic', '#EA580C', '#7C2D12', 'gold', false,
   '[{"tier":1,"label":"x1","threshold":25,"rim":"gold","title":"Stage Presence"}]'::jsonb, 340),
  ('creator_unlocked', 'Creator Unlocked', 'creator', 'hard', 4, 'Activate Creator Tips (Tier 1) or Content Rewards (Tier 2).',
   'star', '#D97706', '#78350F', 'gold', false,
   '[{"tier":1,"label":"x1","threshold":1,"rim":"gold","title":"Creator Unlocked"}]'::jsonb, 350),
  ('karma_pillar', 'Karma Pillar', 'engagement', 'hard', 4, 'Build lasting Karma and influence across Kruz.',
   'star', '#D97706', '#78350F', 'gold', true,
   '[{"tier":1,"label":"x1","threshold":500,"rim":"bronze","title":"Karma Climber"},{"tier":2,"label":"x2","threshold":5000,"rim":"silver","title":"Karma Heavyweight"},{"tier":3,"label":"x3","threshold":25000,"rim":"gold","title":"Campus Star"}]'::jsonb, 360),
  ('good_standing', 'Good Standing', 'special', 'hard', 4, 'Stay active for 90+ days with zero bans or restrictions.',
   'shield_check', '#16A34A', '#14532D', 'gold', false,
   '[{"tier":1,"label":"x1","threshold":90,"rim":"gold","title":"Good Standing"}]'::jsonb, 370),

  -- LEGENDARY (Rank 5 — Obsidian Gold / Gold)
  ('og_member', 'OG Member', 'special', 'legendary', 5, 'Joined Kruz during the founding campus launch window.',
   'og', '#26231F', '#11100E', 'obsidian', false,
   '[{"tier":1,"label":"x1","threshold":1,"rim":"obsidian","title":"OG Member"}]'::jsonb, 410),
  ('top_contributor', 'Top Contributor', 'squads', 'legendary', 5, 'Rank in the top 5% of Karma earners inside an active Squad.',
   'squad', '#6366F1', '#3730A3', 'gold', false,
   '[{"tier":1,"label":"x1","threshold":1,"rim":"gold","title":"Top Contributor"}]'::jsonb, 420),
  ('patron_favorite', 'Patron Favorite', 'creator', 'legendary', 5, 'Reach 10 active paid creator subscribers.',
   'crown', '#B45309', '#451A03', 'obsidian', false,
   '[{"tier":1,"label":"x1","threshold":10,"rim":"obsidian","title":"Patron Favorite"}]'::jsonb, 430)
ON CONFLICT (slug) DO UPDATE SET
  name = EXCLUDED.name,
  category = EXCLUDED.category,
  difficulty = EXCLUDED.difficulty,
  difficulty_rank = EXCLUDED.difficulty_rank,
  description = EXCLUDED.description,
  emblem_key = EXCLUDED.emblem_key,
  enamel_top = EXCLUDED.enamel_top,
  enamel_bottom = EXCLUDED.enamel_bottom,
  base_rim = EXCLUDED.base_rim,
  is_stacked = EXCLUDED.is_stacked,
  tier_thresholds = EXCLUDED.tier_thresholds,
  sort_order = EXCLUDED.sort_order,
  is_active = true;

-- 6. Extend private.enqueue_kruz_notification(...) to route 'achievement' -> 'account_alerts'
--    (Preserves every existing kind, preference check, and push_outbox instant FCM path!)
DO $$
DECLARE
  v_def text;
BEGIN
  SELECT pg_get_functiondef('private.enqueue_kruz_notification(uuid,uuid,text,text,text,text,uuid,text,jsonb)'::regprocedure)
    INTO v_def;
  IF v_def IS NOT NULL AND position('''achievement''' in v_def) = 0 THEN
    v_def := replace(
      v_def,
      'WHEN ''account'' THEN ''account_alerts''',
      'WHEN ''account'' THEN ''account_alerts''' || E'\n    WHEN ''achievement'' THEN ''account_alerts'''
    );
    v_def := replace(
      v_def,
      'ELSIF v_kind IN (''verification'', ''affiliate'', ''account'') THEN',
      'ELSIF v_kind IN (''verification'', ''affiliate'', ''account'', ''achievement'') THEN'
    );
    EXECUTE v_def;
  END IF;
END $$;

-- 7. Internal Upsert Helper for one achievement evaluation
CREATE OR REPLACE FUNCTION private.upsert_achievement_progress(
  p_user_id uuid,
  p_slug text,
  p_progress integer,
  p_earned_meta jsonb DEFAULT '{}'::jsonb,
  p_notify boolean DEFAULT true
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_ach public.achievements%ROWTYPE;
  v_existing public.user_achievements%ROWTYPE;
  v_has_existing boolean := false;
  v_new_tier integer := 0;
  v_new_rim text := 'locked';
  v_new_target integer := 1;
  v_next_threshold integer := NULL;
  v_unlocked_title text;
  v_elem jsonb;
  v_thr integer;
  v_tier integer;
  v_rim text;
  v_handle text;
  v_prog integer := GREATEST(0, COALESCE(p_progress, 0));
  v_reward numeric := 0;
BEGIN
  SELECT * INTO v_ach
  FROM public.achievements
  WHERE slug = p_slug AND is_active = true
  LIMIT 1;
  IF NOT FOUND THEN RETURN; END IF;

  v_unlocked_title := v_ach.name;

  -- Walk tier thresholds ascending
  FOR v_elem IN
    SELECT value FROM jsonb_array_elements(v_ach.tier_thresholds)
    ORDER BY (value ->> 'tier')::integer ASC
  LOOP
    v_tier := COALESCE((v_elem ->> 'tier')::integer, 1);
    v_thr := COALESCE((v_elem ->> 'threshold')::integer, 1);
    v_rim := COALESCE(NULLIF(v_elem ->> 'rim', ''), v_ach.base_rim);
    IF v_prog >= v_thr THEN
      v_new_tier := v_tier;
      v_new_rim := v_rim;
      v_new_target := v_thr;
      v_unlocked_title := COALESCE(NULLIF(v_elem ->> 'title', ''), v_ach.name);
    ELSIF v_next_threshold IS NULL THEN
      v_next_threshold := v_thr;
    END IF;
  END LOOP;

  IF v_next_threshold IS NOT NULL THEN
    v_new_target := v_next_threshold;
  END IF;

  SELECT * INTO v_existing
  FROM public.user_achievements
  WHERE user_id = p_user_id AND achievement_id = v_ach.id;
  v_has_existing := FOUND;

  -- Never downgrade an already earned tier
  IF v_has_existing AND v_existing.tier_level > v_new_tier THEN
    v_new_tier := v_existing.tier_level;
    v_new_rim := v_existing.current_rim;
  END IF;
  IF v_has_existing AND v_existing.progress > v_prog THEN
    v_prog := v_existing.progress;
  END IF;

  INSERT INTO public.user_achievements (
    user_id, achievement_id, progress, target, tier_level, current_rim,
    unlocked_at, tier_updated_at, earned_meta, notified_tier, updated_at
  )
  VALUES (
    p_user_id, v_ach.id, v_prog, GREATEST(1, v_new_target), v_new_tier, v_new_rim,
    CASE WHEN v_new_tier > 0 THEN now() ELSE NULL END,
    CASE WHEN v_new_tier > 0 THEN now() ELSE NULL END,
    COALESCE(p_earned_meta, '{}'::jsonb),
    v_new_tier,
    now()
  )
  ON CONFLICT (user_id, achievement_id) DO UPDATE SET
    progress = GREATEST(public.user_achievements.progress, EXCLUDED.progress),
    target = EXCLUDED.target,
    tier_level = GREATEST(public.user_achievements.tier_level, EXCLUDED.tier_level),
    current_rim = CASE WHEN EXCLUDED.tier_level >= public.user_achievements.tier_level THEN EXCLUDED.current_rim ELSE public.user_achievements.current_rim END,
    unlocked_at = COALESCE(public.user_achievements.unlocked_at, EXCLUDED.unlocked_at),
    tier_updated_at = CASE WHEN EXCLUDED.tier_level > public.user_achievements.tier_level THEN now() ELSE public.user_achievements.tier_updated_at END,
    earned_meta = CASE WHEN jsonb_typeof(EXCLUDED.earned_meta) = 'object' AND EXCLUDED.earned_meta <> '{}'::jsonb THEN EXCLUDED.earned_meta ELSE public.user_achievements.earned_meta END,
    notified_tier = CASE WHEN p_notify THEN GREATEST(public.user_achievements.notified_tier, EXCLUDED.tier_level) ELSE GREATEST(public.user_achievements.notified_tier, EXCLUDED.tier_level) END,
    updated_at = now();

  -- Notify & optionally grant KZ reward only on genuine NEW tier unlocks
  IF p_notify AND v_new_tier > COALESCE(v_existing.notified_tier, 0) THEN
    SELECT handle INTO v_handle FROM public.profiles WHERE id = p_user_id;

    v_reward := COALESCE(v_ach.reward_kz, 0);
    IF v_reward > 0 THEN
      PERFORM set_config('app.kruz_trusted_profile_write', '1', true);
      UPDATE public.profiles
      SET kz_balance = COALESCE(kz_balance, 0) + v_reward,
          lifetime_earned_kz = COALESCE(lifetime_earned_kz, 0) + v_reward
      WHERE id = p_user_id;
      INSERT INTO public.wallet_transactions (user_id, title, subtitle, amount_kz, category, status)
      VALUES (p_user_id, 'Achievement unlocked: ' || v_unlocked_title, 'Kruz milestone bonus', v_reward, 'claims', 'completed');
    END IF;

    PERFORM private.enqueue_kruz_notification(
      p_user_id => p_user_id,
      p_actor_id => NULL,
      p_kind => 'achievement',
      p_title => 'Achievement unlocked: ' || v_unlocked_title,
      p_body => v_ach.description,
      p_target_tab => 'profile',
      p_target_post_id => NULL,
      p_channel => 'kruz_social',
      p_extra => jsonb_build_object(
        'achievement_slug', v_ach.slug,
        'tier_level', v_new_tier,
        'rim', v_new_rim,
        'handle', COALESCE(v_handle, ''),
        'deep_link', 'kruz://u/' || COALESCE(v_handle, '') || '/achievements/' || v_ach.slug
      )
    );
  END IF;
END;
$$;

REVOKE ALL ON FUNCTION private.upsert_achievement_progress(uuid, text, integer, jsonb, boolean) FROM PUBLIC, anon, authenticated;

-- 8. Core Server-Side Evaluator (Safe, Anti-Farming, v63 Moderation Guarded)
CREATE OR REPLACE FUNCTION private.evaluate_user_achievements(
  p_user_id uuid,
  p_categories text[] DEFAULT NULL,
  p_notify boolean DEFAULT true
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_prof public.profiles%ROWTYPE;
  v_og_cutoff timestamptz;
  v_val integer;
  v_val2 integer;
  v_days integer;
  v_all boolean := (p_categories IS NULL OR array_length(p_categories, 1) IS NULL);
BEGIN
  IF p_user_id IS NULL THEN RETURN; END IF;

  SELECT * INTO v_prof FROM public.profiles WHERE id = p_user_id;
  IF NOT FOUND THEN RETURN; END IF;

  -- Suspended accounts cannot unlock/farm new achievements (existing earned badges remain preserved)
  IF COALESCE(v_prof.account_status, 'active') = 'suspended' OR COALESCE(v_prof.is_banned, false) THEN
    RETURN;
  END IF;

  -- STARTER & STARTED
  IF v_all OR 'started' = ANY(p_categories) THEN
    v_val := CASE WHEN (
      NULLIF(btrim(COALESCE(v_prof.avatar_url, '')), '') IS NOT NULL
      AND NULLIF(btrim(COALESCE(v_prof.bio, '')), '') IS NOT NULL
      AND NULLIF(btrim(COALESCE(v_prof.campus, '')), '') IS NOT NULL
      AND NULLIF(btrim(COALESCE(v_prof.handle, '')), '') IS NOT NULL
    ) THEN 1 ELSE 0 END;
    PERFORM private.upsert_achievement_progress(p_user_id, 'freshman', v_val, '{}'::jsonb, p_notify);

    SELECT COUNT(*)::integer INTO v_val FROM public.posts WHERE author_id = p_user_id;
    PERFORM private.upsert_achievement_progress(p_user_id, 'ice_breaker', v_val, '{}'::jsonb, p_notify);

    SELECT COUNT(*)::integer INTO v_val
    FROM public.post_comments c
    JOIN public.posts p ON p.id = c.post_id
    WHERE c.author_id = p_user_id AND p.author_id <> p_user_id;
    PERFORM private.upsert_achievement_progress(p_user_id, 'first_word', v_val, '{}'::jsonb, p_notify);

    SELECT COUNT(*)::integer INTO v_val FROM public.follows WHERE follower_id = p_user_id;
    PERFORM private.upsert_achievement_progress(p_user_id, 'social_butterfly', v_val, '{}'::jsonb, p_notify);
  END IF;

  -- STREAKS
  IF v_all OR 'streaks' = ANY(p_categories) THEN
    PERFORM private.upsert_achievement_progress(
      p_user_id, 'streak_flame', COALESCE(v_prof.streak_count, 0),
      jsonb_build_object('streak', COALESCE(v_prof.streak_count, 0)), p_notify
    );
  END IF;

  -- SQUADS & COMMUNITIES
  IF v_all OR 'squads' = ANY(p_categories) THEN
    SELECT COUNT(DISTINCT community_slug)::integer INTO v_val
    FROM public.community_members WHERE user_id = p_user_id;
    PERFORM private.upsert_achievement_progress(p_user_id, 'squad_up', v_val, '{}'::jsonb, p_notify);
    PERFORM private.upsert_achievement_progress(p_user_id, 'community_explorer', v_val, '{}'::jsonb, p_notify);

    SELECT COALESCE(MAX(c.members_count), 0)::integer INTO v_val
    FROM public.communities c WHERE c.creator_id = p_user_id;
    PERFORM private.upsert_achievement_progress(p_user_id, 'squad_builder', v_val, jsonb_build_object('members', v_val), p_notify);

    SELECT COALESCE(MAX(sub.cnt), 0)::integer INTO v_val
    FROM (
      SELECT COUNT(DISTINCT c.author_id)::integer AS cnt
      FROM public.post_comments c
      JOIN public.posts p ON p.id = c.post_id
      WHERE p.author_id = p_user_id AND c.author_id <> p_user_id
      GROUP BY c.post_id
    ) sub;
    PERFORM private.upsert_achievement_progress(p_user_id, 'conversation_starter', v_val, '{}'::jsonb, p_notify);

    SELECT COUNT(*)::integer INTO v_val
    FROM public.post_comments c
    JOIN public.posts p ON p.id = c.post_id
    WHERE c.author_id = p_user_id AND p.kind = 'squad';
    PERFORM private.upsert_achievement_progress(p_user_id, 'debate_driver', v_val, '{}'::jsonb, p_notify);

    -- Top Contributor: top 5% karma_score inside any joined community with >= 10 members (or top 1 in active squad)
    v_val := 0;
    IF COALESCE(v_prof.karma_score, 0) >= 50 AND EXISTS (
      SELECT 1
      FROM public.community_members cm
      JOIN public.communities co ON co.slug = cm.community_slug
      WHERE cm.user_id = p_user_id
        AND co.members_count >= 10
        AND COALESCE(v_prof.karma_score, 0) >= COALESCE((
          SELECT percentile_disc(0.95) WITHIN GROUP (ORDER BY pr.karma_score)
          FROM public.community_members cm2
          JOIN public.profiles pr ON pr.id = cm2.user_id
          WHERE cm2.community_slug = cm.community_slug
        ), 999999)
    ) THEN
      v_val := 1;
    END IF;
    PERFORM private.upsert_achievement_progress(p_user_id, 'top_contributor', v_val, '{}'::jsonb, p_notify);
  END IF;

  -- ENGAGEMENT, REELS & KARMA
  IF v_all OR 'engagement' = ANY(p_categories) THEN
    SELECT GREATEST(
      COALESCE((
        SELECT MAX(sub.cnt) FROM (
          SELECT COUNT(DISTINCT pe.user_id)::integer AS cnt
          FROM public.post_engagements pe
          JOIN public.posts p ON p.id = pe.post_id
          WHERE p.author_id = p_user_id AND pe.user_id <> p_user_id AND pe.kind = 'like'
          GROUP BY pe.post_id
        ) sub
      ), 0),
      COALESCE((
        SELECT MAX(sub.cnt) FROM (
          SELECT COUNT(DISTINCT sv.user_id)::integer AS cnt
          FROM public.squad_votes sv
          JOIN public.posts p ON p.id = sv.post_id
          WHERE p.author_id = p_user_id AND sv.user_id <> p_user_id AND sv.vote = 1
          GROUP BY sv.post_id
        ) sub
      ), 0)
    )::integer INTO v_val;

    SELECT COALESCE(MAX(sub.cnt), 0)::integer INTO v_val2
    FROM (
      SELECT COUNT(DISTINCT pqv.viewer_id)::integer AS cnt
      FROM public.post_qualified_views pqv
      JOIN public.posts p ON p.id = pqv.post_id
      WHERE p.author_id = p_user_id AND pqv.viewer_id <> p_user_id
      GROUP BY pqv.post_id
    ) sub;

    -- Map 10K qualified views directly to tier 4 threshold (10000)
    PERFORM private.upsert_achievement_progress(
      p_user_id, 'viral_reach', GREATEST(v_val, CASE WHEN v_val2 >= 10000 THEN 10000 ELSE 0 END),
      jsonb_build_object('peak_likes', v_val, 'peak_views', v_val2), p_notify
    );

    -- Karma pillar (also grants tier 3 if followers_count >= 1000)
    v_val := GREATEST(
      COALESCE(v_prof.karma_score, 0),
      CASE WHEN COALESCE(v_prof.followers_count, 0) >= 1000 THEN 25000 ELSE 0 END
    );
    PERFORM private.upsert_achievement_progress(p_user_id, 'karma_pillar', v_val, jsonb_build_object('karma', COALESCE(v_prof.karma_score, 0)), p_notify);
  END IF;

  -- STORIES, SPACES & VIBE
  IF v_all OR 'live' = ANY(p_categories) THEN
    SELECT COUNT(DISTINCT (created_at AT TIME ZONE 'UTC')::date)::integer INTO v_val
    FROM public.stories WHERE author_id = p_user_id;
    PERFORM private.upsert_achievement_progress(p_user_id, 'storyteller', v_val, '{}'::jsonb, p_notify);
    PERFORM private.upsert_achievement_progress(p_user_id, 'main_character', v_val, '{}'::jsonb, p_notify);

    SELECT COALESCE(MAX(sub.cnt), 0)::integer INTO v_val
    FROM (
      SELECT COUNT(DISTINCT sv.viewer_id)::integer AS cnt
      FROM public.story_views sv
      JOIN public.stories st ON st.id = sv.story_id
      WHERE st.author_id = p_user_id AND sv.viewer_id <> p_user_id
      GROUP BY sv.story_id
    ) sub;
    PERFORM private.upsert_achievement_progress(p_user_id, 'full_house_story', v_val, '{}'::jsonb, p_notify);

    SELECT COUNT(DISTINCT space_id)::integer INTO v_val
    FROM public.space_participants WHERE user_id = p_user_id;
    PERFORM private.upsert_achievement_progress(p_user_id, 'mic_check', v_val, '{}'::jsonb, p_notify);

    SELECT COUNT(*)::integer INTO v_val FROM public.audio_spaces WHERE host_id = p_user_id;
    PERFORM private.upsert_achievement_progress(p_user_id, 'on_air', v_val, '{}'::jsonb, p_notify);

    SELECT GREATEST(
      COALESCE((SELECT MAX(peak_listeners)::integer FROM public.audio_spaces WHERE host_id = p_user_id), 0),
      CASE WHEN (SELECT COUNT(*)::integer FROM public.audio_spaces WHERE host_id = p_user_id AND NULLIF(btrim(COALESCE(audio_url, '')), '') IS NOT NULL) >= 5 THEN 25 ELSE 0 END
    )::integer INTO v_val;
    PERFORM private.upsert_achievement_progress(p_user_id, 'stage_presence', v_val, '{}'::jsonb, p_notify);

    SELECT COUNT(DISTINCT vs.id)::integer INTO v_val
    FROM public.vibe_sessions vs
    WHERE (vs.user_a = p_user_id OR vs.user_b = p_user_id)
      AND EXISTS (SELECT 1 FROM public.vibe_messages vm WHERE vm.session_id = vs.id AND vm.sender_id = p_user_id);
    PERFORM private.upsert_achievement_progress(p_user_id, 'vibe_connector', v_val, '{}'::jsonb, p_notify);
  END IF;

  -- CREATOR, WALLET & POST MARKET
  IF v_all OR 'creator' = ANY(p_categories) THEN
    v_val := CASE WHEN COALESCE(v_prof.account_tier, 'free') <> 'free' THEN 1 ELSE 0 END;
    PERFORM private.upsert_achievement_progress(p_user_id, 'verified', v_val, '{}'::jsonb, p_notify);

    SELECT (
      (SELECT COUNT(*)::integer FROM public.wallet_p2p_transfers WHERE sender_id = p_user_id) +
      (SELECT COUNT(*)::integer FROM public.creator_earnings_ledger WHERE entry_type = 'tip' AND (metadata ->> 'sender_id') = p_user_id::text)
    )::integer INTO v_val;
    PERFORM private.upsert_achievement_progress(p_user_id, 'first_supporter', v_val, '{}'::jsonb, p_notify);

    SELECT COUNT(*)::integer INTO v_val
    FROM public.creator_earnings_ledger WHERE user_id = p_user_id AND entry_type = 'tip';
    PERFORM private.upsert_achievement_progress(p_user_id, 'tipped', v_val, '{}'::jsonb, p_notify);

    v_val := CASE WHEN EXISTS (
      SELECT 1 FROM public.creator_monetization_profiles
      WHERE user_id = p_user_id AND (COALESCE(tips_enabled, false) OR COALESCE(rewards_enabled, false))
    ) THEN 1 ELSE 0 END;
    PERFORM private.upsert_achievement_progress(p_user_id, 'creator_unlocked', v_val, '{}'::jsonb, p_notify);

    SELECT COUNT(DISTINCT subscriber_id)::integer INTO v_val
    FROM public.creator_subscriptions WHERE creator_id = p_user_id AND status = 'active';
    PERFORM private.upsert_achievement_progress(p_user_id, 'patron_favorite', v_val, '{}'::jsonb, p_notify);

    SELECT COUNT(*)::integer INTO v_val
    FROM public.market_trades WHERE user_id = p_user_id AND lower(COALESCE(side, '')) = 'buy';
    PERFORM private.upsert_achievement_progress(p_user_id, 'early_backer', v_val, '{}'::jsonb, p_notify);
  END IF;

  -- SPECIAL & OG
  IF v_all OR 'special' = ANY(p_categories) THEN
    SELECT COALESCE(og_achievement_cutoff, '2027-03-31T23:59:59Z'::timestamptz)
      INTO v_og_cutoff FROM public.app_settings LIMIT 1;
    v_og_cutoff := COALESCE(v_og_cutoff, '2027-03-31T23:59:59Z'::timestamptz);

    v_val := CASE WHEN v_prof.created_at <= v_og_cutoff THEN 1 ELSE 0 END;
    PERFORM private.upsert_achievement_progress(p_user_id, 'og_member', v_val, jsonb_build_object('joined', to_char(v_prof.created_at AT TIME ZONE 'UTC', 'DD Mon YYYY')), p_notify);

    SELECT COUNT(DISTINCT visitor_id)::integer INTO v_val
    FROM public.profile_visits WHERE profile_id = p_user_id AND visitor_id <> p_user_id;
    PERFORM private.upsert_achievement_progress(p_user_id, 'head_turner', v_val, '{}'::jsonb, p_notify);

    v_days := CASE
      WHEN COALESCE(v_prof.account_status, 'active') = 'active' AND NOT COALESCE(v_prof.is_banned, false)
        THEN GREATEST(0, EXTRACT(DAY FROM (now() - v_prof.created_at))::integer)
      ELSE 0
    END;
    PERFORM private.upsert_achievement_progress(p_user_id, 'good_standing', v_days, '{}'::jsonb, p_notify);
  END IF;
END;
$$;

REVOKE ALL ON FUNCTION private.evaluate_user_achievements(uuid, text[], boolean) FROM PUBLIC, anon, authenticated;

-- 9. Lightweight Category-Scoped Triggers (Fast & Exception-Safe)
CREATE OR REPLACE FUNCTION private.trg_eval_achievements_safe()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid;
  v_cats text[];
BEGIN
  BEGIN
    CASE TG_TABLE_NAME
      WHEN 'profiles' THEN
        v_uid := NEW.id;
        v_cats := ARRAY['started', 'streaks', 'engagement', 'creator', 'special'];
      WHEN 'posts' THEN
        v_uid := NEW.author_id;
        v_cats := ARRAY['started'];
      WHEN 'post_comments' THEN
        v_uid := NEW.author_id;
        v_cats := ARRAY['started', 'squads'];
        -- Also refresh post author for conversation_starter
        PERFORM private.evaluate_user_achievements(
          (SELECT author_id FROM public.posts WHERE id = NEW.post_id),
          ARRAY['squads'], true
        );
      WHEN 'post_engagements' THEN
        IF lower(COALESCE(NEW.kind, '')) = 'like' THEN
          SELECT author_id INTO v_uid FROM public.posts WHERE id = NEW.post_id;
          v_cats := ARRAY['engagement'];
        END IF;
      WHEN 'squad_votes' THEN
        IF NEW.vote = 1 THEN
          SELECT author_id INTO v_uid FROM public.posts WHERE id = NEW.post_id;
          v_cats := ARRAY['engagement'];
        END IF;
      WHEN 'follows' THEN
        PERFORM private.evaluate_user_achievements(NEW.follower_id, ARRAY['started'], true);
        v_uid := NEW.followee_id;
        v_cats := ARRAY['engagement'];
      WHEN 'community_members' THEN
        PERFORM private.evaluate_user_achievements(NEW.user_id, ARRAY['squads'], true);
        SELECT creator_id INTO v_uid FROM public.communities WHERE slug = NEW.community_slug;
        v_cats := ARRAY['squads'];
      WHEN 'stories' THEN
        v_uid := NEW.author_id;
        v_cats := ARRAY['live'];
      WHEN 'story_views' THEN
        SELECT author_id INTO v_uid FROM public.stories WHERE id = NEW.story_id;
        v_cats := ARRAY['live'];
      WHEN 'audio_spaces' THEN
        v_uid := NEW.host_id;
        v_cats := ARRAY['live'];
      WHEN 'space_participants' THEN
        v_uid := NEW.user_id;
        v_cats := ARRAY['live'];
      WHEN 'vibe_messages' THEN
        v_uid := NEW.sender_id;
        v_cats := ARRAY['live'];
      WHEN 'profile_visits' THEN
        v_uid := NEW.profile_id;
        v_cats := ARRAY['special'];
      WHEN 'wallet_p2p_transfers' THEN
        v_uid := NEW.sender_id;
        v_cats := ARRAY['creator'];
      WHEN 'creator_earnings_ledger' THEN
        v_uid := NEW.user_id;
        v_cats := ARRAY['creator'];
      WHEN 'creator_monetization_profiles' THEN
        v_uid := NEW.user_id;
        v_cats := ARRAY['creator'];
      WHEN 'creator_subscriptions' THEN
        v_uid := NEW.creator_id;
        v_cats := ARRAY['creator'];
      WHEN 'market_trades' THEN
        v_uid := NEW.user_id;
        v_cats := ARRAY['creator'];
      ELSE
        NULL;
    END CASE;

    IF v_uid IS NOT NULL AND v_cats IS NOT NULL THEN
      PERFORM private.evaluate_user_achievements(v_uid, v_cats, true);
    END IF;
  EXCEPTION WHEN OTHERS THEN
    -- Never break core user writes because of an achievement evaluation hiccup
    NULL;
  END;
  RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION private.trg_eval_achievements_safe() FROM PUBLIC, anon, authenticated;

DROP TRIGGER IF EXISTS trg_ach_profiles ON public.profiles;
CREATE TRIGGER trg_ach_profiles
  AFTER UPDATE OF avatar_url, bio, campus, streak_count, karma_score, account_tier, onboarding_completed
  ON public.profiles FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_ach_posts ON public.posts;
CREATE TRIGGER trg_ach_posts AFTER INSERT ON public.posts
  FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_ach_post_comments ON public.post_comments;
CREATE TRIGGER trg_ach_post_comments AFTER INSERT ON public.post_comments
  FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_ach_post_engagements ON public.post_engagements;
CREATE TRIGGER trg_ach_post_engagements AFTER INSERT ON public.post_engagements
  FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_ach_squad_votes ON public.squad_votes;
CREATE TRIGGER trg_ach_squad_votes AFTER INSERT ON public.squad_votes
  FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_ach_follows ON public.follows;
CREATE TRIGGER trg_ach_follows AFTER INSERT ON public.follows
  FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_ach_community_members ON public.community_members;
CREATE TRIGGER trg_ach_community_members AFTER INSERT ON public.community_members
  FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_ach_stories ON public.stories;
CREATE TRIGGER trg_ach_stories AFTER INSERT ON public.stories
  FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_ach_story_views ON public.story_views;
CREATE TRIGGER trg_ach_story_views AFTER INSERT ON public.story_views
  FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_ach_audio_spaces ON public.audio_spaces;
CREATE TRIGGER trg_ach_audio_spaces AFTER INSERT OR UPDATE OF peak_listeners, audio_url ON public.audio_spaces
  FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_ach_space_participants ON public.space_participants;
CREATE TRIGGER trg_ach_space_participants AFTER INSERT ON public.space_participants
  FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_ach_vibe_messages ON public.vibe_messages;
CREATE TRIGGER trg_ach_vibe_messages AFTER INSERT ON public.vibe_messages
  FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_ach_profile_visits ON public.profile_visits;
CREATE TRIGGER trg_ach_profile_visits AFTER INSERT ON public.profile_visits
  FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_ach_wallet_p2p ON public.wallet_p2p_transfers;
CREATE TRIGGER trg_ach_wallet_p2p AFTER INSERT ON public.wallet_p2p_transfers
  FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_ach_creator_ledger ON public.creator_earnings_ledger;
CREATE TRIGGER trg_ach_creator_ledger AFTER INSERT ON public.creator_earnings_ledger
  FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_ach_creator_mon ON public.creator_monetization_profiles;
CREATE TRIGGER trg_ach_creator_mon AFTER INSERT OR UPDATE OF tips_enabled, rewards_enabled ON public.creator_monetization_profiles
  FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_ach_creator_subs ON public.creator_subscriptions;
CREATE TRIGGER trg_ach_creator_subs AFTER INSERT OR UPDATE OF status ON public.creator_subscriptions
  FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_ach_market_trades ON public.market_trades;
CREATE TRIGGER trg_ach_market_trades AFTER INSERT ON public.market_trades
  FOR EACH ROW EXECUTE FUNCTION private.trg_eval_achievements_safe();

-- 10. Public & Admin RPCs
CREATE OR REPLACE FUNCTION public.get_profile_achievements_summary(p_handle text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid;
  v_status text;
  v_banned boolean;
  v_total integer;
  v_unlocked integer;
  v_pinned jsonb;
BEGIN
  SELECT id, COALESCE(account_status, 'active'), COALESCE(is_banned, false)
    INTO v_uid, v_status, v_banned
    FROM public.profiles
   WHERE lower(handle) = lower(btrim(ltrim(COALESCE(p_handle, ''), '@')))
   LIMIT 1;

  SELECT COUNT(*)::integer INTO v_total FROM public.achievements WHERE is_active = true;

  IF v_uid IS NULL OR v_status = 'suspended' OR v_banned THEN
    RETURN jsonb_build_object(
      'total_catalog', v_total,
      'unlocked_count', 0,
      'pinned', '[]'::jsonb
    );
  END IF;

  SELECT COUNT(*)::integer INTO v_unlocked
    FROM public.user_achievements ua
    JOIN public.achievements a ON a.id = ua.achievement_id AND a.is_active = true
   WHERE ua.user_id = v_uid AND ua.tier_level > 0;

  SELECT COALESCE(jsonb_agg(item), '[]'::jsonb) INTO v_pinned
  FROM (
    SELECT jsonb_build_object(
      'slug', a.slug,
      'name', a.name,
      'difficulty', a.difficulty,
      'difficulty_rank', a.difficulty_rank,
      'emblem_key', a.emblem_key,
      'enamel_top', a.enamel_top,
      'enamel_bottom', a.enamel_bottom,
      'rim', ua.current_rim,
      'tier_level', ua.tier_level,
      'is_pinned', ua.is_pinned
    ) AS item
    FROM public.user_achievements ua
    JOIN public.achievements a ON a.id = ua.achievement_id AND a.is_active = true
    WHERE ua.user_id = v_uid AND ua.tier_level > 0
    ORDER BY ua.is_pinned DESC, ua.pin_order ASC, a.difficulty_rank DESC, ua.unlocked_at DESC NULLS LAST
    LIMIT 4
  ) sub;

  RETURN jsonb_build_object(
    'total_catalog', v_total,
    'unlocked_count', COALESCE(v_unlocked, 0),
    'pinned', v_pinned
  );
END;
$$;

REVOKE ALL ON FUNCTION public.get_profile_achievements_summary(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.get_profile_achievements_summary(text) TO anon, authenticated, service_role;

CREATE OR REPLACE FUNCTION public.list_profile_achievements(p_handle text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid;
  v_status text;
  v_banned boolean;
  v_viewer uuid := auth.uid();
  v_is_owner boolean := false;
  v_items jsonb;
BEGIN
  SELECT id, COALESCE(account_status, 'active'), COALESCE(is_banned, false)
    INTO v_uid, v_status, v_banned
    FROM public.profiles
   WHERE lower(handle) = lower(btrim(ltrim(COALESCE(p_handle, ''), '@')))
   LIMIT 1;

  IF v_uid IS NULL OR ((v_status = 'suspended' OR v_banned) AND v_viewer IS DISTINCT FROM v_uid) THEN
    RETURN jsonb_build_object('ok', true, 'is_owner', false, 'items', '[]'::jsonb);
  END IF;

  v_is_owner := (v_viewer IS NOT NULL AND v_viewer = v_uid);

  SELECT COALESCE(jsonb_agg(item ORDER BY (item ->> 'difficulty_rank')::integer ASC, (item ->> 'sort_order')::integer ASC), '[]'::jsonb)
    INTO v_items
  FROM (
    SELECT jsonb_build_object(
      'slug', a.slug,
      'name', a.name,
      'category', a.category,
      'difficulty', a.difficulty,
      'difficulty_rank', a.difficulty_rank,
      'description', a.description,
      'emblem_key', a.emblem_key,
      'enamel_top', a.enamel_top,
      'enamel_bottom', a.enamel_bottom,
      'base_rim', a.base_rim,
      'is_stacked', a.is_stacked,
      'tier_thresholds', a.tier_thresholds,
      'reward_kz', a.reward_kz,
      'sort_order', a.sort_order,
      'unlocked', COALESCE(ua.tier_level, 0) > 0,
      'tier_level', COALESCE(ua.tier_level, 0),
      'rim', COALESCE(ua.current_rim, 'locked'),
      'progress', CASE WHEN v_is_owner OR COALESCE(ua.tier_level, 0) > 0 THEN COALESCE(ua.progress, 0) ELSE 0 END,
      'target', COALESCE(ua.target, COALESCE((a.tier_thresholds -> 0 ->> 'threshold')::integer, 1)),
      'unlocked_at', ua.unlocked_at,
      'tier_updated_at', ua.tier_updated_at,
      'is_pinned', COALESCE(ua.is_pinned, false),
      'pin_order', COALESCE(ua.pin_order, 99),
      'earned_meta', COALESCE(ua.earned_meta, '{}'::jsonb)
    ) AS item
    FROM public.achievements a
    LEFT JOIN public.user_achievements ua
      ON ua.achievement_id = a.id AND ua.user_id = v_uid
    WHERE a.is_active = true
  ) sub;

  RETURN jsonb_build_object(
    'ok', true,
    'is_owner', v_is_owner,
    'items', v_items
  );
END;
$$;

REVOKE ALL ON FUNCTION public.list_profile_achievements(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_profile_achievements(text) TO anon, authenticated, service_role;

CREATE OR REPLACE FUNCTION public.toggle_pin_achievement(p_slug text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_ach_id uuid;
  v_ua public.user_achievements%ROWTYPE;
  v_pinned_count integer;
  v_oldest_ach uuid;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_authenticated');
  END IF;

  SELECT id INTO v_ach_id FROM public.achievements WHERE slug = btrim(COALESCE(p_slug, '')) AND is_active = true;
  IF v_ach_id IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'achievement_not_found');
  END IF;

  SELECT * INTO v_ua FROM public.user_achievements WHERE user_id = v_uid AND achievement_id = v_ach_id;
  IF NOT FOUND OR v_ua.tier_level <= 0 THEN
    RETURN jsonb_build_object('ok', false, 'error', 'achievement_locked');
  END IF;

  IF v_ua.is_pinned THEN
    UPDATE public.user_achievements
       SET is_pinned = false, pin_order = 99, updated_at = now()
     WHERE user_id = v_uid AND achievement_id = v_ach_id;
    RETURN jsonb_build_object('ok', true, 'pinned', false);
  END IF;

  SELECT COUNT(*)::integer INTO v_pinned_count
    FROM public.user_achievements WHERE user_id = v_uid AND is_pinned = true;

  IF v_pinned_count >= 4 THEN
    SELECT achievement_id INTO v_oldest_ach
      FROM public.user_achievements
     WHERE user_id = v_uid AND is_pinned = true
     ORDER BY pin_order ASC, updated_at ASC
     LIMIT 1;
    IF v_oldest_ach IS NOT NULL THEN
      UPDATE public.user_achievements
         SET is_pinned = false, pin_order = 99, updated_at = now()
       WHERE user_id = v_uid AND achievement_id = v_oldest_ach;
    END IF;
  END IF;

  UPDATE public.user_achievements
     SET is_pinned = true,
         pin_order = COALESCE((SELECT MAX(pin_order) + 1 FROM public.user_achievements WHERE user_id = v_uid AND is_pinned = true), 1),
         updated_at = now()
   WHERE user_id = v_uid AND achievement_id = v_ach_id;

  RETURN jsonb_build_object('ok', true, 'pinned', true);
END;
$$;

REVOKE ALL ON FUNCTION public.toggle_pin_achievement(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.toggle_pin_achievement(text) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.recompute_my_achievements()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_handle text;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_authenticated');
  END IF;
  PERFORM private.evaluate_user_achievements(v_uid, NULL, false);
  SELECT handle INTO v_handle FROM public.profiles WHERE id = v_uid;
  RETURN jsonb_build_object('ok', true, 'summary', public.get_profile_achievements_summary(COALESCE(v_handle, '')));
END;
$$;

REVOKE ALL ON FUNCTION public.recompute_my_achievements() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.recompute_my_achievements() TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.backfill_all_user_achievements()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_role text := COALESCE(current_setting('request.jwt.claim.role', true), '');
  v_rec record;
  v_count integer := 0;
BEGIN
  IF v_role <> 'service_role' AND auth.uid() IS NOT NULL AND NOT private.is_kruz_admin() THEN
    RETURN jsonb_build_object('ok', false, 'error', 'forbidden');
  END IF;
  FOR v_rec IN SELECT id FROM public.profiles ORDER BY created_at ASC LOOP
    PERFORM private.evaluate_user_achievements(v_rec.id, NULL, false);
    v_count := v_count + 1;
  END LOOP;
  RETURN jsonb_build_object('ok', true, 'processed_users', v_count);
END;
$$;

REVOKE ALL ON FUNCTION public.backfill_all_user_achievements() FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.backfill_all_user_achievements() TO service_role;

CREATE OR REPLACE FUNCTION public.admin_grant_achievement(
  p_user_id uuid,
  p_slug text,
  p_reason text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_role text := COALESCE(current_setting('request.jwt.claim.role', true), '');
  v_ach public.achievements%ROWTYPE;
  v_max_thr integer;
BEGIN
  IF v_role <> 'service_role' AND NOT private.is_kruz_admin() THEN
    RETURN jsonb_build_object('ok', false, 'error', 'forbidden');
  END IF;

  SELECT * INTO v_ach FROM public.achievements WHERE slug = btrim(COALESCE(p_slug, '')) AND is_active = true;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'achievement_not_found');
  END IF;

  SELECT COALESCE(MAX((value ->> 'threshold')::integer), 1) INTO v_max_thr
  FROM jsonb_array_elements(v_ach.tier_thresholds);

  PERFORM private.upsert_achievement_progress(
    p_user_id, v_ach.slug, v_max_thr,
    jsonb_build_object('granted_by_admin', true, 'reason', COALESCE(p_reason, '')),
    true
  );

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    auth.uid(),
    COALESCE((SELECT email FROM auth.users WHERE id = auth.uid()), 'service_role'),
    'grant_achievement',
    'profile',
    p_user_id::text,
    jsonb_build_object('slug', v_ach.slug, 'reason', COALESCE(p_reason, ''))
  );

  RETURN jsonb_build_object('ok', true, 'slug', v_ach.slug);
END;
$$;

REVOKE ALL ON FUNCTION public.admin_grant_achievement(uuid, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_grant_achievement(uuid, text, text) TO authenticated, service_role;

NOTIFY pgrst, 'reload schema';
