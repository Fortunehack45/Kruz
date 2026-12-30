-- v76: Unique non-author per-user post views (no hourly re-counting, no author self-views, no double-counting)

CREATE OR REPLACE FUNCTION public.batch_record_post_views(p_events jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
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
  v_is_first_unique_viewer boolean;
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

    v_is_first_unique_viewer := (
      v_author_id <> v_uid
      AND NOT EXISTS (
        SELECT 1 FROM public.post_impressions
         WHERE post_id = v_post_id AND viewer_id = v_uid
      )
      AND NOT EXISTS (
        SELECT 1 FROM public.post_qualified_views
         WHERE post_id = v_post_id AND viewer_id = v_uid
      )
    );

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
      SET views_count = views_count + CASE WHEN v_is_first_unique_viewer THEN 1 ELSE 0 END,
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

    IF v_author_id <> v_uid AND (v_dwell >= 3000 OR v_detail_opened OR v_watch_ratio >= 0.45) THEN
      INSERT INTO public.post_qualified_views (post_id, viewer_id, view_day, viewer_tier, dwell_ms)
      VALUES (v_post_id, v_uid, v_today, v_tier, v_dwell)
      ON CONFLICT (post_id, viewer_id, view_day) DO UPDATE
        SET dwell_ms = GREATEST(public.post_qualified_views.dwell_ms, EXCLUDED.dwell_ms);
    END IF;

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
$function$;

CREATE OR REPLACE FUNCTION public.record_qualified_post_view(p_post_id uuid, p_dwell_ms integer DEFAULT 3000)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_author uuid;
  v_tier text;
  v_banned boolean;
  v_dwell integer := GREATEST(0, LEAST(coalesce(p_dwell_ms, 0), 600000));
  v_is_first_unique_viewer boolean := false;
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

  v_is_first_unique_viewer := (
    NOT EXISTS (
      SELECT 1 FROM public.post_qualified_views
       WHERE post_id = p_post_id AND viewer_id = v_uid
    )
    AND NOT EXISTS (
      SELECT 1 FROM public.post_impressions
       WHERE post_id = p_post_id AND viewer_id = v_uid
    )
  );

  INSERT INTO public.post_qualified_views (post_id, viewer_id, view_day, viewer_tier, dwell_ms)
  VALUES (p_post_id, v_uid, (now() AT TIME ZONE 'UTC')::date, v_tier, v_dwell)
  ON CONFLICT (post_id, viewer_id, view_day) DO UPDATE
    SET dwell_ms = GREATEST(public.post_qualified_views.dwell_ms, EXCLUDED.dwell_ms)
  RETURNING (xmax = 0) INTO v_inserted;

  IF v_is_first_unique_viewer THEN
    UPDATE public.posts
    SET views_count = views_count + 1
    WHERE id = p_post_id;
  END IF;

  RETURN jsonb_build_object('ok', true, 'recorded', coalesce(v_inserted, false));
END;
$function$;

UPDATE public.posts p
SET views_count = COALESCE(v.unique_viewers, 0)
FROM (
  SELECT p2.id AS post_id, count(DISTINCT u.viewer_id)::int AS unique_viewers
  FROM public.posts p2
  LEFT JOIN (
    SELECT post_id, viewer_id FROM public.post_impressions
    UNION
    SELECT post_id, viewer_id FROM public.post_qualified_views
  ) u ON u.post_id = p2.id AND u.viewer_id <> p2.author_id
  GROUP BY p2.id
) v
WHERE p.id = v.post_id
  AND p.views_count IS DISTINCT FROM COALESCE(v.unique_viewers, 0);
