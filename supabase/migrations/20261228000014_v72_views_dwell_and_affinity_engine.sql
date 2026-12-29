-- v72: Real Views / Impressions, Dwell-Time Telemetry, Onboarding-to-Feed Sync & Personal Affinity Engine

-- 1. Extend public.posts with real impression, dwell-time, completion, rewatch, and skip aggregates
ALTER TABLE public.posts
  ADD COLUMN IF NOT EXISTS impressions_count integer NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS total_dwell_ms bigint NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS avg_dwell_ms integer NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS watch_completions_count integer NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS rewatches_count integer NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS skips_count integer NOT NULL DEFAULT 0;

-- Partial feed index for fast kind/recency scans excluding tombstones
CREATE INDEX IF NOT EXISTS posts_feed_kind_created_idx
  ON public.posts (kind, created_at DESC)
  WHERE deleted_at IS NULL;

-- 2. Hourly deduplicated impressions table (X-style view counting + TikTok watch/rewatch/skip telemetry)
CREATE TABLE IF NOT EXISTS public.post_impressions (
  post_id uuid NOT NULL REFERENCES public.posts(id) ON DELETE CASCADE,
  viewer_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  bucket_hour timestamptz NOT NULL,
  dwell_ms integer NOT NULL DEFAULT 0 CHECK (dwell_ms >= 0 AND dwell_ms <= 600000),
  watch_ratio real NOT NULL DEFAULT 0 CHECK (watch_ratio >= 0 AND watch_ratio <= 5),
  completed boolean NOT NULL DEFAULT false,
  rewatches integer NOT NULL DEFAULT 0 CHECK (rewatches >= 0 AND rewatches <= 20),
  skipped boolean NOT NULL DEFAULT false,
  updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (post_id, viewer_id, bucket_hour)
);

CREATE INDEX IF NOT EXISTS post_impressions_viewer_updated_idx
  ON public.post_impressions (viewer_id, updated_at DESC);

CREATE INDEX IF NOT EXISTS post_impressions_post_bucket_idx
  ON public.post_impressions (post_id, bucket_hour DESC);

ALTER TABLE public.post_impressions ENABLE ROW LEVEL SECURITY;

REVOKE ALL ON public.post_impressions FROM anon, authenticated;
GRANT SELECT ON public.post_impressions TO authenticated;

DROP POLICY IF EXISTS post_impressions_select_own ON public.post_impressions;
CREATE POLICY post_impressions_select_own
  ON public.post_impressions
  FOR SELECT
  TO authenticated
  USING ((SELECT auth.uid()) = viewer_id);

-- 3. Per-user topic / interest weights (seeded from onboarding profiles.interests[] + updated by dwell/skips)
CREATE TABLE IF NOT EXISTS public.user_interest_signals (
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  topic text NOT NULL,
  score double precision NOT NULL DEFAULT 1.0,
  total_dwell_ms bigint NOT NULL DEFAULT 0,
  impressions integer NOT NULL DEFAULT 0,
  skips integer NOT NULL DEFAULT 0,
  engagements integer NOT NULL DEFAULT 0,
  updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, topic)
);

CREATE INDEX IF NOT EXISTS user_interest_signals_user_score_idx
  ON public.user_interest_signals (user_id, score DESC);

ALTER TABLE public.user_interest_signals ENABLE ROW LEVEL SECURITY;

REVOKE ALL ON public.user_interest_signals FROM anon, authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.user_interest_signals TO authenticated;

DROP POLICY IF EXISTS user_interest_signals_select_own ON public.user_interest_signals;
CREATE POLICY user_interest_signals_select_own
  ON public.user_interest_signals FOR SELECT TO authenticated
  USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS user_interest_signals_insert_own ON public.user_interest_signals;
CREATE POLICY user_interest_signals_insert_own
  ON public.user_interest_signals FOR INSERT TO authenticated
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS user_interest_signals_update_own ON public.user_interest_signals;
CREATE POLICY user_interest_signals_update_own
  ON public.user_interest_signals FOR UPDATE TO authenticated
  USING ((SELECT auth.uid()) = user_id)
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS user_interest_signals_delete_own ON public.user_interest_signals;
CREATE POLICY user_interest_signals_delete_own
  ON public.user_interest_signals FOR DELETE TO authenticated
  USING ((SELECT auth.uid()) = user_id);

