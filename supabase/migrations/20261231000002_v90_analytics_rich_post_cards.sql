-- v90: Enrich fetch_my_analytics.top_posts and fetch_post_analytics.post
-- so Account Analytics ("Top performing posts") and Post Analytics ("Post activity")
-- render authentic Pulse, Squad, and Reel cards matching their respective feeds.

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

  IF v_post.community_slug IS NOT NULL AND btrim(v_post.community_slug) <> '' THEN
    SELECT c.icon_url INTO v_comm_icon
      FROM public.communities c
     WHERE lower(c.slug) = lower(v_post.community_slug)
     LIMIT 1;
  END IF;

  v_impressions := GREATEST(0, COALESCE(v_post.views_count, 0));
  v_likes := GREATEST(0, COALESCE(v_post.likes_count, 0));
  v_upvotes := GREATEST(0, COALESCE(v_post.upvotes_count, 0));
  v_downvotes := GREATEST(0, COALESCE(v_post.downvotes_count, 0));
  v_reposts := GREATEST(0, COALESCE(v_post.reposts_count, 0));
  v_bookmarks := GREATEST(0, COALESCE(v_post.bookmarks_count, 0));
  v_detail_expands := GREATEST(0, COALESCE(v_post.detail_expands_count, 0));
  v_profile_visits := GREATEST(0, COALESCE(v_post.profile_visits_count, 0));
  v_link_clicks := GREATEST(0, COALESCE(v_post.link_clicks_count, 0));
  v_new_followers := GREATEST(0, COALESCE(v_post.follows_from_post_count, 0));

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

  WITH buckets AS (
    SELECT g AS idx, v_start + (g * interval '1 day') AS b_start, v_start + ((g + 1) * interval '1 day') AS b_end
      FROM generate_series(0, 6) AS g
  )
  SELECT COALESCE(jsonb_agg(
    jsonb_build_object(
      'label', to_char(b.b_start, 'Mon DD'),
      'views', COALESCE(cnt.c, 0),
      'impressions', COALESCE(cnt.c, 0)
    ) ORDER BY b.idx ASC
  ), '[]'::jsonb)
  INTO v_series
  FROM buckets b
  LEFT JOIN LATERAL (
    SELECT count(DISTINCT pqv.viewer_id)::bigint AS c
      FROM public.post_qualified_views pqv
     WHERE pqv.post_id = v_post.id
       AND pqv.viewer_id <> v_post.author_id
       AND pqv.created_at >= b.b_start
       AND pqv.created_at < b.b_end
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
      'published_at', COALESCE(v_post.published_at, v_post.created_at),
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

CREATE OR REPLACE FUNCTION public.fetch_my_analytics(p_range text DEFAULT '28D'::text)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_range text := upper(btrim(COALESCE(p_range, '28D')));
  v_buckets int; v_step interval; v_span interval; v_start timestamptz;
  v_end timestamptz := date_trunc('day', now()) + interval '1 day';
  v_prev_start timestamptz;
  v_followers bigint := 0; v_total_views bigint := 0; v_pqv_views bigint := 0; v_post_views_sum bigint := 0;
  v_total_likes bigint := 0; v_total_replies bigint := 0; v_total_reposts bigint := 0; v_total_bookmarks bigint := 0;
  v_total_visits bigint := 0; v_new_followers bigint := 0; v_detail_expands bigint := 0; v_link_clicks bigint := 0;
  v_engagements bigint := 0; v_eng_rate numeric := 0;
  v_prev_views bigint := 0; v_prev_engagements bigint := 0; v_prev_visits bigint := 0; v_prev_new_followers bigint := 0;
  v_views_pct numeric := NULL; v_eng_pct numeric := NULL; v_visits_pct numeric := NULL; v_new_fol_pct numeric := NULL;
  v_posts_count int := 0; v_pulse_count int := 0; v_squad_count int := 0; v_reel_count int := 0;
  v_series jsonb := '[]'::jsonb; v_top_posts jsonb := '[]'::jsonb;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF v_range = '7D' THEN v_buckets := 7; v_step := interval '1 day'; v_span := interval '7 days'; v_start := v_end - v_span;
  ELSIF v_range = '90D' THEN v_buckets := 12; v_step := interval '7 days'; v_span := interval '84 days'; v_start := v_end - v_span;
  ELSIF v_range = '1Y' THEN v_buckets := 12; v_step := interval '1 month'; v_end := date_trunc('month', now()) + interval '1 month'; v_span := interval '12 months'; v_start := v_end - v_span;
  ELSE v_range := '28D'; v_buckets := 14; v_step := interval '2 days'; v_span := interval '28 days'; v_start := v_end - v_span;
  END IF;
  v_prev_start := v_start - v_span;
  SELECT COALESCE(followers_count, 0) INTO v_followers FROM public.profiles WHERE id = v_uid;
  SELECT count(*)::int, count(*) FILTER (WHERE kind = 'pulse')::int, count(*) FILTER (WHERE kind = 'squad')::int, count(*) FILTER (WHERE kind = 'reel')::int,
    COALESCE(SUM(views_count), 0), COALESCE(SUM(likes_count), 0), COALESCE(SUM(replies_count), 0), COALESCE(SUM(reposts_count), 0),
    COALESCE(SUM(bookmarks_count), 0), COALESCE(SUM(detail_expands_count), 0), COALESCE(SUM(link_clicks_count), 0)
  INTO v_posts_count, v_pulse_count, v_squad_count, v_reel_count, v_post_views_sum, v_total_likes, v_total_replies, v_total_reposts, v_total_bookmarks, v_detail_expands, v_link_clicks
  FROM public.posts WHERE author_id = v_uid AND deleted_at IS NULL AND status = 'published'
    AND (scheduled_for IS NULL OR scheduled_for <= now())
    AND COALESCE(published_at, created_at) >= v_start AND COALESCE(published_at, created_at) < v_end;
  SELECT count(DISTINCT (pqv.post_id, pqv.viewer_id))::bigint INTO v_pqv_views
    FROM public.post_qualified_views pqv JOIN public.posts p ON p.id = pqv.post_id
   WHERE p.author_id = v_uid AND p.deleted_at IS NULL AND p.status = 'published' AND pqv.viewer_id <> v_uid
     AND pqv.created_at >= v_start AND pqv.created_at < v_end;
  v_total_views := GREATEST(v_pqv_views, v_post_views_sum);
  SELECT count(*)::bigint INTO v_total_visits FROM public.profile_visits pv
   WHERE pv.profile_id = v_uid AND (pv.visitor_id IS NULL OR pv.visitor_id <> v_uid) AND pv.visited_at >= v_start AND pv.visited_at < v_end;
  SELECT count(*)::bigint INTO v_new_followers FROM public.follows f WHERE f.followee_id = v_uid AND f.created_at >= v_start AND f.created_at < v_end;
  v_engagements := v_total_likes + v_total_replies + v_total_reposts + v_total_bookmarks + v_detail_expands + v_link_clicks;
  IF v_total_views > 0 THEN v_eng_rate := round((v_engagements::numeric * 100.0) / v_total_views::numeric, 1); END IF;
  SELECT count(DISTINCT (pqv.post_id, pqv.viewer_id))::bigint INTO v_prev_views
    FROM public.post_qualified_views pqv JOIN public.posts p ON p.id = pqv.post_id
   WHERE p.author_id = v_uid AND p.deleted_at IS NULL AND pqv.viewer_id <> v_uid AND pqv.created_at >= v_prev_start AND pqv.created_at < v_start;
  SELECT (
    (SELECT count(*)::bigint FROM public.post_engagements pe JOIN public.posts p ON p.id = pe.post_id WHERE p.author_id = v_uid AND pe.kind IN ('like','repost','bookmark') AND pe.created_at >= v_prev_start AND pe.created_at < v_start)
    + (SELECT count(*)::bigint FROM public.post_comments c JOIN public.posts p ON p.id = c.post_id WHERE p.author_id = v_uid AND c.deleted_at IS NULL AND c.created_at >= v_prev_start AND c.created_at < v_start)
    + (SELECT count(*)::bigint FROM public.squad_votes sv JOIN public.posts p ON p.id = sv.post_id WHERE p.author_id = v_uid AND sv.vote = 1 AND sv.updated_at >= v_prev_start AND sv.updated_at < v_start)
    + (SELECT count(*)::bigint FROM public.post_analytics_events pae JOIN public.posts p ON p.id = pae.post_id WHERE p.author_id = v_uid AND pae.event_kind IN ('detail_expand','link_click') AND pae.created_at >= v_prev_start AND pae.created_at < v_start)
  ) INTO v_prev_engagements;
  SELECT count(*)::bigint INTO v_prev_visits FROM public.profile_visits pv WHERE pv.profile_id = v_uid AND (pv.visitor_id IS NULL OR pv.visitor_id <> v_uid) AND pv.visited_at >= v_prev_start AND pv.visited_at < v_start;
  SELECT count(*)::bigint INTO v_prev_new_followers FROM public.follows f WHERE f.followee_id = v_uid AND f.created_at >= v_prev_start AND f.created_at < v_start;
  IF v_prev_views > 0 THEN v_views_pct := round(((v_total_views - v_prev_views)::numeric * 100.0) / v_prev_views::numeric, 1); END IF;
  IF v_prev_engagements > 0 THEN v_eng_pct := round(((v_engagements - v_prev_engagements)::numeric * 100.0) / v_prev_engagements::numeric, 1); END IF;
  IF v_prev_visits > 0 THEN v_visits_pct := round(((v_total_visits - v_prev_visits)::numeric * 100.0) / v_prev_visits::numeric, 1); END IF;
  IF v_prev_new_followers > 0 THEN v_new_fol_pct := round(((v_new_followers - v_prev_new_followers)::numeric * 100.0) / v_prev_new_followers::numeric, 1); END IF;
  WITH buckets AS (SELECT g AS idx, v_start + (g * v_step) AS b_start, v_start + ((g + 1) * v_step) AS b_end FROM generate_series(0, v_buckets - 1) AS g)
  SELECT COALESCE(jsonb_agg(jsonb_build_object(
    'label', CASE WHEN v_range = '1Y' THEN to_char(b.b_start, 'Mon') WHEN v_range = '7D' THEN to_char(b.b_start, 'Dy') ELSE to_char(b.b_start, 'Mon DD') END,
    'views', COALESCE(vw.c, 0), 'impressions', COALESCE(vw.c, 0),
    'likes', COALESCE(eg.likes_c, 0), 'replies', COALESCE(rp.c, 0), 'reposts', COALESCE(eg.reposts_c, 0), 'bookmarks', COALESCE(eg.bookmarks_c, 0),
    'profile_visits', COALESCE(vs.c, 0), 'new_followers', COALESCE(fl.c, 0),
    'engagements', (COALESCE(eg.likes_c, 0) + COALESCE(rp.c, 0) + COALESCE(eg.reposts_c, 0) + COALESCE(eg.bookmarks_c, 0) + COALESCE(ae.c, 0))
  ) ORDER BY b.idx ASC), '[]'::jsonb) INTO v_series FROM buckets b
  LEFT JOIN LATERAL (SELECT count(DISTINCT (pqv.post_id, pqv.viewer_id))::bigint AS c FROM public.post_qualified_views pqv JOIN public.posts p ON p.id = pqv.post_id WHERE p.author_id = v_uid AND p.deleted_at IS NULL AND pqv.viewer_id <> v_uid AND pqv.created_at >= b.b_start AND pqv.created_at < b.b_end) vw ON true
  LEFT JOIN LATERAL (SELECT count(*) FILTER (WHERE pe.kind = 'like')::bigint AS likes_c, count(*) FILTER (WHERE pe.kind = 'repost')::bigint AS reposts_c, count(*) FILTER (WHERE pe.kind = 'bookmark')::bigint AS bookmarks_c FROM public.post_engagements pe JOIN public.posts p ON p.id = pe.post_id WHERE p.author_id = v_uid AND p.deleted_at IS NULL AND pe.created_at >= b.b_start AND pe.created_at < b.b_end) eg ON true
  LEFT JOIN LATERAL (SELECT count(*)::bigint AS c FROM public.post_comments c JOIN public.posts p ON p.id = c.post_id WHERE p.author_id = v_uid AND p.deleted_at IS NULL AND c.deleted_at IS NULL AND c.created_at >= b.b_start AND c.created_at < b.b_end) rp ON true
  LEFT JOIN LATERAL (SELECT count(*)::bigint AS c FROM public.post_analytics_events pae JOIN public.posts p ON p.id = pae.post_id WHERE p.author_id = v_uid AND p.deleted_at IS NULL AND pae.event_kind IN ('detail_expand','link_click') AND pae.created_at >= b.b_start AND pae.created_at < b.b_end) ae ON true
  LEFT JOIN LATERAL (SELECT count(*)::bigint AS c FROM public.profile_visits pv WHERE pv.profile_id = v_uid AND (pv.visitor_id IS NULL OR pv.visitor_id <> v_uid) AND pv.visited_at >= b.b_start AND pv.visited_at < b.b_end) vs ON true
  LEFT JOIN LATERAL (SELECT count(*)::bigint AS c FROM public.follows f WHERE f.followee_id = v_uid AND f.created_at >= b.b_start AND f.created_at < b.b_end) fl ON true;
  SELECT COALESCE(jsonb_agg(row_json ORDER BY views_sort DESC, likes_sort DESC), '[]'::jsonb) INTO v_top_posts FROM (
    SELECT COALESCE(p.views_count, 0) AS views_sort, COALESCE(p.likes_count, 0) AS likes_sort,
      jsonb_build_object(
        'id', p.id, 'kind', p.kind, 'title', p.title, 'body', left(coalesce(p.body, ''), 400),
        'community_slug', p.community_slug, 'community_icon_url', c.icon_url,
        'flair', p.flair, 'flair_color', p.flair_color, 'flair_text_color', p.flair_text_color,
        'sound_title', p.sound_title, 'campus', p.campus, 'anonymous_mask', COALESCE(p.anonymous_mask, false),
        'edited_at', p.edited_at, 'edit_count', COALESCE(p.edit_count, 0),
        'views', COALESCE(p.views_count, 0), 'impressions', COALESCE(p.views_count, 0),
        'likes', COALESCE(p.likes_count, 0) + COALESCE(p.upvotes_count, 0),
        'upvotes_count', COALESCE(p.upvotes_count, 0), 'downvotes_count', COALESCE(p.downvotes_count, 0),
        'replies', COALESCE(p.replies_count, 0), 'reposts', COALESCE(p.reposts_count, 0), 'bookmarks', COALESCE(p.bookmarks_count, 0),
        'engagements', (COALESCE(p.likes_count, 0) + COALESCE(p.upvotes_count, 0) + COALESCE(p.replies_count, 0) + COALESCE(p.reposts_count, 0) + COALESCE(p.bookmarks_count, 0) + COALESCE(p.detail_expands_count, 0) + COALESCE(p.link_clicks_count, 0)),
        'engagement_rate', CASE WHEN COALESCE(p.views_count, 0) > 0 THEN round(((COALESCE(p.likes_count, 0) + COALESCE(p.upvotes_count, 0) + COALESCE(p.replies_count, 0) + COALESCE(p.reposts_count, 0) + COALESCE(p.bookmarks_count, 0) + COALESCE(p.detail_expands_count, 0) + COALESCE(p.link_clicks_count, 0))::numeric * 100.0) / p.views_count::numeric, 1) ELSE 0 END,
        'created_at', COALESCE(p.published_at, p.created_at),
        'media_json', COALESCE(p.media_json, '[]'::jsonb),
        'media_url', CASE WHEN jsonb_typeof(p.media_json) = 'array' AND jsonb_array_length(p.media_json) > 0 THEN COALESCE(p.media_json -> 0 ->> 'thumbnail_url', p.media_json -> 0 ->> 'url') ELSE NULL END
      ) AS row_json
    FROM public.posts p
    LEFT JOIN public.communities c ON p.community_slug IS NOT NULL AND lower(c.slug) = lower(p.community_slug)
    WHERE p.author_id = v_uid AND p.deleted_at IS NULL AND p.status = 'published'
      AND (p.scheduled_for IS NULL OR p.scheduled_for <= now())
      AND COALESCE(p.published_at, p.created_at) >= v_start AND COALESCE(p.published_at, p.created_at) < v_end
    ORDER BY COALESCE(p.views_count, 0) DESC, (COALESCE(p.likes_count, 0) + COALESCE(p.upvotes_count, 0)) DESC, COALESCE(p.published_at, p.created_at) DESC
    LIMIT 5
  ) tp;
  RETURN jsonb_build_object(
    'ok', true, 'range', v_range, 'views', v_total_views, 'impressions', v_total_views,
    'likes', v_total_likes, 'replies', v_total_replies, 'reposts', v_total_reposts, 'bookmarks', v_total_bookmarks,
    'followers', v_followers, 'profile_visits', v_total_visits, 'new_followers', v_new_followers,
    'detail_expands', v_detail_expands, 'link_clicks', v_link_clicks, 'engagements', v_engagements, 'engagement_rate', v_eng_rate,
    'totals', jsonb_build_object('views', v_total_views, 'impressions', v_total_views, 'likes', v_total_likes, 'replies', v_total_replies, 'reposts', v_total_reposts, 'bookmarks', v_total_bookmarks, 'followers', v_followers, 'profile_visits', v_total_visits, 'new_followers', v_new_followers, 'detail_expands', v_detail_expands, 'link_clicks', v_link_clicks, 'engagements', v_engagements, 'engagement_rate', v_eng_rate),
    'previous', jsonb_build_object('views', v_prev_views, 'engagements', v_prev_engagements, 'profile_visits', v_prev_visits, 'new_followers', v_prev_new_followers),
    'deltas', jsonb_build_object('views_pct', v_views_pct, 'engagements_pct', v_eng_pct, 'profile_visits_pct', v_visits_pct, 'new_followers_pct', v_new_fol_pct),
    'content_breakdown', jsonb_build_object('posts_count', v_posts_count, 'pulse_count', v_pulse_count, 'squad_count', v_squad_count, 'reel_count', v_reel_count),
    'top_posts', v_top_posts, 'series', v_series
  );
END;
$function$;
