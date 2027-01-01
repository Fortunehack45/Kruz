-- ============================================================================
-- v102: Campus Spark (low-key opt-in 18+ dating) & Secret Crush
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.dating_profiles (
  user_id uuid PRIMARY KEY REFERENCES public.profiles(id) ON DELETE CASCADE,
  enabled boolean NOT NULL DEFAULT false,
  intent text NOT NULL DEFAULT 'vibing'
    CHECK (intent IN ('vibing', 'study_date', 'dating', 'friends')),
  gender text NOT NULL DEFAULT 'prefer_not_to_say'
    CHECK (gender IN ('woman', 'man', 'nonbinary', 'prefer_not_to_say')),
  interested_in text NOT NULL DEFAULT 'everyone'
    CHECK (interested_in IN ('everyone', 'women', 'men', 'nonbinary')),
  campus_only boolean NOT NULL DEFAULT false,
  hide_following boolean NOT NULL DEFAULT false,
  age_min smallint NOT NULL DEFAULT 18 CHECK (age_min >= 18 AND age_min <= 60),
  age_max smallint NOT NULL DEFAULT 28 CHECK (age_max >= age_min AND age_max <= 80),
  prompts_json jsonb NOT NULL DEFAULT '[]'::jsonb
    CHECK (jsonb_typeof(prompts_json) = 'array' AND octet_length(prompts_json::text) <= 4096),
  photos_json jsonb NOT NULL DEFAULT '[]'::jsonb
    CHECK (jsonb_typeof(photos_json) = 'array' AND octet_length(photos_json::text) <= 4096),
  bio_spark text NOT NULL DEFAULT '' CHECK (length(bio_spark) <= 220),
  paused_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.dating_swipes (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  swiper_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  target_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  action text NOT NULL CHECK (action IN ('pass', 'like', 'super_spark', 'secret_crush')),
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (swiper_id, target_id),
  CHECK (swiper_id <> target_id)
);

CREATE TABLE IF NOT EXISTS public.dating_matches (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_a uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  user_b uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  match_source text NOT NULL DEFAULT 'spark' CHECK (match_source IN ('spark', 'secret_crush')),
  conversation_id uuid REFERENCES public.conversations(id) ON DELETE SET NULL,
  matched_at timestamptz NOT NULL DEFAULT now(),
  unmatched_at timestamptz,
  CHECK (user_a < user_b),
  UNIQUE (user_a, user_b)
);

CREATE INDEX IF NOT EXISTS idx_dating_profiles_active
  ON public.dating_profiles (enabled, updated_at DESC)
  WHERE enabled = true AND paused_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_dating_swipes_target_action
  ON public.dating_swipes (target_id, action, swiper_id);

CREATE INDEX IF NOT EXISTS idx_dating_matches_user_a ON public.dating_matches (user_a) WHERE unmatched_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_dating_matches_user_b ON public.dating_matches (user_b) WHERE unmatched_at IS NULL;

ALTER TABLE public.dating_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.dating_swipes ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.dating_matches ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "dating_profiles_own_select" ON public.dating_profiles;
CREATE POLICY "dating_profiles_own_select" ON public.dating_profiles
  FOR SELECT TO authenticated USING (user_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "dating_profiles_own_insert" ON public.dating_profiles;
CREATE POLICY "dating_profiles_own_insert" ON public.dating_profiles
  FOR INSERT TO authenticated WITH CHECK (user_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "dating_profiles_own_update" ON public.dating_profiles;
CREATE POLICY "dating_profiles_own_update" ON public.dating_profiles
  FOR UPDATE TO authenticated
  USING (user_id = (SELECT auth.uid()))
  WITH CHECK (user_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "dating_swipes_own_select" ON public.dating_swipes;
CREATE POLICY "dating_swipes_own_select" ON public.dating_swipes
  FOR SELECT TO authenticated USING (swiper_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "dating_swipes_own_insert" ON public.dating_swipes;
CREATE POLICY "dating_swipes_own_insert" ON public.dating_swipes
  FOR INSERT TO authenticated WITH CHECK (swiper_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "dating_swipes_own_update" ON public.dating_swipes;
CREATE POLICY "dating_swipes_own_update" ON public.dating_swipes
  FOR UPDATE TO authenticated
  USING (swiper_id = (SELECT auth.uid()))
  WITH CHECK (swiper_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "dating_matches_own_select" ON public.dating_matches;
CREATE POLICY "dating_matches_own_select" ON public.dating_matches
  FOR SELECT TO authenticated
  USING (user_a = (SELECT auth.uid()) OR user_b = (SELECT auth.uid()));

-- Create or update caller's opt-in Spark profile (enforces 18+ when DOB is set)
CREATE OR REPLACE FUNCTION public.upsert_dating_profile(
  p_enabled boolean DEFAULT true,
  p_intent text DEFAULT 'vibing',
  p_gender text DEFAULT 'prefer_not_to_say',
  p_interested_in text DEFAULT 'everyone',
  p_campus_only boolean DEFAULT false,
  p_hide_following boolean DEFAULT false,
  p_age_min integer DEFAULT 18,
  p_age_max integer DEFAULT 28,
  p_prompts_json jsonb DEFAULT '[]'::jsonb,
  p_photos_json jsonb DEFAULT '[]'::jsonb,
  p_bio_spark text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_dob date;
  v_age integer;
  v_row public.dating_profiles%ROWTYPE;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required.');
  END IF;

  SELECT dob INTO v_dob FROM public.profiles WHERE id = v_uid;
  IF p_enabled AND v_dob IS NOT NULL THEN
    v_age := date_part('year', age(current_date, v_dob))::integer;
    IF v_age < 18 THEN
      RETURN jsonb_build_object('ok', false, 'error', 'Campus Spark is strictly for users 18 and older.');
    END IF;
  END IF;

  INSERT INTO public.dating_profiles (
    user_id, enabled, intent, gender, interested_in,
    campus_only, hide_following, age_min, age_max,
    prompts_json, photos_json, bio_spark, paused_at, updated_at
  )
  VALUES (
    v_uid,
    coalesce(p_enabled, true),
    CASE WHEN p_intent IN ('vibing', 'study_date', 'dating', 'friends') THEN p_intent ELSE 'vibing' END,
    CASE WHEN p_gender IN ('woman', 'man', 'nonbinary', 'prefer_not_to_say') THEN p_gender ELSE 'prefer_not_to_say' END,
    CASE WHEN p_interested_in IN ('everyone', 'women', 'men', 'nonbinary') THEN p_interested_in ELSE 'everyone' END,
    coalesce(p_campus_only, false),
    coalesce(p_hide_following, false),
    greatest(18, least(60, coalesce(p_age_min, 18))),
    greatest(greatest(18, least(60, coalesce(p_age_min, 18))), least(80, coalesce(p_age_max, 28))),
    CASE WHEN jsonb_typeof(p_prompts_json) = 'array' THEN p_prompts_json ELSE '[]'::jsonb END,
    CASE WHEN jsonb_typeof(p_photos_json) = 'array' THEN p_photos_json ELSE '[]'::jsonb END,
    left(btrim(coalesce(p_bio_spark, '')), 220),
    CASE WHEN coalesce(p_enabled, true) THEN NULL ELSE now() END,
    now()
  )
  ON CONFLICT (user_id) DO UPDATE SET
    enabled = EXCLUDED.enabled,
    intent = EXCLUDED.intent,
    gender = EXCLUDED.gender,
    interested_in = EXCLUDED.interested_in,
    campus_only = EXCLUDED.campus_only,
    hide_following = EXCLUDED.hide_following,
    age_min = EXCLUDED.age_min,
    age_max = EXCLUDED.age_max,
    prompts_json = EXCLUDED.prompts_json,
    photos_json = EXCLUDED.photos_json,
    bio_spark = EXCLUDED.bio_spark,
    paused_at = CASE WHEN EXCLUDED.enabled THEN NULL ELSE now() END,
    updated_at = now()
  RETURNING * INTO v_row;

  RETURN jsonb_build_object('ok', true, 'profile', to_jsonb(v_row));
END;
$$;

REVOKE ALL ON FUNCTION public.upsert_dating_profile(boolean, text, text, text, boolean, boolean, integer, integer, jsonb, jsonb, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.upsert_dating_profile(boolean, text, text, text, boolean, boolean, integer, integer, jsonb, jsonb, text) TO authenticated;

-- Fetch scored Spark deck for caller
CREATE OR REPLACE FUNCTION public.get_spark_deck(p_limit integer DEFAULT 20)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_me public.dating_profiles%ROWTYPE;
  v_my_campus text;
  v_my_interests text[];
  v_lim integer := greatest(1, least(50, coalesce(p_limit, 20)));
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required.', 'cards', '[]'::jsonb);
  END IF;

  SELECT * INTO v_me FROM public.dating_profiles WHERE user_id = v_uid;
  IF NOT FOUND OR NOT v_me.enabled THEN
    RETURN jsonb_build_object('ok', true, 'enabled', false, 'cards', '[]'::jsonb);
  END IF;

  SELECT upper(coalesce(campus, 'ALL')), coalesce(interests, ARRAY[]::text[])
    INTO v_my_campus, v_my_interests
  FROM public.profiles
  WHERE id = v_uid;

  RETURN jsonb_build_object(
    'ok', true,
    'enabled', true,
    'my_profile', to_jsonb(v_me),
    'cards', coalesce((
      SELECT jsonb_agg(card ORDER BY score DESC, updated_at DESC)
      FROM (
        SELECT
          jsonb_build_object(
            'user_id', p.id,
            'handle', p.handle,
            'display_name', p.display_name,
            'avatar_url', p.avatar_url,
            'avatar_shape', p.avatar_shape,
            'account_tier', p.account_tier,
            'affiliated_org', CASE WHEN p.account_tier <> 'free' THEN p.affiliated_org ELSE NULL END,
            'affiliated_org_avatar_url', CASE WHEN p.account_tier <> 'free' THEN p.affiliated_org_avatar_url ELSE NULL END,
            'campus', coalesce(p.campus, 'ALL'),
            'department', coalesce(p.department, ''),
            'academic_level', coalesce(p.academic_level, ''),
            'bio', coalesce(NULLIF(btrim(dp.bio_spark), ''), p.bio, ''),
            'age', CASE WHEN p.dob IS NOT NULL THEN date_part('year', age(current_date, p.dob))::integer ELSE NULL END,
            'intent', dp.intent,
            'gender', dp.gender,
            'prompts', dp.prompts_json,
            'photos', dp.photos_json,
            'interests', coalesce(p.interests, ARRAY[]::text[]),
            'is_online', coalesce(p.is_online, false),
            'same_campus', (upper(coalesce(p.campus, 'ALL')) = v_my_campus AND v_my_campus <> 'ALL'),
            'shared_interests', (
              SELECT count(*)::integer
              FROM unnest(coalesce(p.interests, ARRAY[]::text[])) i
              WHERE i = ANY(v_my_interests)
            )
          ) AS card,
          (
            CASE WHEN upper(coalesce(p.campus, 'ALL')) = v_my_campus AND v_my_campus <> 'ALL' THEN 40 ELSE 0 END +
            least(30, (
              SELECT count(*)::integer * 10
              FROM unnest(coalesce(p.interests, ARRAY[]::text[])) i
              WHERE i = ANY(v_my_interests)
            )) +
            CASE WHEN dp.intent = v_me.intent THEN 15 ELSE 0 END +
            CASE WHEN coalesce(p.is_online, false) THEN 10 ELSE 0 END +
            CASE WHEN coalesce(p.avatar_url, '') <> '' THEN 10 ELSE 0 END
          ) AS score,
          dp.updated_at
        FROM public.dating_profiles dp
        JOIN public.profiles p ON p.id = dp.user_id
        WHERE dp.enabled = true
          AND dp.paused_at IS NULL
          AND dp.user_id <> v_uid
          AND coalesce(p.account_status, 'active') = 'active'
          AND (p.dob IS NULL OR date_part('year', age(current_date, p.dob))::integer >= 18)
          AND (p.dob IS NULL OR (
            date_part('year', age(current_date, p.dob))::integer >= v_me.age_min
            AND date_part('year', age(current_date, p.dob))::integer <= v_me.age_max
          ))
          AND (NOT v_me.campus_only OR (upper(coalesce(p.campus, 'ALL')) = v_my_campus))
          AND (
            v_me.interested_in = 'everyone'
            OR (v_me.interested_in = 'women' AND dp.gender = 'woman')
            OR (v_me.interested_in = 'men' AND dp.gender = 'man')
            OR (v_me.interested_in = 'nonbinary' AND dp.gender = 'nonbinary')
          )
          AND NOT EXISTS (
            SELECT 1 FROM public.dating_swipes s
            WHERE s.swiper_id = v_uid AND s.target_id = p.id
          )
          AND NOT EXISTS (
            SELECT 1 FROM public.user_blocks b
            WHERE (b.blocker_id = v_uid AND b.blocked_id = p.id)
               OR (b.blocker_id = p.id AND b.blocked_id = v_uid)
          )
          AND (NOT v_me.hide_following OR NOT EXISTS (
            SELECT 1 FROM public.follows f
            WHERE f.follower_id = v_uid AND f.following_id = p.id
          ))
        ORDER BY score DESC, dp.updated_at DESC
        LIMIT v_lim
      ) ranked
    ), '[]'::jsonb)
  );
END;
$$;

REVOKE ALL ON FUNCTION public.get_spark_deck(integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_spark_deck(integer) TO authenticated;

-- Atomic swipe / Secret Crush + mutual match + auto-DM conversation
CREATE OR REPLACE FUNCTION public.submit_spark_action(p_target_id uuid, p_action text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_act text := lower(btrim(coalesce(p_action, '')));
  v_user_a uuid;
  v_user_b uuid;
  v_reverse_action text;
  v_matched boolean := false;
  v_match_id uuid;
  v_conv_id uuid;
  v_source text := 'spark';
  v_peer jsonb;
  v_my_name text;
  v_peer_name text;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required.');
  END IF;
  IF p_target_id IS NULL OR p_target_id = v_uid THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Invalid profile.');
  END IF;
  IF v_act NOT IN ('pass', 'like', 'super_spark', 'secret_crush') THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Invalid action.');
  END IF;

  IF EXISTS (
    SELECT 1 FROM public.user_blocks b
    WHERE (b.blocker_id = v_uid AND b.blocked_id = p_target_id)
       OR (b.blocker_id = p_target_id AND b.blocked_id = v_uid)
  ) THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Cannot interact with this account.');
  END IF;

  INSERT INTO public.dating_swipes (swiper_id, target_id, action, created_at)
  VALUES (v_uid, p_target_id, v_act, now())
  ON CONFLICT (swiper_id, target_id) DO UPDATE
    SET action = EXCLUDED.action,
        created_at = now();

  IF v_act IN ('like', 'super_spark', 'secret_crush') THEN
    SELECT action INTO v_reverse_action
    FROM public.dating_swipes
    WHERE swiper_id = p_target_id
      AND target_id = v_uid
      AND action IN ('like', 'super_spark', 'secret_crush');

    IF v_reverse_action IS NOT NULL THEN
      v_matched := true;
      v_user_a := least(v_uid, p_target_id);
      v_user_b := greatest(v_uid, p_target_id);
      IF v_act = 'secret_crush' OR v_reverse_action = 'secret_crush' THEN
        v_source := 'secret_crush';
      END IF;

      -- Find existing 1:1 DM or create one
      SELECT c.id INTO v_conv_id
      FROM public.conversations c
      JOIN public.conversation_members cm1 ON cm1.conversation_id = c.id AND cm1.user_id = v_uid
      JOIN public.conversation_members cm2 ON cm2.conversation_id = c.id AND cm2.user_id = p_target_id
      WHERE c.kind = 'dm'
      LIMIT 1;

      IF v_conv_id IS NULL THEN
        INSERT INTO public.conversations (kind, created_by, updated_at)
        VALUES ('dm', v_uid, now())
        RETURNING id INTO v_conv_id;

        INSERT INTO public.conversation_members (conversation_id, user_id, role, request_status)
        VALUES
          (v_conv_id, v_uid, 'member', 'accepted'),
          (v_conv_id, p_target_id, 'member', 'accepted')
        ON CONFLICT DO NOTHING;
      END IF;

      INSERT INTO public.dating_matches (user_a, user_b, match_source, conversation_id, matched_at, unmatched_at)
      VALUES (v_user_a, v_user_b, v_source, v_conv_id, now(), NULL)
      ON CONFLICT (user_a, user_b) DO UPDATE SET
        match_source = EXCLUDED.match_source,
        conversation_id = coalesce(public.dating_matches.conversation_id, EXCLUDED.conversation_id),
        unmatched_at = NULL,
        matched_at = now()
      RETURNING id INTO v_match_id;

      SELECT display_name INTO v_my_name FROM public.profiles WHERE id = v_uid;
      SELECT display_name INTO v_peer_name FROM public.profiles WHERE id = p_target_id;

      INSERT INTO public.notifications (user_id, actor_id, kind, title, body, target_tab, target_conversation_id)
      VALUES
        (
          p_target_id,
          v_uid,
          'spark_match',
          CASE WHEN v_source = 'secret_crush' THEN 'Mutual Secret Crush!' ELSE 'New Campus Spark match!' END,
          coalesce(v_my_name, 'Someone') || ' sparked with you too. Say hi!',
          'chats',
          v_conv_id
        ),
        (
          v_uid,
          p_target_id,
          'spark_match',
          CASE WHEN v_source = 'secret_crush' THEN 'Mutual Secret Crush!' ELSE 'New Campus Spark match!' END,
          'You and ' || coalesce(v_peer_name, 'someone') || ' matched. Start a chat!',
          'chats',
          v_conv_id
        );

      SELECT jsonb_build_object(
        'user_id', p.id,
        'handle', p.handle,
        'display_name', p.display_name,
        'avatar_url', p.avatar_url,
        'campus', coalesce(p.campus, 'ALL'),
        'account_tier', p.account_tier
      ) INTO v_peer
      FROM public.profiles p WHERE p.id = p_target_id;
    END IF;
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'matched', v_matched,
    'match_source', v_source,
    'match_id', v_match_id,
    'conversation_id', v_conv_id,
    'peer', v_peer
  );
END;
$$;

REVOKE ALL ON FUNCTION public.submit_spark_action(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.submit_spark_action(uuid, text) TO authenticated;

-- Silent check for profile Secret Crush icon (NEVER leaks one-way crushes!)
CREATE OR REPLACE FUNCTION public.get_secret_crush_status(p_target_id uuid)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $$
  SELECT jsonb_build_object(
    'can_crush', EXISTS (
      SELECT 1 FROM public.dating_profiles dp
      WHERE dp.user_id = p_target_id AND dp.enabled = true AND dp.paused_at IS NULL
    ) AND p_target_id <> (SELECT auth.uid()),
    'has_crushed', EXISTS (
      SELECT 1 FROM public.dating_swipes s
      WHERE s.swiper_id = (SELECT auth.uid())
        AND s.target_id = p_target_id
        AND s.action IN ('secret_crush', 'like', 'super_spark')
    ),
    'is_matched', EXISTS (
      SELECT 1 FROM public.dating_matches m
      WHERE m.user_a = least((SELECT auth.uid()), p_target_id)
        AND m.user_b = greatest((SELECT auth.uid()), p_target_id)
        AND m.unmatched_at IS NULL
    )
  );
$$;

REVOKE ALL ON FUNCTION public.get_secret_crush_status(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_secret_crush_status(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.list_spark_matches()
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $$
  WITH uid AS (SELECT (SELECT auth.uid()) AS id)
  SELECT coalesce(
    jsonb_agg(
      jsonb_build_object(
        'match_id', m.id,
        'match_source', m.match_source,
        'conversation_id', m.conversation_id,
        'matched_at', m.matched_at,
        'peer', jsonb_build_object(
          'user_id', p.id,
          'handle', p.handle,
          'display_name', p.display_name,
          'avatar_url', p.avatar_url,
          'campus', coalesce(p.campus, 'ALL'),
          'account_tier', p.account_tier,
          'is_online', coalesce(p.is_online, false)
        )
      )
      ORDER BY m.matched_at DESC
    ),
    '[]'::jsonb
  )
  FROM public.dating_matches m
  CROSS JOIN uid u
  JOIN public.profiles p ON p.id = CASE WHEN m.user_a = u.id THEN m.user_b ELSE m.user_a END
  WHERE (m.user_a = u.id OR m.user_b = u.id)
    AND m.unmatched_at IS NULL;
$$;

REVOKE ALL ON FUNCTION public.list_spark_matches() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.list_spark_matches() TO authenticated;

CREATE OR REPLACE FUNCTION public.unmatch_spark(p_match_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
BEGIN
  UPDATE public.dating_matches
  SET unmatched_at = now()
  WHERE id = p_match_id
    AND (user_a = v_uid OR user_b = v_uid);
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Match not found.');
  END IF;
  RETURN jsonb_build_object('ok', true);
END;
$$;

REVOKE ALL ON FUNCTION public.unmatch_spark(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.unmatch_spark(uuid) TO authenticated;