-- 4. Per-user creator affinity signals (dwell time vs fast skips + engagements)
CREATE TABLE IF NOT EXISTS public.user_author_affinity (
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  author_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  score double precision NOT NULL DEFAULT 0.0,
  total_dwell_ms bigint NOT NULL DEFAULT 0,
  views_count integer NOT NULL DEFAULT 0,
  skips_count integer NOT NULL DEFAULT 0,
  engagements_count integer NOT NULL DEFAULT 0,
  last_interacted_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, author_id)
);

CREATE INDEX IF NOT EXISTS user_author_affinity_user_score_idx
  ON public.user_author_affinity (user_id, score DESC);

ALTER TABLE public.user_author_affinity ENABLE ROW LEVEL SECURITY;

REVOKE ALL ON public.user_author_affinity FROM anon, authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.user_author_affinity TO authenticated;

DROP POLICY IF EXISTS user_author_affinity_select_own ON public.user_author_affinity;
CREATE POLICY user_author_affinity_select_own
  ON public.user_author_affinity FOR SELECT TO authenticated
  USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS user_author_affinity_insert_own ON public.user_author_affinity;
CREATE POLICY user_author_affinity_insert_own
  ON public.user_author_affinity FOR INSERT TO authenticated
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS user_author_affinity_update_own ON public.user_author_affinity;
CREATE POLICY user_author_affinity_update_own
  ON public.user_author_affinity FOR UPDATE TO authenticated
  USING ((SELECT auth.uid()) = user_id)
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS user_author_affinity_delete_own ON public.user_author_affinity;
CREATE POLICY user_author_affinity_delete_own
  ON public.user_author_affinity FOR DELETE TO authenticated
  USING ((SELECT auth.uid()) = user_id);

-- 5. Onboarding -> user_interest_signals sync trigger (keeps profiles.interests synced into ranking weights)
CREATE OR REPLACE FUNCTION private.sync_profile_interests_to_signals()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_raw text;
  v_topic text;
BEGIN
  IF NEW.interests IS NULL OR cardinality(NEW.interests) = 0 THEN
    RETURN NEW;
  END IF;

  FOREACH v_raw IN ARRAY NEW.interests LOOP
    v_topic := lower(btrim(coalesce(v_raw, '')));
    IF v_topic <> '' AND length(v_topic) <= 64 THEN
      INSERT INTO public.user_interest_signals (user_id, topic, score, updated_at)
      VALUES (NEW.id, v_topic, 1.8, now())
      ON CONFLICT (user_id, topic) DO UPDATE
        SET score = GREATEST(public.user_interest_signals.score, 1.8),
            updated_at = now();
    END IF;
  END LOOP;

  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_profiles_sync_interest_signals ON public.profiles;
CREATE TRIGGER trg_profiles_sync_interest_signals
  AFTER INSERT OR UPDATE OF interests ON public.profiles
  FOR EACH ROW
  EXECUTE FUNCTION private.sync_profile_interests_to_signals();

-- Backfill existing profiles with saved onboarding interests
INSERT INTO public.user_interest_signals (user_id, topic, score, updated_at)
SELECT DISTINCT p.id, lower(btrim(i.val)), 1.8, now()
FROM public.profiles p
CROSS JOIN LATERAL unnest(coalesce(p.interests, '{}'::text[])) AS i(val)
WHERE btrim(i.val) <> '' AND length(btrim(i.val)) <= 64
ON CONFLICT (user_id, topic) DO UPDATE
  SET score = GREATEST(public.user_interest_signals.score, 1.8),
      updated_at = now();

