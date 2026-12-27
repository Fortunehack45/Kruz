-- Kruz v30: Prevent self-follow, enable video uploads up to 100MB, atomic delete_own_post RPC,
-- and real range-bucketed fetch_my_analytics(7D | 28D | 90D | 1Y) RPC.

-- 1. Enforce no self-follow at database level
DELETE FROM public.follows WHERE follower_id = followee_id;
DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_follows_no_self') THEN
    ALTER TABLE public.follows
      ADD CONSTRAINT chk_follows_no_self CHECK (follower_id <> followee_id);
  END IF;
END $$;

-- 2. Configure kruz-media bucket for photos & videos (up to 100 MB)
UPDATE storage.buckets
SET public = true,
    file_size_limit = 104857600,
    allowed_mime_types = ARRAY[
      'image/jpeg', 'image/png', 'image/webp', 'image/gif', 'image/heic',
      'video/mp4', 'video/webm', 'video/quicktime', 'video/3gpp', 'video/x-matroska',
      'audio/mpeg', 'audio/mp4', 'audio/webm', 'audio/ogg'
    ]
WHERE name = 'kruz-media';

-- 3. Author-verified delete_own_post RPC (also allows Kruz admins)
CREATE OR REPLACE FUNCTION public.delete_own_post(p_post_id UUID)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, private, pg_temp
AS $$
DECLARE
  v_uid UUID := auth.uid();
  v_author UUID;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  SELECT author_id INTO v_author FROM public.posts WHERE id = p_post_id;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', true, 'deleted', false);
  END IF;
  IF v_author <> v_uid AND NOT private.is_kruz_admin() THEN
    RAISE EXCEPTION 'You can only delete your own posts';
  END IF;
  DELETE FROM public.posts WHERE id = p_post_id;
  RETURN jsonb_build_object('ok', true, 'deleted', true, 'id', p_post_id);
END;
$$;

REVOKE EXECUTE ON FUNCTION public.delete_own_post(UUID) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.delete_own_post(UUID) TO authenticated;

-- 4. Real time-bucketed Creator Analytics RPC (7D, 28D, 90D, 1Y)
CREATE OR REPLACE FUNCTION public.fetch_my_analytics(p_range TEXT DEFAULT '28D')
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
  v_uid UUID := auth.uid();
  v_range TEXT := upper(trim(COALESCE(p_range, '28D')));
  v_buckets INT;
  v_step INTERVAL;
  v_start TIMESTAMPTZ;
  v_end TIMESTAMPTZ := date_trunc('day', now()) + interval '1 day';
  v_series JSONB := '[]'::jsonb;
  v_followers INT := 0;
  v_total_views BIGINT := 0;
  v_total_likes BIGINT := 0;
  v_total_replies BIGINT := 0;
  v_total_reposts BIGINT := 0;
  v_total_bookmarks BIGINT := 0;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  IF v_range = '7D' THEN
    v_buckets := 7;
    v_step := interval '1 day';
    v_start := v_end - interval '7 days';
  ELSIF v_range = '90D' THEN
    v_buckets := 12;
    v_step := interval '7 days';
    v_start := v_end - interval '84 days';
  ELSIF v_range = '1Y' THEN
    v_buckets := 12;
    v_step := interval '1 month';
    v_end := date_trunc('month', now()) + interval '1 month';
    v_start := v_end - interval '12 months';
  ELSE
    v_range := '28D';
    v_buckets := 14;
    v_step := interval '2 days';
    v_start := v_end - interval '28 days';
  END IF;

  SELECT COALESCE(followers_count, 0) INTO v_followers FROM public.profiles WHERE id = v_uid;

  SELECT
    COALESCE(SUM(views_count), 0),
    COALESCE(SUM(likes_count), 0),
    COALESCE(SUM(replies_count), 0),
    COALESCE(SUM(reposts_count), 0),
    COALESCE(SUM(bookmarks_count), 0)
  INTO v_total_views, v_total_likes, v_total_replies, v_total_reposts, v_total_bookmarks
  FROM public.posts
  WHERE author_id = v_uid AND created_at >= v_start AND created_at < v_end;

  WITH buckets AS (
    SELECT
      g AS idx,
      v_start + (g * v_step) AS b_start,
      v_start + ((g + 1) * v_step) AS b_end
    FROM generate_series(0, v_buckets - 1) AS g
  )
  SELECT COALESCE(jsonb_agg(
    jsonb_build_object(
      'label', CASE
        WHEN v_range = '1Y' THEN to_char(b.b_start, 'Mon')
        WHEN v_range = '7D' THEN to_char(b.b_start, 'Dy')
        ELSE to_char(b.b_start, 'Mon DD')
      END,
      'impressions', COALESCE(p.views_sum, 0),
      'engagements', COALESCE(p.eng_sum, 0),
      'likes', COALESCE(p.likes_sum, 0),
      'replies', COALESCE(p.replies_sum, 0),
      'reposts', COALESCE(p.reposts_sum, 0)
    ) ORDER BY b.idx ASC
  ), '[]'::jsonb)
  INTO v_series
  FROM buckets b
  LEFT JOIN LATERAL (
    SELECT
      SUM(views_count)::bigint AS views_sum,
      SUM(likes_count + replies_count + reposts_count)::bigint AS eng_sum,
      SUM(likes_count)::bigint AS likes_sum,
      SUM(replies_count)::bigint AS replies_sum,
      SUM(reposts_count)::bigint AS reposts_sum
    FROM public.posts
    WHERE author_id = v_uid AND created_at >= b.b_start AND created_at < b.b_end
  ) p ON true;

  RETURN jsonb_build_object(
    'range', v_range,
    'views', v_total_views,
    'likes', v_total_likes,
    'replies', v_total_replies,
    'reposts', v_total_reposts,
    'bookmarks', v_total_bookmarks,
    'followers', v_followers,
    'series', v_series
  );
END;
$$;

REVOKE EXECUTE ON FUNCTION public.fetch_my_analytics(TEXT) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.fetch_my_analytics(TEXT) TO authenticated;
