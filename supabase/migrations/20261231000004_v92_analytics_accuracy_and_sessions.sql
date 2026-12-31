-- v92: Mathematically consistent account & post analytics RPCs
-- - Reconciles event tables with legacy post column counters so SUM(series[*]) == totals
-- - Includes Squad upvotes (squad_votes vote = 1 / posts.upvotes_count) and quotes consistently
-- - Counts activity on older posts that receive views/engagements within the active range
-- - Attributes unique viewers to their first-view timestamp so post/account series never double-count across days
-- - Preserves existing grants (authenticated + service_role only; revoked from PUBLIC/anon)

CREATE OR REPLACE FUNCTION public.fetch_my_analytics(p_range text DEFAULT '28D'::text)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_range text := upper(btrim(COALESCE(p_range, '28D')));
  v_buckets int;
  v_step interval;
  v_span interval;
  v_start timestamptz;
  v_end timestamptz := date_trunc('day', now()) + interval '1 day';
  v_prev_start timestamptz;

  v_followers bigint := 0;
  v_total_views bigint := 0;
  v_total_likes bigint := 0;
  v_total_replies bigint := 0;
  v_total_reposts bigint := 0;
  v_total_bookmarks bigint := 0;
  v_total_visits bigint := 0;
  v_new_followers bigint := 0;
  v_detail_expands bigint := 0;
  v_link_clicks bigint := 0;
  v_engagements bigint := 0;
  v_eng_rate numeric := 0;

  v_prev_views bigint := 0;
  v_prev_engagements bigint := 0;
  v_prev_visits bigint := 0;
  v_prev_new_followers bigint := 0;
  v_views_pct numeric := NULL;
  v_eng_pct numeric := NULL;
  v_visits_pct numeric := NULL;
  v_new_fol_pct numeric := NULL;

  v_posts_count int := 0;
  v_pulse_count int := 0;
  v_squad_count int := 0;
  v_reel_count int := 0;
  v_total_posts_count int := 0;
  v_total_pulse_count int := 0;
  v_total_squad_count int := 0;
  v_total_reel_count int := 0;

  v_series jsonb := '[]'::jsonb;
  v_top_posts jsonb := '[]'::jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  IF v_range = '7D' THEN
    v_buckets := 7;
    v_step := interval '1 day';
    v_span := interval '7 days';
    v_start := v_end - v_span;
  ELSIF v_range = '90D' THEN
    v_buckets := 12;
    v_step := interval '7 days';
    v_span := interval '84 days';
    v_start := v_end - v_span;
  ELSIF v_range = '1Y' THEN
    v_buckets := 12;
    v_step := interval '1 month';
    v_end := date_trunc('month', now()) + interval '1 month';
    v_span := interval '12 months';
    v_start := v_end - v_span;
  ELSE
    v_range := '28D';
    v_buckets := 14;
    v_step := interval '2 days';
    v_span := interval '28 days';
    v_start := v_end - v_span;
  END IF;

  v_prev_start := v_start - v_span;

  SELECT COALESCE(followers_count, 0)
    INTO v_followers
    FROM public.profiles
   WHERE id = v_uid;

  SELECT
    count(*) FILTER (WHERE COALESCE(published_at, created_at) >= v_start AND COALESCE(published_at, created_at) < v_end)::int,
    count(*) FILTER (WHERE kind = 'pulse' AND COALESCE(published_at, created_at) >= v_start AND COALESCE(published_at, created_at) < v_end)::int,
    count(*) FILTER (WHERE kind = 'squad' AND COALESCE(published_at, created_at) >= v_start AND COALESCE(published_at, created_at) < v_end)::int,
    count(*) FILTER (WHERE kind = 'reel' AND COALESCE(published_at, created_at) >= v_start AND COALESCE(published_at, created_at) < v_end)::int,
    count(*)::int,
    count(*) FILTER (WHERE kind = 'pulse')::int,
    count(*) FILTER (WHERE kind = 'squad')::int,
    count(*) FILTER (WHERE kind = 'reel')::int
    INTO
      v_posts_count, v_pulse_count, v_squad_count, v_reel_count,
      v_total_posts_count, v_total_pulse_count, v_total_squad_count, v_total_reel_count
    FROM public.posts
   WHERE author_id = v_uid
     AND deleted_at IS NULL
     AND status = 'published'
     AND (scheduled_for IS NULL OR scheduled_for <= now());

  -- Build unified event stream (real timestamps + any legacy counter deltas attributed to post_ts)
  WITH my_posts AS (
    SELECT
      p.id,
      COALESCE(p.published_at, p.created_at) AS post_ts,
      GREATEST(0, COALESCE(p.views_count, 0))::bigint AS col_views,
      GREATEST(0, COALESCE(p.likes_count, 0) + COALESCE(p.upvotes_count, 0))::bigint AS col_likes,
      GREATEST(0, COALESCE(p.replies_count, 0))::bigint AS col_replies,
      GREATEST(0, COALESCE(p.reposts_count, 0))::bigint AS col_reposts,
      GREATEST(0, COALESCE(p.bookmarks_count, 0))::bigint AS col_bookmarks,
      GREATEST(0, COALESCE(p.detail_expands_count, 0))::bigint AS col_expands,
      GREATEST(0, COALESCE(p.link_clicks_count, 0))::bigint AS col_links
    FROM public.posts p
    WHERE p.author_id = v_uid
      AND p.deleted_at IS NULL
      AND p.status = 'published'
      AND (p.scheduled_for IS NULL OR p.scheduled_for <= now())
  ),
  pqv_first AS (
    SELECT pqv.post_id, pqv.viewer_id, MIN(pqv.created_at) AS ev_ts
    FROM public.post_qualified_views pqv
    JOIN my_posts mp ON mp.id = pqv.post_id
    WHERE pqv.viewer_id <> v_uid
    GROUP BY pqv.post_id, pqv.viewer_id
  ),
  pe_events AS (
    SELECT pe.post_id, pe.kind, pe.created_at AS ev_ts
    FROM public.post_engagements pe
    JOIN my_posts mp ON mp.id = pe.post_id
    WHERE pe.kind IN ('like', 'repost', 'bookmark')
  ),
  sv_events AS (
    SELECT sv.post_id, sv.updated_at AS ev_ts
    FROM public.squad_votes sv
    JOIN my_posts mp ON mp.id = sv.post_id
    WHERE sv.vote = 1
  ),
  comment_events AS (
    SELECT c.post_id, c.created_at AS ev_ts
    FROM public.post_comments c
    JOIN my_posts mp ON mp.id = c.post_id
    WHERE c.deleted_at IS NULL
  ),
  quote_events AS (
    SELECT q.quoted_post_id AS post_id, COALESCE(q.published_at, q.created_at) AS ev_ts
    FROM public.posts q
    JOIN my_posts mp ON mp.id = q.quoted_post_id
    WHERE q.deleted_at IS NULL
      AND q.status = 'published'
      AND (q.scheduled_for IS NULL OR q.scheduled_for <= now())
  ),
  pae_events AS (
    SELECT pae.post_id, pae.event_kind, pae.created_at AS ev_ts
    FROM public.post_analytics_events pae
    JOIN my_posts mp ON mp.id = pae.post_id
    WHERE pae.event_kind IN ('detail_expand', 'link_click')
  ),
  legacy_deltas AS (
    SELECT
      mp.id AS post_id,
      mp.post_ts AS ev_ts,
      GREATEST(0, mp.col_views - COALESCE((SELECT count(*)::bigint FROM pqv_first x WHERE x.post_id = mp.id), 0)) AS views_d,
      GREATEST(0, mp.col_likes - (
        COALESCE((SELECT count(*)::bigint FROM pe_events x WHERE x.post_id = mp.id AND x.kind = 'like'), 0)
        + COALESCE((SELECT count(*)::bigint FROM sv_events x WHERE x.post_id = mp.id), 0)
      )) AS likes_d,
      GREATEST(0, mp.col_replies - COALESCE((SELECT count(*)::bigint FROM comment_events x WHERE x.post_id = mp.id), 0)) AS replies_d,
      GREATEST(0, mp.col_reposts - COALESCE((SELECT count(*)::bigint FROM pe_events x WHERE x.post_id = mp.id AND x.kind = 'repost'), 0)) AS reposts_d,
      GREATEST(0, mp.col_bookmarks - COALESCE((SELECT count(*)::bigint FROM pe_events x WHERE x.post_id = mp.id AND x.kind = 'bookmark'), 0)) AS bookmarks_d,
      GREATEST(0, mp.col_expands - COALESCE((SELECT count(*)::bigint FROM pae_events x WHERE x.post_id = mp.id AND x.event_kind = 'detail_expand'), 0)) AS expands_d,
      GREATEST(0, mp.col_links - COALESCE((SELECT count(*)::bigint FROM pae_events x WHERE x.post_id = mp.id AND x.event_kind = 'link_click'), 0)) AS links_d
    FROM my_posts mp
  ),
  all_events AS (
    SELECT post_id, ev_ts, 'view'::text AS metric, 1::bigint AS qty FROM pqv_first
    UNION ALL
    SELECT post_id, ev_ts, 'like'::text, 1::bigint FROM pe_events WHERE kind = 'like'
    UNION ALL
    SELECT post_id, ev_ts, 'like'::text, 1::bigint FROM sv_events
    UNION ALL
    SELECT post_id, ev_ts, 'reply'::text, 1::bigint FROM comment_events
    UNION ALL
    SELECT post_id, ev_ts, 'repost'::text, 1::bigint FROM pe_events WHERE kind = 'repost'
    UNION ALL
    SELECT post_id, ev_ts, 'repost'::text, 1::bigint FROM quote_events
    UNION ALL
    SELECT post_id, ev_ts, 'bookmark'::text, 1::bigint FROM pe_events WHERE kind = 'bookmark'
    UNION ALL
    SELECT post_id, ev_ts, 'expand'::text, 1::bigint FROM pae_events WHERE event_kind = 'detail_expand'
    UNION ALL
    SELECT post_id, ev_ts, 'link'::text, 1::bigint FROM pae_events WHERE event_kind = 'link_click'
    UNION ALL
    SELECT NULL::uuid, pv.visited_at, 'visit'::text, 1::bigint
      FROM public.profile_visits pv
     WHERE pv.profile_id = v_uid AND (pv.visitor_id IS NULL OR pv.visitor_id <> v_uid)
    UNION ALL
    SELECT NULL::uuid, f.created_at, 'follower'::text, 1::bigint
      FROM public.follows f
     WHERE f.followee_id = v_uid
    UNION ALL
    SELECT post_id, ev_ts, 'view'::text, views_d FROM legacy_deltas WHERE views_d > 0
    UNION ALL
    SELECT post_id, ev_ts, 'like'::text, likes_d FROM legacy_deltas WHERE likes_d > 0
    UNION ALL
    SELECT post_id, ev_ts, 'reply'::text, replies_d FROM legacy_deltas WHERE replies_d > 0
    UNION ALL
    SELECT post_id, ev_ts, 'repost'::text, reposts_d FROM legacy_deltas WHERE reposts_d > 0
    UNION ALL
    SELECT post_id, ev_ts, 'bookmark'::text, bookmarks_d FROM legacy_deltas WHERE bookmarks_d > 0
    UNION ALL
    SELECT post_id, ev_ts, 'expand'::text, expands_d FROM legacy_deltas WHERE expands_d > 0
    UNION ALL
    SELECT post_id, ev_ts, 'link'::text, links_d FROM legacy_deltas WHERE links_d > 0
  ),
  buckets AS (
    SELECT
      g AS idx,
      v_start + (g * v_step) AS b_start,
      v_start + ((g + 1) * v_step) AS b_end
    FROM generate_series(0, v_buckets - 1) AS g
  ),
  cur_totals AS (
    SELECT
      COALESCE(SUM(qty) FILTER (WHERE metric = 'view'), 0)::bigint AS views,
      COALESCE(SUM(qty) FILTER (WHERE metric = 'like'), 0)::bigint AS likes,
      COALESCE(SUM(qty) FILTER (WHERE metric = 'reply'), 0)::bigint AS replies,
      COALESCE(SUM(qty) FILTER (WHERE metric = 'repost'), 0)::bigint AS reposts,
      COALESCE(SUM(qty) FILTER (WHERE metric = 'bookmark'), 0)::bigint AS bookmarks,
      COALESCE(SUM(qty) FILTER (WHERE metric = 'expand'), 0)::bigint AS expands,
      COALESCE(SUM(qty) FILTER (WHERE metric = 'link'), 0)::bigint AS links,
      COALESCE(SUM(qty) FILTER (WHERE metric = 'visit'), 0)::bigint AS visits,
      COALESCE(SUM(qty) FILTER (WHERE metric = 'follower'), 0)::bigint AS followers
    FROM all_events
    WHERE ev_ts >= v_start AND ev_ts < v_end
  ),
  prev_totals AS (
    SELECT
      COALESCE(SUM(qty) FILTER (WHERE metric = 'view'), 0)::bigint AS views,
      COALESCE(SUM(qty) FILTER (WHERE metric IN ('like','reply','repost','bookmark','expand','link')), 0)::bigint AS engagements,
      COALESCE(SUM(qty) FILTER (WHERE metric = 'visit'), 0)::bigint AS visits,
      COALESCE(SUM(qty) FILTER (WHERE metric = 'follower'), 0)::bigint AS followers
    FROM all_events
    WHERE ev_ts >= v_prev_start AND ev_ts < v_start
  ),
  series_rows AS (
    SELECT
      b.idx,
      b.b_start,
      COALESCE(SUM(e.qty) FILTER (WHERE e.metric = 'view'), 0)::bigint AS views,
      COALESCE(SUM(e.qty) FILTER (WHERE e.metric = 'like'), 0)::bigint AS likes,
      COALESCE(SUM(e.qty) FILTER (WHERE e.metric = 'reply'), 0)::bigint AS replies,
      COALESCE(SUM(e.qty) FILTER (WHERE e.metric = 'repost'), 0)::bigint AS reposts,
      COALESCE(SUM(e.qty) FILTER (WHERE e.metric = 'bookmark'), 0)::bigint AS bookmarks,
      COALESCE(SUM(e.qty) FILTER (WHERE e.metric IN ('like','reply','repost','bookmark','expand','link')), 0)::bigint AS engagements,
      COALESCE(SUM(e.qty) FILTER (WHERE e.metric = 'visit'), 0)::bigint AS visits,
      COALESCE(SUM(e.qty) FILTER (WHERE e.metric = 'follower'), 0)::bigint AS followers
    FROM buckets b
    LEFT JOIN all_events e
      ON e.ev_ts >= b.b_start AND e.ev_ts < b.b_end
    GROUP BY b.idx, b.b_start
  ),
  post_window_activity AS (
    SELECT
      e.post_id,
      COALESCE(SUM(e.qty) FILTER (WHERE e.metric = 'view'), 0)::bigint AS period_views,
      COALESCE(SUM(e.qty) FILTER (WHERE e.metric IN ('like','reply','repost','bookmark','expand','link')), 0)::bigint AS period_engs
    FROM all_events e
    WHERE e.post_id IS NOT NULL
      AND e.ev_ts >= v_start AND e.ev_ts < v_end
    GROUP BY e.post_id
  ),
  ranked_all AS (
    SELECT
      p.id,
      p.kind,
      p.title,
      p.body,
      p.community_slug,
      c.icon_url AS community_icon_url,
      p.flair,
      p.flair_color,
      p.flair_text_color,
      p.sound_title,
      p.campus,
      COALESCE(p.anonymous_mask, false) AS anonymous_mask,
      p.edited_at,
      COALESCE(p.edit_count, 0) AS edit_count,
      COALESCE(p.views_count, 0) AS views_life,
      (COALESCE(p.likes_count, 0) + COALESCE(p.upvotes_count, 0)) AS likes_life,
      COALESCE(p.upvotes_count, 0) AS upvotes_count,
      COALESCE(p.downvotes_count, 0) AS downvotes_count,
      COALESCE(p.replies_count, 0) AS replies_life,
      COALESCE(p.reposts_count, 0) AS reposts_life,
      COALESCE(p.bookmarks_count, 0) AS bookmarks_life,
      (COALESCE(p.likes_count, 0) + COALESCE(p.upvotes_count, 0) + COALESCE(p.replies_count, 0) + COALESCE(p.reposts_count, 0) + COALESCE(p.bookmarks_count, 0) + COALESCE(p.detail_expands_count, 0) + COALESCE(p.link_clicks_count, 0)) AS eng_life,
      COALESCE(p.published_at, p.created_at) AS created_at_eff,
      COALESCE(p.media_json, '[]'::jsonb) AS media_json,
      COALESCE(pwa.period_views, 0) AS period_views,
      COALESCE(pwa.period_engs, 0) AS period_engs,
      (
        COALESCE(p.published_at, p.created_at) >= v_start AND COALESCE(p.published_at, p.created_at) < v_end
        OR COALESCE(pwa.period_views, 0) > 0
        OR COALESCE(pwa.period_engs, 0) > 0
      ) AS in_period
    FROM public.posts p
    LEFT JOIN post_window_activity pwa ON pwa.post_id = p.id
    LEFT JOIN public.communities c ON p.community_slug IS NOT NULL AND lower(c.slug) = lower(p.community_slug)
    WHERE p.author_id = v_uid
      AND p.deleted_at IS NULL
      AND p.status = 'published'
      AND (p.scheduled_for IS NULL OR p.scheduled_for <= now())
  ),
  top_pick AS (
    SELECT *
    FROM ranked_all
    WHERE in_period OR NOT EXISTS (SELECT 1 FROM ranked_all r2 WHERE r2.in_period)
    ORDER BY
      period_views DESC,
      period_engs DESC,
      views_life DESC,
      likes_life DESC,
      created_at_eff DESC
    LIMIT 5
  )
  SELECT
    ct.views, ct.likes, ct.replies, ct.reposts, ct.bookmarks, ct.expands, ct.links, ct.visits, ct.followers,
    pt.views, pt.engagements, pt.visits, pt.followers,
    COALESCE((
      SELECT jsonb_agg(jsonb_build_object(
        'label', CASE
          WHEN v_range = '1Y' THEN to_char(s.b_start, 'Mon')
          WHEN v_range = '7D' THEN to_char(s.b_start, 'Dy')
          ELSE to_char(s.b_start, 'Mon DD')
        END,
        'views', s.views,
        'impressions', s.views,
        'likes', s.likes,
        'replies', s.replies,
        'reposts', s.reposts,
        'bookmarks', s.bookmarks,
        'profile_visits', s.visits,
        'new_followers', s.followers,
        'engagements', s.engagements
      ) ORDER BY s.idx ASC)
      FROM series_rows s
    ), '[]'::jsonb),
    COALESCE((
      SELECT jsonb_agg(jsonb_build_object(
        'id', tp.id,
        'kind', tp.kind,
        'title', tp.title,
        'body', left(COALESCE(tp.body, ''), 400),
        'community_slug', tp.community_slug,
        'community_icon_url', tp.community_icon_url,
        'flair', tp.flair,
        'flair_color', tp.flair_color,
        'flair_text_color', tp.flair_text_color,
        'sound_title', tp.sound_title,
        'campus', tp.campus,
        'anonymous_mask', tp.anonymous_mask,
        'edited_at', tp.edited_at,
        'edit_count', tp.edit_count,
        'views', tp.views_life,
        'impressions', tp.views_life,
        'likes', tp.likes_life,
        'upvotes_count', tp.upvotes_count,
        'downvotes_count', tp.downvotes_count,
        'replies', tp.replies_life,
        'reposts', tp.reposts_life,
        'bookmarks', tp.bookmarks_life,
        'engagements', tp.eng_life,
        'engagement_rate', CASE WHEN tp.views_life > 0 THEN round((tp.eng_life::numeric * 100.0) / tp.views_life::numeric, 1) ELSE 0 END,
        'created_at', tp.created_at_eff,
        'media_json', tp.media_json,
        'media_url', CASE
          WHEN jsonb_typeof(tp.media_json) = 'array' AND jsonb_array_length(tp.media_json) > 0
            THEN COALESCE(tp.media_json -> 0 ->> 'thumbnail_url', tp.media_json -> 0 ->> 'url')
          ELSE NULL
        END
      ) ORDER BY tp.period_views DESC, tp.period_engs DESC, tp.views_life DESC, tp.likes_life DESC, tp.created_at_eff DESC)
      FROM top_pick tp
    ), '[]'::jsonb)
  INTO
    v_total_views, v_total_likes, v_total_replies, v_total_reposts, v_total_bookmarks,
    v_detail_expands, v_link_clicks, v_total_visits, v_new_followers,
    v_prev_views, v_prev_engagements, v_prev_visits, v_prev_new_followers,
    v_series, v_top_posts
  FROM cur_totals ct
  CROSS JOIN prev_totals pt;

  v_engagements := v_total_likes + v_total_replies + v_total_reposts + v_total_bookmarks + v_detail_expands + v_link_clicks;

  IF v_total_views > 0 THEN
    v_eng_rate := round((v_engagements::numeric * 100.0) / v_total_views::numeric, 1);
  END IF;

  IF v_prev_views > 0 THEN
    v_views_pct := round(((v_total_views - v_prev_views)::numeric * 100.0) / v_prev_views::numeric, 1);
  END IF;
  IF v_prev_engagements > 0 THEN
    v_eng_pct := round(((v_engagements - v_prev_engagements)::numeric * 100.0) / v_prev_engagements::numeric, 1);
  END IF;
  IF v_prev_visits > 0 THEN
    v_visits_pct := round(((v_total_visits - v_prev_visits)::numeric * 100.0) / v_prev_visits::numeric, 1);
  END IF;
  IF v_prev_new_followers > 0 THEN
    v_new_fol_pct := round(((v_new_followers - v_prev_new_followers)::numeric * 100.0) / v_prev_new_followers::numeric, 1);
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'range', v_range,
    'views', v_total_views,
    'impressions', v_total_views,
    'likes', v_total_likes,
    'replies', v_total_replies,
    'reposts', v_total_reposts,
    'bookmarks', v_total_bookmarks,
    'followers', v_followers,
    'profile_visits', v_total_visits,
    'new_followers', v_new_followers,
    'detail_expands', v_detail_expands,
    'link_clicks', v_link_clicks,
    'engagements', v_engagements,
    'engagement_rate', v_eng_rate,
    'totals', jsonb_build_object(
      'views', v_total_views,
      'impressions', v_total_views,
      'likes', v_total_likes,
      'replies', v_total_replies,
      'reposts', v_total_reposts,
      'bookmarks', v_total_bookmarks,
      'followers', v_followers,
      'profile_visits', v_total_visits,
      'new_followers', v_new_followers,
      'detail_expands', v_detail_expands,
      'link_clicks', v_link_clicks,
      'engagements', v_engagements,
      'engagement_rate', v_eng_rate
    ),
    'previous', jsonb_build_object(
      'views', v_prev_views,
      'engagements', v_prev_engagements,
      'profile_visits', v_prev_visits,
      'new_followers', v_prev_new_followers
    ),
    'deltas', jsonb_build_object(
      'views_pct', v_views_pct,
      'engagements_pct', v_eng_pct,
      'profile_visits_pct', v_visits_pct,
      'new_followers_pct', v_new_fol_pct
    ),
    'content_breakdown', jsonb_build_object(
      'posts_count', v_posts_count,
      'pulse_count', v_pulse_count,
      'squad_count', v_squad_count,
      'reel_count', v_reel_count,
      'total_posts_count', v_total_posts_count,
      'total_pulse_count', v_total_pulse_count,
      'total_squad_count', v_total_squad_count,
      'total_reel_count', v_total_reel_count
    ),
    'top_posts', v_top_posts,
    'series', v_series
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.fetch_post_analytics(p_post_id uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_post public.posts%ROWTYPE;
  v_author public.profiles%ROWTYPE;
  v_comm_icon text;
  v_post_ts timestamptz;
  v_pqv_unique bigint := 0;
  v_legacy_views bigint := 0;
  v_impressions bigint := 0;
  v_likes bigint := 0;
  v_upvotes bigint := 0;
  v_downvotes bigint := 0;
  v_reposts bigint := 0;
  v_quotes bigint := 0;
  v_replies bigint := 0;
  v_bookmarks bigint := 0;
  v_detail_expands bigint := 0;
  v_profile_visits bigint := 0;
  v_link_clicks bigint := 0;
  v_new_followers bigint := 0;
  v_engagements bigint := 0;
  v_eng_rate numeric := 0;
  v_series jsonb := '[]'::jsonb;
  v_start timestamptz := date_trunc('day', now()) - interval '6 days';
  v_end timestamptz := date_trunc('day', now()) + interval '1 day';
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_post FROM public.posts WHERE id = p_post_id;
  IF NOT FOUND OR v_post.deleted_at IS NOT NULL THEN
    RAISE EXCEPTION 'Post not found';
  END IF;

  IF v_post.author_id <> v_uid THEN
    RAISE EXCEPTION 'You can only view analytics for your own posts';
  END IF;

  SELECT * INTO v_author FROM public.profiles WHERE id = v_post.author_id;
  v_post_ts := COALESCE(v_post.published_at, v_post.created_at);

  IF v_post.community_slug IS NOT NULL AND btrim(v_post.community_slug) <> '' THEN
    SELECT c.icon_url INTO v_comm_icon
      FROM public.communities c
     WHERE lower(c.slug) = lower(v_post.community_slug)
     LIMIT 1;
  END IF;

  SELECT count(DISTINCT pqv.viewer_id)::bigint
    INTO v_pqv_unique
    FROM public.post_qualified_views pqv
   WHERE pqv.post_id = v_post.id
     AND pqv.viewer_id <> v_post.author_id;

  v_impressions := GREATEST(0, COALESCE(v_post.views_count, 0), v_pqv_unique);
  v_legacy_views := GREATEST(0, v_impressions - v_pqv_unique);

  SELECT GREATEST(0, COALESCE(v_post.likes_count, 0), count(*) FILTER (WHERE kind = 'like')::bigint),
         GREATEST(0, COALESCE(v_post.reposts_count, 0), count(*) FILTER (WHERE kind = 'repost')::bigint),
         GREATEST(0, COALESCE(v_post.bookmarks_count, 0), count(*) FILTER (WHERE kind = 'bookmark')::bigint)
    INTO v_likes, v_reposts, v_bookmarks
    FROM public.post_engagements
   WHERE post_id = v_post.id;

  SELECT GREATEST(0, COALESCE(v_post.upvotes_count, 0), count(*) FILTER (WHERE vote = 1)::bigint),
         GREATEST(0, COALESCE(v_post.downvotes_count, 0), count(*) FILTER (WHERE vote = -1)::bigint)
    INTO v_upvotes, v_downvotes
    FROM public.squad_votes
   WHERE post_id = v_post.id;

  SELECT GREATEST(0, COALESCE(v_post.detail_expands_count, 0), count(*) FILTER (WHERE event_kind = 'detail_expand')::bigint),
         GREATEST(0, COALESCE(v_post.profile_visits_count, 0), count(*) FILTER (WHERE event_kind = 'profile_visit')::bigint),
         GREATEST(0, COALESCE(v_post.link_clicks_count, 0), count(*) FILTER (WHERE event_kind = 'link_click')::bigint),
         GREATEST(0, COALESCE(v_post.follows_from_post_count, 0), count(*) FILTER (WHERE event_kind = 'follow')::bigint)
    INTO v_detail_expands, v_profile_visits, v_link_clicks, v_new_followers
    FROM public.post_analytics_events
   WHERE post_id = v_post.id;

  SELECT count(*)::bigint INTO v_quotes
    FROM public.posts q
   WHERE q.quoted_post_id = v_post.id
     AND q.deleted_at IS NULL
     AND q.status = 'published';

  SELECT count(*)::bigint INTO v_replies
    FROM public.post_comments c
   WHERE c.post_id = v_post.id
     AND c.deleted_at IS NULL;

  v_replies := GREATEST(v_replies, COALESCE(v_post.replies_count, 0));

  v_engagements := v_likes + v_upvotes + v_replies + v_reposts + v_quotes
    + v_bookmarks + v_detail_expands + v_profile_visits + v_link_clicks + v_new_followers;

  IF v_impressions > 0 THEN
    v_eng_rate := round((v_engagements::numeric * 100.0) / v_impressions::numeric, 1);
  END IF;

  -- Attribute each unique non-author viewer to their FIRST view timestamp (no cross-day double-counting)
  -- and attribute any legacy counter delta to v_post_ts if inside the 7-day window.
  WITH first_views AS (
    SELECT pqv.viewer_id, MIN(pqv.created_at) AS ev_ts
    FROM public.post_qualified_views pqv
    WHERE pqv.post_id = v_post.id
      AND pqv.viewer_id <> v_post.author_id
    GROUP BY pqv.viewer_id
  ),
  buckets AS (
    SELECT
      g AS idx,
      v_start + (g * interval '1 day') AS b_start,
      v_start + ((g + 1) * interval '1 day') AS b_end
    FROM generate_series(0, 6) AS g
  )
  SELECT COALESCE(jsonb_agg(
    jsonb_build_object(
      'label', to_char(b.b_start, 'Mon DD'),
      'views', COALESCE(cnt.c, 0) + CASE WHEN v_legacy_views > 0 AND v_post_ts >= b.b_start AND v_post_ts < b.b_end THEN v_legacy_views ELSE 0 END,
      'impressions', COALESCE(cnt.c, 0) + CASE WHEN v_legacy_views > 0 AND v_post_ts >= b.b_start AND v_post_ts < b.b_end THEN v_legacy_views ELSE 0 END
    ) ORDER BY b.idx ASC
  ), '[]'::jsonb)
  INTO v_series
  FROM buckets b
  LEFT JOIN LATERAL (
    SELECT count(*)::bigint AS c
    FROM first_views fv
    WHERE fv.ev_ts >= b.b_start
      AND fv.ev_ts < b.b_end
  ) cnt ON true;

  RETURN jsonb_build_object(
    'ok', true,
    'post', jsonb_build_object(
      'id', v_post.id,
      'kind', v_post.kind,
      'title', v_post.title,
      'body', v_post.body,
      'media_json', COALESCE(v_post.media_json, '[]'::jsonb),
      'community_slug', v_post.community_slug,
      'community_icon_url', v_comm_icon,
      'flair', v_post.flair,
      'flair_color', v_post.flair_color,
      'flair_text_color', v_post.flair_text_color,
      'sound_title', v_post.sound_title,
      'campus', v_post.campus,
      'anonymous_mask', COALESCE(v_post.anonymous_mask, false),
      'edited_at', v_post.edited_at,
      'edit_count', COALESCE(v_post.edit_count, 0),
      'created_at', v_post.created_at,
      'published_at', v_post_ts,
      'author', jsonb_build_object(
        'id', v_author.id,
        'handle', v_author.handle,
        'display_name', v_author.display_name,
        'avatar_url', v_author.avatar_url,
        'avatar_shape', COALESCE(v_author.avatar_shape, 'circle'),
        'account_tier', COALESCE(v_author.account_tier, 'free'),
        'verified_since', v_author.verified_since,
        'affiliated_org', v_author.affiliated_org,
        'affiliated_org_avatar_url', v_author.affiliated_org_avatar_url
      )
    ),
    'impressions', v_impressions,
    'views', v_impressions,
    'engagements', v_engagements,
    'engagement_rate', v_eng_rate,
    'likes', v_likes,
    'upvotes', v_upvotes,
    'downvotes', v_downvotes,
    'score', (v_upvotes - v_downvotes),
    'replies', v_replies,
    'reposts', v_reposts,
    'quotes', v_quotes,
    'bookmarks', v_bookmarks,
    'detail_expands', v_detail_expands,
    'profile_visits', v_profile_visits,
    'link_clicks', v_link_clicks,
    'new_followers', v_new_followers,
    'avg_dwell_sec', round(COALESCE(v_post.avg_dwell_ms, 0)::numeric / 1000.0, 1),
    'watch_completions', GREATEST(0, COALESCE(v_post.watch_completions_count, 0)),
    'series', v_series
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.fetch_my_analytics(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.fetch_my_analytics(text) TO authenticated, service_role;

REVOKE ALL ON FUNCTION public.fetch_post_analytics(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.fetch_post_analytics(uuid) TO authenticated, service_role;