-- 6. Public RPC: seed_onboarding_interest_signals
CREATE OR REPLACE FUNCTION public.seed_onboarding_interest_signals(p_interests text[])
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_raw text;
  v_topic text;
  v_seeded integer := 0;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'unauthenticated');
  END IF;

  IF p_interests IS NULL OR cardinality(p_interests) = 0 THEN
    RETURN jsonb_build_object('ok', true, 'seeded', 0);
  END IF;

  FOREACH v_raw IN ARRAY p_interests LOOP
    v_topic := lower(btrim(coalesce(v_raw, '')));
    IF v_topic <> '' AND length(v_topic) <= 64 THEN
      INSERT INTO public.user_interest_signals (user_id, topic, score, updated_at)
      VALUES (v_uid, v_topic, 1.8, now())
      ON CONFLICT (user_id, topic) DO UPDATE
        SET score = GREATEST(public.user_interest_signals.score, 1.8),
            updated_at = now();
      v_seeded := v_seeded + 1;
    END IF;
  END LOOP;

  RETURN jsonb_build_object('ok', true, 'seeded', v_seeded);
END;
$$;

REVOKE ALL ON FUNCTION public.seed_onboarding_interest_signals(text[]) FROM anon, PUBLIC;
GRANT EXECUTE ON FUNCTION public.seed_onboarding_interest_signals(text[]) TO authenticated;

-- 7. Harden single-row record_qualified_post_view so repeat views preserve max dwell_ms
CREATE OR REPLACE FUNCTION public.record_qualified_post_view(
  p_post_id uuid,
  p_dwell_ms integer DEFAULT 3000
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_author uuid;
  v_tier text;
  v_banned boolean;
  v_dwell integer := GREATEST(0, LEAST(coalesce(p_dwell_ms, 0), 600000));
  v_inserted boolean := false;
BEGIN
  IF v_uid IS NULL OR p_post_id IS NULL THEN
    RETURN jsonb_build_object('ok', false);
  END IF;

  SELECT author_id INTO v_author FROM public.posts WHERE id = p_post_id AND deleted_at IS NULL;
  IF NOT FOUND OR v_author = v_uid THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'self_or_missing');
  END IF;

  SELECT coalesce(account_tier, 'free'), coalesce(is_banned, false)
  INTO v_tier, v_banned
  FROM public.profiles WHERE id = v_uid;

  IF v_banned THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'banned');
  END IF;

  INSERT INTO public.post_qualified_views (post_id, viewer_id, view_day, viewer_tier, dwell_ms)
  VALUES (p_post_id, v_uid, (now() AT TIME ZONE 'UTC')::date, v_tier, v_dwell)
  ON CONFLICT (post_id, viewer_id, view_day) DO UPDATE
    SET dwell_ms = GREATEST(public.post_qualified_views.dwell_ms, EXCLUDED.dwell_ms)
  RETURNING (xmax = 0) INTO v_inserted;

  IF coalesce(v_inserted, false) THEN
    UPDATE public.posts
    SET views_count = views_count + 1
    WHERE id = p_post_id;
  END IF;

  RETURN jsonb_build_object('ok', true, 'recorded', coalesce(v_inserted, false));
END;
$$;

REVOKE ALL ON FUNCTION public.record_qualified_post_view(uuid, integer) FROM anon, PUBLIC;
GRANT EXECUTE ON FUNCTION public.record_qualified_post_view(uuid, integer) TO authenticated;

-- 8. Batched impressions, dwell-time, completion, rewatch, skip & affinity RPC
CREATE OR REPLACE FUNCTION public.batch_record_post_views(p_events jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_tier text := 'free';
  v_banned boolean := false;
  v_bucket timestamptz := date_trunc('hour', now() AT TIME ZONE 'UTC');
  v_today date := (now() AT TIME ZONE 'UTC')::date;
  v_elem jsonb;
  v_post_id uuid;
  v_author_id uuid;
  v_topic text;
  v_community text;
  v_dwell integer;
  v_watch_ratio real;
  v_completed boolean;
  v_rewatches integer;
  v_skipped boolean;
  v_detail_opened boolean;
  v_old_dwell integer;
  v_old_completed boolean;
  v_old_rewatches integer;
  v_is_new boolean;
  v_delta_dwell integer;
  v_delta_rewatches integer;
  v_new_views integer;
  v_aff_delta double precision;
  v_counts jsonb := '{}'::jsonb;
  v_idx integer := 0;
  v_norm_topic text;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'unauthenticated');
  END IF;

  SELECT coalesce(account_tier, 'free'), coalesce(is_banned, false)
  INTO v_tier, v_banned
  FROM public.profiles
  WHERE id = v_uid;

  IF v_banned THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'banned');
  END IF;

  IF p_events IS NULL OR jsonb_typeof(p_events) <> 'array' THEN
    RETURN jsonb_build_object('ok', true, 'counts', v_counts);
  END IF;

  FOR v_elem IN SELECT value FROM jsonb_array_elements(p_events) LOOP
    v_idx := v_idx + 1;
    EXIT WHEN v_idx > 50;

    BEGIN
      v_post_id := nullif(btrim(v_elem->>'post_id'), '')::uuid;
    EXCEPTION WHEN others THEN
      CONTINUE;
    END;
    IF v_post_id IS NULL THEN
      CONTINUE;
    END IF;

    SELECT author_id, topic, community_slug
    INTO v_author_id, v_topic, v_community
    FROM public.posts
    WHERE id = v_post_id AND deleted_at IS NULL;
    IF NOT FOUND THEN
      CONTINUE;
    END IF;

    v_dwell := GREATEST(0, LEAST(coalesce((v_elem->>'dwell_ms')::integer, 0), 600000));
    v_watch_ratio := GREATEST(0, LEAST(coalesce((v_elem->>'watch_ratio')::real, 0), 5));
    v_completed := coalesce((v_elem->>'completed')::boolean, false);
    v_rewatches := GREATEST(0, LEAST(coalesce((v_elem->>'rewatches')::integer, 0), 20));
    v_skipped := coalesce((v_elem->>'skipped')::boolean, false);
    v_detail_opened := coalesce((v_elem->>'detail_opened')::boolean, false);

    SELECT dwell_ms, completed, rewatches
    INTO v_old_dwell, v_old_completed, v_old_rewatches
    FROM public.post_impressions
    WHERE post_id = v_post_id AND viewer_id = v_uid AND bucket_hour = v_bucket;

    IF NOT FOUND THEN
      v_is_new := true;
      v_delta_dwell := v_dwell;
      v_delta_rewatches := v_rewatches;
      INSERT INTO public.post_impressions (
        post_id, viewer_id, bucket_hour, dwell_ms, watch_ratio, completed, rewatches, skipped, updated_at
      ) VALUES (
        v_post_id, v_uid, v_bucket, v_dwell, v_watch_ratio, v_completed, v_rewatches, v_skipped, now()
      );
    ELSE
      v_is_new := false;
      v_delta_dwell := GREATEST(0, v_dwell - coalesce(v_old_dwell, 0));
      v_delta_rewatches := GREATEST(0, v_rewatches - coalesce(v_old_rewatches, 0));
      UPDATE public.post_impressions
      SET dwell_ms = GREATEST(dwell_ms, v_dwell),
          watch_ratio = GREATEST(watch_ratio, v_watch_ratio),
          completed = (completed OR v_completed),
          rewatches = GREATEST(rewatches, v_rewatches),
          skipped = (skipped AND NOT (v_completed OR v_dwell >= 2500 OR v_detail_opened)) OR (v_skipped AND v_dwell < 1500 AND NOT v_detail_opened),
          updated_at = now()
      WHERE post_id = v_post_id AND viewer_id = v_uid AND bucket_hour = v_bucket;
    END IF;

    IF v_is_new THEN
      UPDATE public.posts
      SET views_count = views_count + 1,
          impressions_count = impressions_count + 1,
          total_dwell_ms = total_dwell_ms + v_dwell,
          avg_dwell_ms = LEAST(600000, ((total_dwell_ms + v_dwell) / GREATEST(1, impressions_count + 1))::integer),
          watch_completions_count = watch_completions_count + CASE WHEN v_completed THEN 1 ELSE 0 END,
          rewatches_count = rewatches_count + v_delta_rewatches,
          skips_count = skips_count + CASE WHEN v_skipped AND v_dwell < 1500 AND NOT v_detail_opened THEN 1 ELSE 0 END
      WHERE id = v_post_id
      RETURNING views_count INTO v_new_views;
    ELSE
      UPDATE public.posts
      SET total_dwell_ms = total_dwell_ms + v_delta_dwell,
          avg_dwell_ms = LEAST(600000, ((total_dwell_ms + v_delta_dwell) / GREATEST(1, impressions_count))::integer),
          watch_completions_count = watch_completions_count + CASE WHEN v_completed AND NOT coalesce(v_old_completed, false) THEN 1 ELSE 0 END,
          rewatches_count = rewatches_count + v_delta_rewatches
      WHERE id = v_post_id
      RETURNING views_count INTO v_new_views;
    END IF;

    -- Qualified monetization view (1 per user/day, non-self, >=3s dwell OR thread detail OR >=45% video watch)
    IF v_author_id <> v_uid AND (v_dwell >= 3000 OR v_detail_opened OR v_watch_ratio >= 0.45) THEN
      INSERT INTO public.post_qualified_views (post_id, viewer_id, view_day, viewer_tier, dwell_ms)
      VALUES (v_post_id, v_uid, v_today, v_tier, v_dwell)
      ON CONFLICT (post_id, viewer_id, view_day) DO UPDATE
        SET dwell_ms = GREATEST(public.post_qualified_views.dwell_ms, EXCLUDED.dwell_ms);
    END IF;

    -- Update personal creator & topic affinity signals
    v_aff_delta := 0.0;
    IF v_dwell >= 6000 OR v_detail_opened OR v_completed OR v_rewatches > 0 THEN
      v_aff_delta := LEAST(
        0.75,
        0.14 + (v_dwell::double precision / 25000.0)
          + CASE WHEN v_completed THEN 0.25 ELSE 0.0 END
          + CASE WHEN v_detail_opened THEN 0.18 ELSE 0.0 END
          + LEAST(0.30, v_rewatches * 0.10)
      );
    ELSIF v_skipped AND v_dwell < 1500 AND NOT v_detail_opened THEN
      v_aff_delta := -0.16;
    END IF;

    IF v_author_id <> v_uid AND (v_is_new OR v_delta_dwell > 0 OR v_aff_delta <> 0.0) THEN
      INSERT INTO public.user_author_affinity (
        user_id, author_id, score, total_dwell_ms, views_count, skips_count, engagements_count, last_interacted_at
      ) VALUES (
        v_uid,
        v_author_id,
        GREATEST(-1.5, LEAST(4.0, v_aff_delta)),
        v_delta_dwell,
        CASE WHEN v_is_new THEN 1 ELSE 0 END,
        CASE WHEN v_is_new AND v_skipped AND v_dwell < 1500 AND NOT v_detail_opened THEN 1 ELSE 0 END,
        CASE WHEN v_detail_opened OR v_completed THEN 1 ELSE 0 END,
        now()
      )
      ON CONFLICT (user_id, author_id) DO UPDATE
        SET score = GREATEST(-1.5, LEAST(4.0, public.user_author_affinity.score + v_aff_delta)),
            total_dwell_ms = public.user_author_affinity.total_dwell_ms + v_delta_dwell,
            views_count = public.user_author_affinity.views_count + CASE WHEN v_is_new THEN 1 ELSE 0 END,
            skips_count = public.user_author_affinity.skips_count + CASE WHEN v_is_new AND v_skipped AND v_dwell < 1500 AND NOT v_detail_opened THEN 1 ELSE 0 END,
            engagements_count = public.user_author_affinity.engagements_count + CASE WHEN v_detail_opened OR v_completed THEN 1 ELSE 0 END,
            last_interacted_at = now();
    END IF;

    v_norm_topic := lower(btrim(coalesce(nullif(v_topic, ''), nullif(v_community, ''), '')));
    IF v_norm_topic <> '' AND length(v_norm_topic) <= 64 AND (v_is_new OR v_delta_dwell > 0 OR v_aff_delta <> 0.0) THEN
      INSERT INTO public.user_interest_signals (
        user_id, topic, score, total_dwell_ms, impressions, skips, engagements, updated_at
      ) VALUES (
        v_uid,
        v_norm_topic,
        GREATEST(-1.5, LEAST(4.0, 1.0 + v_aff_delta)),
        v_delta_dwell,
        CASE WHEN v_is_new THEN 1 ELSE 0 END,
        CASE WHEN v_is_new AND v_skipped AND v_dwell < 1500 AND NOT v_detail_opened THEN 1 ELSE 0 END,
        CASE WHEN v_detail_opened OR v_completed THEN 1 ELSE 0 END,
        now()
      )
      ON CONFLICT (user_id, topic) DO UPDATE
        SET score = GREATEST(-1.5, LEAST(4.0, public.user_interest_signals.score + v_aff_delta)),
            total_dwell_ms = public.user_interest_signals.total_dwell_ms + v_delta_dwell,
            impressions = public.user_interest_signals.impressions + CASE WHEN v_is_new THEN 1 ELSE 0 END,
            skips = public.user_interest_signals.skips + CASE WHEN v_is_new AND v_skipped AND v_dwell < 1500 AND NOT v_detail_opened THEN 1 ELSE 0 END,
            engagements = public.user_interest_signals.engagements + CASE WHEN v_detail_opened OR v_completed THEN 1 ELSE 0 END,
            updated_at = now();
    END IF;

    v_counts := jsonb_set(v_counts, ARRAY[v_post_id::text], to_jsonb(coalesce(v_new_views, 0)));
  END LOOP;

  RETURN jsonb_build_object('ok', true, 'counts', v_counts);
END;
$$;

REVOKE ALL ON FUNCTION public.batch_record_post_views(jsonb) FROM anon, PUBLIC;
GRANT EXECUTE ON FUNCTION public.batch_record_post_views(jsonb) TO authenticated;

-- 9. Single fast RPC returning all personal ranking signals (onboarding + follows + squads + dwell/skip weights)
CREATE OR REPLACE FUNCTION public.get_my_ranking_signals()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_interests text[] := '{}'::text[];
  v_campus text := '';
  v_home_hub text := '';
  v_following text[] := '{}'::text[];
  v_squads text[] := '{}'::text[];
  v_topics jsonb := '{}'::jsonb;
  v_authors jsonb := '{}'::jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'unauthenticated');
  END IF;

  SELECT coalesce(interests, '{}'::text[]), coalesce(campus, ''), coalesce(home_hub, '')
  INTO v_interests, v_campus, v_home_hub
  FROM public.profiles
  WHERE id = v_uid;

  SELECT coalesce(array_agg(lower(p.handle)), '{}'::text[])
  INTO v_following
  FROM public.follows f
  JOIN public.profiles p ON p.id = f.followee_id
  WHERE f.follower_id = v_uid;

  SELECT coalesce(array_agg(lower(cm.community_slug)), '{}'::text[])
  INTO v_squads
  FROM public.community_members cm
  WHERE cm.user_id = v_uid;

  SELECT coalesce(jsonb_object_agg(t.topic, t.score), '{}'::jsonb)
  INTO v_topics
  FROM (
    SELECT topic, score
    FROM public.user_interest_signals
    WHERE user_id = v_uid
    ORDER BY score DESC
    LIMIT 100
  ) t;

  SELECT coalesce(jsonb_object_agg(lower(p.handle), jsonb_build_object(
    'score', a.score,
    'dwell_ms', a.total_dwell_ms,
    'views', a.views_count,
    'skips', a.skips_count,
    'engagements', a.engagements_count
  )), '{}'::jsonb)
  INTO v_authors
  FROM (
    SELECT author_id, score, total_dwell_ms, views_count, skips_count, engagements_count
    FROM public.user_author_affinity
    WHERE user_id = v_uid
    ORDER BY last_interacted_at DESC
    LIMIT 200
  ) a
  JOIN public.profiles p ON p.id = a.author_id;

  RETURN jsonb_build_object(
    'ok', true,
    'interests', to_jsonb(v_interests),
    'campus', v_campus,
    'home_hub', v_home_hub,
    'following_handles', to_jsonb(v_following),
    'joined_squads', to_jsonb(v_squads),
    'topic_weights', v_topics,
    'author_signals', v_authors
  );
END;
$$;

REVOKE ALL ON FUNCTION public.get_my_ranking_signals() FROM anon, PUBLIC;
GRANT EXECUTE ON FUNCTION public.get_my_ranking_signals() TO authenticated;
