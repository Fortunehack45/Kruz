-- v79: Post lifecycle (draft/scheduled/published), scheduled leak elimination,
-- post_drafts + reminders + 16-key notification preferences, closed-loop ranking affinity,
-- user_blocks filtering, and keyset-paginated fetch_feed_page RPC.

-- 1. public.posts lifecycle columns, backfill, partial indexes, and RLS hardening
ALTER TABLE public.posts
  ADD COLUMN IF NOT EXISTS status text NOT NULL DEFAULT 'published';

ALTER TABLE public.posts DROP CONSTRAINT IF EXISTS posts_status_check;
ALTER TABLE public.posts ADD CONSTRAINT posts_status_check
  CHECK (status IN ('draft', 'scheduled', 'published'));

ALTER TABLE public.posts
  ADD COLUMN IF NOT EXISTS published_at timestamptz NULL;

-- Backfill future scheduled posts vs published posts
UPDATE public.posts
   SET status = 'scheduled',
       published_at = NULL
 WHERE deleted_at IS NULL
   AND scheduled_for IS NOT NULL
   AND scheduled_for > now()
   AND status <> 'draft';

UPDATE public.posts
   SET status = 'published',
       published_at = COALESCE(published_at, scheduled_for, created_at)
 WHERE status = 'published'
   AND published_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_posts_published_feed
  ON public.posts (kind, published_at DESC, id DESC)
  WHERE deleted_at IS NULL AND status = 'published';

CREATE INDEX IF NOT EXISTS idx_posts_scheduled_due
  ON public.posts (scheduled_for ASC)
  WHERE deleted_at IS NULL AND status = 'scheduled';

DROP POLICY IF EXISTS posts_read ON public.posts;
CREATE POLICY posts_read
  ON public.posts
  FOR SELECT
  TO anon, authenticated
  USING (
    (deleted_at IS NULL AND status = 'published' AND (scheduled_for IS NULL OR scheduled_for <= now()))
    OR ((SELECT auth.uid()) = author_id)
  );

DROP POLICY IF EXISTS post_comments_read ON public.post_comments;
CREATE POLICY post_comments_read
  ON public.post_comments
  FOR SELECT
  TO anon, authenticated
  USING (
    EXISTS (
      SELECT 1
        FROM public.posts p
       WHERE p.id = post_comments.post_id
         AND (
           (p.deleted_at IS NULL AND p.status = 'published' AND (p.scheduled_for IS NULL OR p.scheduled_for <= now()))
           OR p.author_id = (SELECT auth.uid())
         )
    )
  );

-- 2. Filter scheduled/draft/deleted posts from views & RPCs
CREATE OR REPLACE VIEW public.v_trending_markets
WITH (security_invoker = true) AS
SELECT
  m.id,
  m.post_id,
  m.ticker,
  m.shares_supply,
  m.heat_score,
  m.volume_kz,
  m.holders_count,
  m.price_floor_kz,
  m.created_at,
  m.updated_at,
  p.body AS post_snippet,
  p.media_json,
  p.campus,
  p.views_count,
  pr.handle AS author_handle,
  pr.display_name AS author_name,
  pr.avatar_url AS author_avatar_url,
  pr.account_tier AS author_tier,
  pr.affiliated_org
FROM public.post_markets m
JOIN public.posts p ON p.id = m.post_id
JOIN public.profiles pr ON pr.id = p.author_id
WHERE p.deleted_at IS NULL
  AND p.status = 'published'
  AND (p.scheduled_for IS NULL OR p.scheduled_for <= now())
  AND COALESCE(pr.is_banned, false) = false
  AND COALESCE(pr.account_status, 'active') <> 'suspended'
ORDER BY m.volume_kz DESC, m.heat_score DESC;

CREATE OR REPLACE FUNCTION public.fetch_my_analytics(p_range text DEFAULT '28D'::text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
DECLARE
  v_uid UUID := (SELECT auth.uid());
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
  WHERE author_id = v_uid
    AND deleted_at IS NULL
    AND status = 'published'
    AND (scheduled_for IS NULL OR scheduled_for <= now())
    AND COALESCE(published_at, created_at) >= v_start
    AND COALESCE(published_at, created_at) < v_end;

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
    WHERE author_id = v_uid
      AND deleted_at IS NULL
      AND status = 'published'
      AND (scheduled_for IS NULL OR scheduled_for <= now())
      AND COALESCE(published_at, created_at) >= b.b_start
      AND COALESCE(published_at, created_at) < b.b_end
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
$function$;

CREATE OR REPLACE FUNCTION public.list_feed_reposted_comments(p_limit integer DEFAULT 20)
RETURNS jsonb
LANGUAGE plpgsql
STABLE SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_safe_limit int := GREATEST(1, LEAST(COALESCE(p_limit, 20), 60));
  v_result jsonb := '[]'::jsonb;
BEGIN
  SELECT COALESCE(jsonb_agg(sub.row_json ORDER BY sub.priority_rank ASC, sub.reposted_at DESC), '[]'::jsonb)
    INTO v_result
  FROM (
    SELECT
      CASE
        WHEN v_uid IS NOT NULL AND ce.user_id = v_uid THEN 0
        WHEN v_uid IS NOT NULL AND EXISTS (
          SELECT 1 FROM public.follows f
          WHERE f.follower_id = v_uid AND f.followee_id = ce.user_id
        ) THEN 1
        ELSE 2
      END AS priority_rank,
      ce.created_at AS reposted_at,
      jsonb_build_object(
        'id', c.id,
        'reposted_at', ce.created_at,
        'reposter_id', rep.id,
        'reposter_handle', rep.handle,
        'reposter_name', coalesce(nullif(rep.display_name, ''), rep.handle),
        'post_id', c.post_id,
        'parent_comment_id', c.parent_comment_id,
        'post_kind', coalesce(p.kind, 'pulse'),
        'community_slug', p.community_slug,
        'post_body', left(coalesce(p.body, ''), 160),
        'post_author_handle', coalesce(pa.handle, ''),
        'post_author_name', coalesce(nullif(pa.display_name, ''), pa.handle, ''),
        'author_id', c.author_id,
        'handle', a.handle,
        'display_name', coalesce(nullif(a.display_name, ''), a.handle),
        'avatar_url', a.avatar_url,
        'avatar_shape', a.avatar_shape,
        'account_tier', a.account_tier,
        'affiliated_org', a.affiliated_org,
        'affiliated_org_avatar_url', a.affiliated_org_avatar_url,
        'body', c.body,
        'media_url', c.media_url,
        'anonymous_mask', c.anonymous_mask,
        'likes_count', coalesce(c.likes_count, 0),
        'reposts_count', coalesce(c.reposts_count, 0),
        'bookmarks_count', coalesce(c.bookmarks_count, 0),
        'quotes_count', coalesce(c.quotes_count, 0),
        'created_at', c.created_at,
        'viewer_liked', CASE WHEN v_uid IS NULL THEN false ELSE EXISTS (
          SELECT 1 FROM public.comment_engagements x
          WHERE x.comment_id = c.id AND x.user_id = v_uid AND x.kind = 'like'
        ) END,
        'viewer_reposted', CASE WHEN v_uid IS NULL THEN false ELSE EXISTS (
          SELECT 1 FROM public.comment_engagements x
          WHERE x.comment_id = c.id AND x.user_id = v_uid AND x.kind = 'repost'
        ) END,
        'viewer_bookmarked', CASE WHEN v_uid IS NULL THEN false ELSE EXISTS (
          SELECT 1 FROM public.comment_engagements x
          WHERE x.comment_id = c.id AND x.user_id = v_uid AND x.kind = 'bookmark'
        ) END
      ) AS row_json
    FROM public.comment_engagements ce
    JOIN public.profiles rep ON rep.id = ce.user_id
    JOIN public.post_comments c ON c.id = ce.comment_id
    JOIN public.profiles a ON a.id = c.author_id
    JOIN public.posts p ON p.id = c.post_id
    LEFT JOIN public.profiles pa ON pa.id = p.author_id
    WHERE ce.kind = 'repost'
      AND c.deleted_at IS NULL
      AND p.deleted_at IS NULL
      AND p.status = 'published'
      AND (p.scheduled_for IS NULL OR p.scheduled_for <= now())
      AND NOT coalesce(rep.is_banned, false)
      AND coalesce(rep.account_status, 'active') <> 'suspended'
      AND NOT coalesce(a.is_banned, false)
      AND coalesce(a.account_status, 'active') <> 'suspended'
      AND (
        v_uid IS NULL
        OR NOT EXISTS (
          SELECT 1 FROM public.user_blocks ub
           WHERE (ub.blocker_id = v_uid AND ub.blocked_id IN (rep.id, a.id, p.author_id))
              OR (ub.blocked_id = v_uid AND ub.blocker_id IN (rep.id, a.id, p.author_id))
        )
      )
    ORDER BY priority_rank ASC, ce.created_at DESC
    LIMIT v_safe_limit
  ) sub;

  RETURN v_result;
END;
$function$;

CREATE OR REPLACE FUNCTION public.list_profile_reposted_comments(p_handle text, p_limit integer DEFAULT 40)
RETURNS jsonb
LANGUAGE plpgsql
STABLE SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean text := lower(btrim(regexp_replace(coalesce(p_handle, ''), '^@+', '')));
  v_safe_limit int := GREATEST(1, LEAST(COALESCE(p_limit, 40), 100));
  v_target_id uuid;
  v_target_suspended boolean := false;
  v_result jsonb := '[]'::jsonb;
BEGIN
  IF v_clean = '' THEN
    RETURN '[]'::jsonb;
  END IF;

  SELECT id, (coalesce(is_banned, false) OR account_status = 'suspended')
    INTO v_target_id, v_target_suspended
  FROM public.profiles
  WHERE lower(handle) = v_clean
  LIMIT 1;

  IF v_target_id IS NULL OR v_target_suspended THEN
    RETURN '[]'::jsonb;
  END IF;

  IF v_uid IS NOT NULL AND EXISTS (
    SELECT 1 FROM public.user_blocks ub
     WHERE (ub.blocker_id = v_uid AND ub.blocked_id = v_target_id)
        OR (ub.blocker_id = v_target_id AND ub.blocked_id = v_uid)
  ) THEN
    RETURN '[]'::jsonb;
  END IF;

  SELECT COALESCE(jsonb_agg(sub.row_json ORDER BY sub.reposted_at DESC), '[]'::jsonb)
    INTO v_result
  FROM (
    SELECT
      ce.created_at AS reposted_at,
      jsonb_build_object(
        'id', c.id,
        'reposted_at', ce.created_at,
        'reposter_id', rep.id,
        'reposter_handle', rep.handle,
        'reposter_name', coalesce(nullif(rep.display_name, ''), rep.handle),
        'post_id', c.post_id,
        'parent_comment_id', c.parent_comment_id,
        'post_kind', coalesce(p.kind, 'pulse'),
        'community_slug', p.community_slug,
        'post_body', left(coalesce(p.body, ''), 160),
        'post_author_handle', coalesce(pa.handle, ''),
        'post_author_name', coalesce(nullif(pa.display_name, ''), pa.handle, ''),
        'author_id', c.author_id,
        'handle', a.handle,
        'display_name', coalesce(nullif(a.display_name, ''), a.handle),
        'avatar_url', a.avatar_url,
        'avatar_shape', a.avatar_shape,
        'account_tier', a.account_tier,
        'affiliated_org', a.affiliated_org,
        'affiliated_org_avatar_url', a.affiliated_org_avatar_url,
        'body', c.body,
        'media_url', c.media_url,
        'anonymous_mask', c.anonymous_mask,
        'likes_count', coalesce(c.likes_count, 0),
        'reposts_count', coalesce(c.reposts_count, 0),
        'bookmarks_count', coalesce(c.bookmarks_count, 0),
        'quotes_count', coalesce(c.quotes_count, 0),
        'created_at', c.created_at,
        'viewer_liked', CASE WHEN v_uid IS NULL THEN false ELSE EXISTS (
          SELECT 1 FROM public.comment_engagements x
          WHERE x.comment_id = c.id AND x.user_id = v_uid AND x.kind = 'like'
        ) END,
        'viewer_reposted', CASE WHEN v_uid IS NULL THEN false ELSE EXISTS (
          SELECT 1 FROM public.comment_engagements x
          WHERE x.comment_id = c.id AND x.user_id = v_uid AND x.kind = 'repost'
        ) END,
        'viewer_bookmarked', CASE WHEN v_uid IS NULL THEN false ELSE EXISTS (
          SELECT 1 FROM public.comment_engagements x
          WHERE x.comment_id = c.id AND x.user_id = v_uid AND x.kind = 'bookmark'
        ) END
      ) AS row_json
    FROM public.comment_engagements ce
    JOIN public.profiles rep ON rep.id = ce.user_id
    JOIN public.post_comments c ON c.id = ce.comment_id
    JOIN public.profiles a ON a.id = c.author_id
    JOIN public.posts p ON p.id = c.post_id
    LEFT JOIN public.profiles pa ON pa.id = p.author_id
    WHERE ce.user_id = v_target_id
      AND ce.kind = 'repost'
      AND c.deleted_at IS NULL
      AND p.deleted_at IS NULL
      AND p.status = 'published'
      AND (p.scheduled_for IS NULL OR p.scheduled_for <= now())
      AND NOT coalesce(a.is_banned, false)
      AND coalesce(a.account_status, 'active') <> 'suspended'
      AND (
        v_uid IS NULL
        OR NOT EXISTS (
          SELECT 1 FROM public.user_blocks ub
           WHERE (ub.blocker_id = v_uid AND ub.blocked_id IN (a.id, p.author_id))
              OR (ub.blocked_id = v_uid AND ub.blocker_id IN (a.id, p.author_id))
        )
      )
    ORDER BY ce.created_at DESC
    LIMIT v_safe_limit
  ) sub;

  RETURN v_result;
END;
$function$;

CREATE OR REPLACE FUNCTION public.list_bookmarked_comments(p_limit integer DEFAULT 50)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_safe_limit int := GREATEST(1, LEAST(COALESCE(p_limit, 50), 200));
  v_result jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT COALESCE(jsonb_agg(row_json), '[]'::jsonb)
    INTO v_result
    FROM (
      SELECT jsonb_build_object(
        'id', c.id,
        'post_id', c.post_id,
        'parent_comment_id', c.parent_comment_id,
        'author_id', c.author_id,
        'body', c.body,
        'media_url', c.media_url,
        'anonymous_mask', c.anonymous_mask,
        'likes_count', c.likes_count,
        'reposts_count', c.reposts_count,
        'bookmarks_count', c.bookmarks_count,
        'quotes_count', c.quotes_count,
        'created_at', c.created_at,
        'saved_at', ce.created_at,
        'handle', a.handle,
        'display_name', a.display_name,
        'avatar_url', a.avatar_url,
        'avatar_shape', a.avatar_shape,
        'account_tier', a.account_tier,
        'affiliated_org', a.affiliated_org,
        'affiliated_org_avatar_url', a.affiliated_org_avatar_url,
        'post_kind', COALESCE(p.kind, 'pulse'),
        'post_body', LEFT(COALESCE(p.body, ''), 160),
        'post_author_handle', pa.handle,
        'viewer_liked', EXISTS (
          SELECT 1 FROM public.comment_engagements x
          WHERE x.comment_id = c.id AND x.user_id = v_uid AND x.kind = 'like'
        ),
        'viewer_reposted', EXISTS (
          SELECT 1 FROM public.comment_engagements x
          WHERE x.comment_id = c.id AND x.user_id = v_uid AND x.kind = 'repost'
        )
      ) AS row_json
      FROM public.comment_engagements ce
      JOIN public.post_comments c ON c.id = ce.comment_id
      JOIN public.profiles a ON a.id = c.author_id
      JOIN public.posts p ON p.id = c.post_id
      LEFT JOIN public.profiles pa ON pa.id = p.author_id
      WHERE ce.user_id = v_uid
        AND ce.kind = 'bookmark'
        AND c.deleted_at IS NULL
        AND (
          (p.deleted_at IS NULL AND p.status = 'published' AND (p.scheduled_for IS NULL OR p.scheduled_for <= now()))
          OR p.author_id = v_uid
        )
        AND NOT EXISTS (
          SELECT 1 FROM public.user_blocks ub
           WHERE (ub.blocker_id = v_uid AND ub.blocked_id IN (a.id, p.author_id))
              OR (ub.blocked_id = v_uid AND ub.blocker_id IN (a.id, p.author_id))
        )
      ORDER BY ce.created_at DESC
      LIMIT v_safe_limit
    ) sub;

  RETURN v_result;
END;
$function$;

CREATE OR REPLACE FUNCTION public.dispatch_suggested_post_notifications(p_post_id uuid DEFAULT NULL::uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_post public.posts%ROWTYPE;
  v_is_anon boolean;
  v_actor_id uuid;
  v_actor_name text;
  v_tab text;
  v_extra jsonb;
  v_rec record;
  v_sent int := 0;
BEGIN
  IF p_post_id IS NOT NULL THEN
    SELECT * INTO v_post
      FROM public.posts
     WHERE id = p_post_id
       AND deleted_at IS NULL
       AND status = 'published';
  ELSE
    SELECT p.* INTO v_post
      FROM public.posts p
     WHERE p.deleted_at IS NULL
       AND p.status = 'published'
       AND COALESCE(p.published_at, p.created_at) > now() - interval '48 hours'
       AND (p.scheduled_for IS NULL OR p.scheduled_for <= now())
       AND (coalesce(p.likes_count, 0) + coalesce(p.reposts_count, 0) + coalesce(p.upvotes_count, 0)) >= 3
       AND NOT EXISTS (
         SELECT 1 FROM public.communities c
          WHERE lower(c.slug) = lower(p.community_slug)
            AND coalesce(c.is_private, false) = true
       )
     ORDER BY (coalesce(p.likes_count, 0) + coalesce(p.reposts_count, 0) + coalesce(p.upvotes_count, 0)) DESC,
              COALESCE(p.published_at, p.created_at) DESC
     LIMIT 1;
  END IF;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', true, 'sent', 0, 'reason', 'no_eligible_post');
  END IF;

  IF v_post.deleted_at IS NOT NULL
     OR v_post.status <> 'published'
     OR COALESCE(v_post.published_at, v_post.created_at) <= now() - interval '48 hours'
     OR (v_post.scheduled_for IS NOT NULL AND v_post.scheduled_for > now())
     OR EXISTS (
       SELECT 1 FROM public.communities c
        WHERE lower(c.slug) = lower(v_post.community_slug)
          AND coalesce(c.is_private, false) = true
     ) THEN
    RETURN jsonb_build_object('ok', true, 'sent', 0, 'post_id', v_post.id, 'reason', 'post_not_eligible');
  END IF;

  v_is_anon := coalesce(v_post.anonymous_mask, false);
  IF v_is_anon THEN
    v_actor_id := NULL;
    v_actor_name := 'Anonymous';
  ELSE
    v_actor_id := v_post.author_id;
    SELECT coalesce(nullif(display_name, ''), handle, 'Someone')
      INTO v_actor_name
      FROM public.profiles
     WHERE id = v_post.author_id;
    v_actor_name := coalesce(v_actor_name, 'Someone');
  END IF;

  v_tab := CASE
    WHEN v_post.kind = 'squad' THEN 'squads'
    WHEN v_post.kind = 'reel' THEN 'reels'
    ELSE 'pulse'
  END;

  v_extra := jsonb_strip_nulls(jsonb_build_object(
    'post_kind', v_post.kind,
    'suggested', true,
    'actor_name', v_actor_name,
    'actor_is_square', CASE WHEN v_is_anon THEN false ELSE NULL END
  ));

  FOR v_rec IN
    SELECT pr.id AS uid
      FROM public.profiles pr
     WHERE pr.id <> v_post.author_id
       AND coalesce(pr.is_banned, false) = false
       AND NOT EXISTS (
         SELECT 1 FROM public.user_blocks ub
          WHERE (ub.blocker_id = v_post.author_id AND ub.blocked_id = pr.id)
             OR (ub.blocker_id = pr.id AND ub.blocked_id = v_post.author_id)
       )
       AND NOT EXISTS (
         SELECT 1 FROM public.notifications n
          WHERE n.user_id = pr.id
            AND n.kind = 'suggested_post'
            AND n.created_at > now() - interval '12 hours'
       )
       AND NOT EXISTS (
         SELECT 1 FROM public.notifications n
          WHERE n.user_id = pr.id
            AND n.target_post_id = v_post.id
       )
     ORDER BY (pr.campus = v_post.campus OR v_post.campus = 'ALL') DESC,
              pr.last_seen_at DESC
     LIMIT 50
  LOOP
    PERFORM private.enqueue_kruz_notification(
      v_rec.uid,
      v_actor_id,
      'suggested_post',
      'Suggested · ' || v_actor_name,
      left(coalesce(nullif(v_post.title, ''), nullif(v_post.body, ''), 'Trending on Kruz'), 110),
      v_tab,
      v_post.id,
      'kruz_social',
      v_extra
    );
    v_sent := v_sent + 1;
  END LOOP;

  RETURN jsonb_build_object('ok', true, 'post_id', v_post.id, 'sent', v_sent);
END;
$function$;

CREATE OR REPLACE FUNCTION private.trg_notify_suggested_post()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_old_score int := coalesce(OLD.likes_count, 0) + coalesce(OLD.reposts_count, 0) + coalesce(OLD.upvotes_count, 0);
  v_new_score int := coalesce(NEW.likes_count, 0) + coalesce(NEW.reposts_count, 0) + coalesce(NEW.upvotes_count, 0);
BEGIN
  IF NEW.deleted_at IS NULL
     AND NEW.status = 'published'
     AND (NEW.scheduled_for IS NULL OR NEW.scheduled_for <= now())
     AND v_old_score < 3
     AND v_new_score >= 3
     AND COALESCE(NEW.published_at, NEW.created_at) > now() - interval '48 hours' THEN
    PERFORM public.dispatch_suggested_post_notifications(NEW.id);
  END IF;
  RETURN NULL;
END;
$function$;

-- 3. BEFORE INSERT scheduled-post guard + split INSERT / UPDATE OF status / DELETE triggers on public.posts
CREATE OR REPLACE FUNCTION private.trg_posts_before_insert_status()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
BEGIN
  IF NEW.scheduled_for IS NOT NULL AND NEW.scheduled_for > now() AND COALESCE(NEW.status, 'published') <> 'draft' THEN
    NEW.status := 'scheduled';
    NEW.published_at := NULL;
  ELSIF COALESCE(NEW.status, 'published') = 'published' AND NEW.published_at IS NULL THEN
    NEW.published_at := now();
  ELSIF NEW.status IN ('draft', 'scheduled') THEN
    NEW.published_at := NULL;
  END IF;
  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_posts_before_insert_status ON public.posts;
CREATE TRIGGER trg_posts_before_insert_status
  BEFORE INSERT ON public.posts
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_posts_before_insert_status();

CREATE OR REPLACE FUNCTION private.trg_sync_quoted_counts()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_quoted_comment_id uuid := CASE WHEN TG_OP IN ('INSERT', 'UPDATE') THEN NEW.quoted_comment_id ELSE OLD.quoted_comment_id END;
  v_delta int := CASE WHEN TG_OP IN ('INSERT', 'UPDATE') THEN 1 ELSE -1 END;
  v_target_author uuid;
  v_actor_name text;
  v_snippet text;
BEGIN
  IF v_quoted_comment_id IS NOT NULL THEN
    UPDATE public.post_comments
       SET quotes_count = GREATEST(0, quotes_count + v_delta)
     WHERE id = v_quoted_comment_id;

    IF TG_OP IN ('INSERT', 'UPDATE') THEN
      SELECT c.author_id, LEFT(COALESCE(NEW.body, ''), 120)
        INTO v_target_author, v_snippet
        FROM public.post_comments c
       WHERE c.id = v_quoted_comment_id;

      IF v_target_author IS NOT NULL AND v_target_author <> NEW.author_id THEN
        SELECT COALESCE(NULLIF(display_name, ''), '@' || handle, 'Someone')
          INTO v_actor_name
          FROM public.profiles
         WHERE id = NEW.author_id;

        PERFORM private.enqueue_kruz_notification(
          v_target_author,
          NEW.author_id,
          'quote',
          v_actor_name || ' quoted your comment',
          v_snippet,
          COALESCE(NEW.kind, 'pulse'),
          NEW.id,
          'kruz_social'
        );
      END IF;
    END IF;
  END IF;

  RETURN COALESCE(NEW, OLD);
END;
$function$;

DROP TRIGGER IF EXISTS trg_ach_posts ON public.posts;
DROP TRIGGER IF EXISTS trg_ach_posts_insert ON public.posts;
DROP TRIGGER IF EXISTS trg_ach_posts_publish ON public.posts;

CREATE TRIGGER trg_ach_posts_insert
  AFTER INSERT ON public.posts
  FOR EACH ROW
  WHEN (NEW.status = 'published' AND NEW.deleted_at IS NULL)
  EXECUTE FUNCTION private.trg_eval_achievements_safe();

CREATE TRIGGER trg_ach_posts_publish
  AFTER UPDATE OF status ON public.posts
  FOR EACH ROW
  WHEN (OLD.status IS DISTINCT FROM 'published' AND NEW.status = 'published' AND NEW.deleted_at IS NULL)
  EXECUTE FUNCTION private.trg_eval_achievements_safe();

DROP TRIGGER IF EXISTS trg_posts_notify ON public.posts;
DROP TRIGGER IF EXISTS trg_posts_notify_insert ON public.posts;
DROP TRIGGER IF EXISTS trg_posts_notify_publish ON public.posts;

CREATE TRIGGER trg_posts_notify_insert
  AFTER INSERT ON public.posts
  FOR EACH ROW
  WHEN (NEW.status = 'published' AND NEW.deleted_at IS NULL)
  EXECUTE FUNCTION private.trg_notify_new_post();

CREATE TRIGGER trg_posts_notify_publish
  AFTER UPDATE OF status ON public.posts
  FOR EACH ROW
  WHEN (OLD.status IS DISTINCT FROM 'published' AND NEW.status = 'published' AND NEW.deleted_at IS NULL)
  EXECUTE FUNCTION private.trg_notify_new_post();

DROP TRIGGER IF EXISTS trg_sync_quoted_counts ON public.posts;
DROP TRIGGER IF EXISTS trg_sync_quoted_counts_insert ON public.posts;
DROP TRIGGER IF EXISTS trg_sync_quoted_counts_publish ON public.posts;
DROP TRIGGER IF EXISTS trg_sync_quoted_counts_delete ON public.posts;

CREATE TRIGGER trg_sync_quoted_counts_insert
  AFTER INSERT ON public.posts
  FOR EACH ROW
  WHEN (NEW.status = 'published' AND NEW.deleted_at IS NULL)
  EXECUTE FUNCTION private.trg_sync_quoted_counts();

CREATE TRIGGER trg_sync_quoted_counts_publish
  AFTER UPDATE OF status ON public.posts
  FOR EACH ROW
  WHEN (OLD.status IS DISTINCT FROM 'published' AND NEW.status = 'published' AND NEW.deleted_at IS NULL)
  EXECUTE FUNCTION private.trg_sync_quoted_counts();

CREATE TRIGGER trg_sync_quoted_counts_delete
  AFTER DELETE ON public.posts
  FOR EACH ROW
  WHEN (OLD.status = 'published')
  EXECUTE FUNCTION private.trg_sync_quoted_counts();

-- 4. public.post_drafts table, indexes, RLS, and scheduled publishing RPCs
CREATE TABLE IF NOT EXISTS public.post_drafts (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  kind text NOT NULL DEFAULT 'pulse' CHECK (kind IN ('pulse', 'squad', 'reel')),
  thread_items_json jsonb NOT NULL DEFAULT '[]'::jsonb,
  title text NULL,
  community_slug text NULL,
  flair text NULL,
  anonymous_mask boolean NOT NULL DEFAULT false,
  poll_json jsonb NULL,
  reply_policy text NOT NULL DEFAULT 'everyone' CHECK (reply_policy IN ('everyone', 'following', 'verified', 'mentions')),
  location_tag text NULL,
  quoted_post_id uuid NULL REFERENCES public.posts(id) ON DELETE SET NULL,
  quoted_comment_id uuid NULL REFERENCES public.post_comments(id) ON DELETE SET NULL,
  subscriber_only boolean NOT NULL DEFAULT false,
  sound_title text NULL,
  duration_sec integer NOT NULL DEFAULT 0 CHECK (duration_sec >= 0),
  is_live_pk boolean NOT NULL DEFAULT false,
  media_json jsonb NOT NULL DEFAULT '[]'::jsonb,
  scheduled_for timestamptz NULL,
  reminder_at timestamptz NULL,
  last_reminded_at timestamptz NULL,
  reminder_count integer NOT NULL DEFAULT 0 CHECK (reminder_count >= 0),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_post_drafts_user_updated
  ON public.post_drafts (user_id, updated_at DESC);

CREATE INDEX IF NOT EXISTS idx_post_drafts_due_reminders
  ON public.post_drafts (reminder_at, updated_at)
  WHERE last_reminded_at IS NULL OR reminder_count < 3;

ALTER TABLE public.post_drafts ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS post_drafts_owner ON public.post_drafts;
CREATE POLICY post_drafts_owner
  ON public.post_drafts
  FOR ALL
  TO authenticated
  USING (user_id = (SELECT auth.uid()))
  WITH CHECK (user_id = (SELECT auth.uid()));

REVOKE ALL ON public.post_drafts FROM anon;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.post_drafts TO authenticated;

CREATE OR REPLACE FUNCTION public.publish_due_scheduled_posts(p_limit integer DEFAULT 50)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_limit integer := LEAST(GREATEST(COALESCE(p_limit, 50), 1), 200);
  v_rec record;
  v_ids uuid[] := '{}'::uuid[];
  v_count integer := 0;
  v_now timestamptz := now();
  v_tab text;
BEGIN
  IF NOT private.is_service_role() THEN
    RAISE EXCEPTION 'service_role required';
  END IF;

  FOR v_rec IN
    SELECT id, author_id, kind, title, body
      FROM public.posts
     WHERE status = 'scheduled'
       AND deleted_at IS NULL
       AND thread_root_id IS NULL
       AND scheduled_for IS NOT NULL
       AND scheduled_for <= v_now
     ORDER BY scheduled_for ASC
     LIMIT v_limit
     FOR UPDATE SKIP LOCKED
  LOOP
    UPDATE public.posts
       SET status = 'published',
           published_at = v_now,
           created_at = GREATEST(created_at, v_now)
     WHERE (id = v_rec.id OR thread_root_id = v_rec.id)
       AND status = 'scheduled'
       AND deleted_at IS NULL;

    v_ids := array_append(v_ids, v_rec.id);
    v_count := v_count + 1;

    v_tab := CASE v_rec.kind
      WHEN 'squad' THEN 'squads'
      WHEN 'reel' THEN 'reels'
      ELSE 'pulse'
    END;

    PERFORM private.enqueue_kruz_notification(
      v_rec.author_id,
      NULL,
      'scheduled_published',
      'Scheduled post is now live',
      left(coalesce(nullif(btrim(v_rec.title), ''), nullif(btrim(v_rec.body), ''), 'Your scheduled post was published on Kruz.'), 90),
      v_tab,
      v_rec.id,
      'kruz_social_v2',
      jsonb_strip_nulls(jsonb_build_object(
        'post_kind', v_rec.kind,
        'target_post_id', v_rec.id
      ))
    );
  END LOOP;

  -- Publish any orphaned due thread children whose root was already published
  UPDATE public.posts c
     SET status = 'published',
         published_at = v_now,
         created_at = GREATEST(c.created_at, v_now)
    FROM public.posts r
   WHERE c.thread_root_id = r.id
     AND c.status = 'scheduled'
     AND c.deleted_at IS NULL
     AND c.scheduled_for IS NOT NULL
     AND c.scheduled_for <= v_now
     AND r.status = 'published';

  RETURN jsonb_build_object(
    'ok', true,
    'published_count', v_count,
    'published_ids', to_jsonb(v_ids)
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.publish_due_scheduled_posts(integer) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.publish_due_scheduled_posts(integer) TO service_role;

CREATE OR REPLACE FUNCTION public.publish_scheduled_post_now(p_post_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_post public.posts%ROWTYPE;
  v_root_id uuid;
  v_now timestamptz := now();
  v_updated integer := 0;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_post
    FROM public.posts
   WHERE id = p_post_id;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Post not found';
  END IF;
  IF v_post.deleted_at IS NOT NULL THEN
    RAISE EXCEPTION 'Post was deleted';
  END IF;
  IF v_post.author_id <> v_uid THEN
    RAISE EXCEPTION 'You can only publish your own scheduled posts';
  END IF;
  IF v_post.status <> 'scheduled' THEN
    RAISE EXCEPTION 'Post is not scheduled';
  END IF;

  v_root_id := coalesce(v_post.thread_root_id, v_post.id);

  UPDATE public.posts
     SET status = 'published',
         published_at = v_now,
         scheduled_for = NULL,
         created_at = v_now
   WHERE (id = v_root_id OR thread_root_id = v_root_id)
     AND author_id = v_uid
     AND status = 'scheduled'
     AND deleted_at IS NULL;

  GET DIAGNOSTICS v_updated = ROW_COUNT;

  RETURN jsonb_build_object(
    'ok', true,
    'id', v_root_id,
    'published_count', v_updated,
    'published_at', v_now
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.publish_scheduled_post_now(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.publish_scheduled_post_now(uuid) TO authenticated;

-- 5. Notification preferences (16 keys: adding draft_reminders & decoupled contact_joined) + reminder dispatcher
ALTER TABLE public.notification_preferences
  ADD COLUMN IF NOT EXISTS draft_reminders boolean NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS contact_joined boolean NOT NULL DEFAULT true;

ALTER TABLE public.profiles
  ALTER COLUMN notification_preferences SET DEFAULT jsonb_build_object(
    'push_enabled', true,
    'posts', true,
    'suggested_posts', true,
    'community_posts', true,
    'profile_visits', true,
    'mentions_replies', true,
    'likes_reposts', true,
    'new_followers', true,
    'contact_joined', true,
    'direct_messages', true,
    'vibe_calls', true,
    'live_spaces', true,
    'campus_highlights', true,
    'wallet_monetization', true,
    'account_alerts', true,
    'draft_reminders', true
  );

UPDATE public.profiles
   SET notification_preferences = coalesce(notification_preferences, '{}'::jsonb)
     || CASE WHEN NOT (coalesce(notification_preferences, '{}'::jsonb) ? 'contact_joined') THEN jsonb_build_object('contact_joined', true) ELSE '{}'::jsonb END
     || CASE WHEN NOT (coalesce(notification_preferences, '{}'::jsonb) ? 'draft_reminders') THEN jsonb_build_object('draft_reminders', true) ELSE '{}'::jsonb END
 WHERE notification_preferences IS NULL
    OR NOT (notification_preferences ? 'contact_joined')
    OR NOT (notification_preferences ? 'draft_reminders');

CREATE OR REPLACE FUNCTION private.trg_sync_notification_preferences()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_merged jsonb;
BEGIN
  IF pg_trigger_depth() > 1 THEN
    RETURN NEW;
  END IF;

  v_merged := jsonb_build_object(
    'push_enabled', true,
    'posts', true,
    'suggested_posts', true,
    'community_posts', true,
    'profile_visits', true,
    'mentions_replies', true,
    'likes_reposts', true,
    'new_followers', true,
    'contact_joined', true,
    'direct_messages', true,
    'vibe_calls', true,
    'live_spaces', true,
    'campus_highlights', true,
    'wallet_monetization', true,
    'account_alerts', true,
    'draft_reminders', true
  ) || coalesce(NEW.notification_preferences, '{}'::jsonb);

  INSERT INTO public.notification_preferences (
    user_id,
    push_enabled,
    posts,
    suggested_posts,
    suggested,
    community_posts,
    profile_visits,
    mentions_replies,
    replies,
    comments,
    likes_reposts,
    likes,
    reposts,
    quotes,
    new_followers,
    contact_joined,
    direct_messages,
    messages,
    vibe_calls,
    calls,
    live_spaces,
    live,
    campus_highlights,
    wallet_monetization,
    account_alerts,
    verification,
    affiliate,
    draft_reminders,
    updated_at
  )
  VALUES (
    NEW.id,
    coalesce((v_merged ->> 'push_enabled')::boolean, true),
    coalesce((v_merged ->> 'posts')::boolean, true),
    coalesce((v_merged ->> 'suggested_posts')::boolean, true),
    coalesce((v_merged ->> 'suggested_posts')::boolean, true),
    coalesce((v_merged ->> 'community_posts')::boolean, true),
    coalesce((v_merged ->> 'profile_visits')::boolean, true),
    coalesce((v_merged ->> 'mentions_replies')::boolean, true),
    coalesce((v_merged ->> 'mentions_replies')::boolean, true),
    coalesce((v_merged ->> 'mentions_replies')::boolean, true),
    coalesce((v_merged ->> 'likes_reposts')::boolean, true),
    coalesce((v_merged ->> 'likes_reposts')::boolean, true),
    coalesce((v_merged ->> 'likes_reposts')::boolean, true),
    coalesce((v_merged ->> 'likes_reposts')::boolean, true),
    coalesce((v_merged ->> 'new_followers')::boolean, true),
    coalesce((v_merged ->> 'contact_joined')::boolean, true),
    coalesce((v_merged ->> 'direct_messages')::boolean, true),
    coalesce((v_merged ->> 'direct_messages')::boolean, true),
    coalesce((v_merged ->> 'vibe_calls')::boolean, true),
    coalesce((v_merged ->> 'vibe_calls')::boolean, true),
    coalesce((v_merged ->> 'live_spaces')::boolean, true),
    coalesce((v_merged ->> 'live_spaces')::boolean, true),
    coalesce((v_merged ->> 'campus_highlights')::boolean, true),
    coalesce((v_merged ->> 'wallet_monetization')::boolean, true),
    coalesce((v_merged ->> 'account_alerts')::boolean, true),
    coalesce((v_merged ->> 'account_alerts')::boolean, true),
    coalesce((v_merged ->> 'account_alerts')::boolean, true),
    coalesce((v_merged ->> 'draft_reminders')::boolean, true),
    now()
  )
  ON CONFLICT (user_id) DO UPDATE SET
    push_enabled = EXCLUDED.push_enabled,
    posts = EXCLUDED.posts,
    suggested_posts = EXCLUDED.suggested_posts,
    suggested = EXCLUDED.suggested,
    community_posts = EXCLUDED.community_posts,
    profile_visits = EXCLUDED.profile_visits,
    mentions_replies = EXCLUDED.mentions_replies,
    replies = EXCLUDED.replies,
    comments = EXCLUDED.comments,
    likes_reposts = EXCLUDED.likes_reposts,
    likes = EXCLUDED.likes,
    reposts = EXCLUDED.reposts,
    quotes = EXCLUDED.quotes,
    new_followers = EXCLUDED.new_followers,
    contact_joined = EXCLUDED.contact_joined,
    direct_messages = EXCLUDED.direct_messages,
    messages = EXCLUDED.messages,
    vibe_calls = EXCLUDED.vibe_calls,
    calls = EXCLUDED.calls,
    live_spaces = EXCLUDED.live_spaces,
    live = EXCLUDED.live,
    campus_highlights = EXCLUDED.campus_highlights,
    wallet_monetization = EXCLUDED.wallet_monetization,
    account_alerts = EXCLUDED.account_alerts,
    verification = EXCLUDED.verification,
    affiliate = EXCLUDED.affiliate,
    draft_reminders = EXCLUDED.draft_reminders,
    updated_at = now();

  RETURN NEW;
END;
$function$;

CREATE OR REPLACE FUNCTION public.update_notification_preferences(p_prefs jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_cur jsonb;
  v_in jsonb := coalesce(p_prefs, '{}'::jsonb);
  v_merged jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT coalesce(notification_preferences, '{}'::jsonb)
    INTO v_cur
    FROM public.profiles
   WHERE id = v_uid;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Profile not found';
  END IF;

  v_merged := jsonb_build_object(
    'push_enabled', true,
    'posts', true,
    'suggested_posts', true,
    'community_posts', true,
    'profile_visits', true,
    'mentions_replies', true,
    'likes_reposts', true,
    'new_followers', true,
    'contact_joined', true,
    'direct_messages', true,
    'vibe_calls', true,
    'live_spaces', true,
    'campus_highlights', true,
    'wallet_monetization', true,
    'account_alerts', true,
    'draft_reminders', true
  ) || coalesce(v_cur, '{}'::jsonb);

  v_merged := jsonb_build_object(
    'push_enabled', CASE WHEN jsonb_typeof(v_in -> 'push_enabled') = 'boolean' THEN (v_in ->> 'push_enabled')::boolean ELSE coalesce((v_merged ->> 'push_enabled')::boolean, true) END,
    'posts', CASE WHEN jsonb_typeof(v_in -> 'posts') = 'boolean' THEN (v_in ->> 'posts')::boolean ELSE coalesce((v_merged ->> 'posts')::boolean, true) END,
    'suggested_posts', CASE
      WHEN jsonb_typeof(v_in -> 'suggested_posts') = 'boolean' THEN (v_in ->> 'suggested_posts')::boolean
      WHEN jsonb_typeof(v_in -> 'suggested') = 'boolean' THEN (v_in ->> 'suggested')::boolean
      ELSE coalesce((v_merged ->> 'suggested_posts')::boolean, true)
    END,
    'community_posts', CASE WHEN jsonb_typeof(v_in -> 'community_posts') = 'boolean' THEN (v_in ->> 'community_posts')::boolean ELSE coalesce((v_merged ->> 'community_posts')::boolean, true) END,
    'profile_visits', CASE WHEN jsonb_typeof(v_in -> 'profile_visits') = 'boolean' THEN (v_in ->> 'profile_visits')::boolean ELSE coalesce((v_merged ->> 'profile_visits')::boolean, true) END,
    'mentions_replies', CASE
      WHEN jsonb_typeof(v_in -> 'mentions_replies') = 'boolean' THEN (v_in ->> 'mentions_replies')::boolean
      WHEN jsonb_typeof(v_in -> 'replies') = 'boolean' THEN (v_in ->> 'replies')::boolean
      WHEN jsonb_typeof(v_in -> 'comments') = 'boolean' THEN (v_in ->> 'comments')::boolean
      ELSE coalesce((v_merged ->> 'mentions_replies')::boolean, true)
    END,
    'likes_reposts', CASE
      WHEN jsonb_typeof(v_in -> 'likes_reposts') = 'boolean' THEN (v_in ->> 'likes_reposts')::boolean
      WHEN jsonb_typeof(v_in -> 'likes') = 'boolean' THEN (v_in ->> 'likes')::boolean
      WHEN jsonb_typeof(v_in -> 'reposts') = 'boolean' THEN (v_in ->> 'reposts')::boolean
      WHEN jsonb_typeof(v_in -> 'quotes') = 'boolean' THEN (v_in ->> 'quotes')::boolean
      ELSE coalesce((v_merged ->> 'likes_reposts')::boolean, true)
    END,
    'new_followers', CASE WHEN jsonb_typeof(v_in -> 'new_followers') = 'boolean' THEN (v_in ->> 'new_followers')::boolean ELSE coalesce((v_merged ->> 'new_followers')::boolean, true) END,
    'contact_joined', CASE WHEN jsonb_typeof(v_in -> 'contact_joined') = 'boolean' THEN (v_in ->> 'contact_joined')::boolean ELSE coalesce((v_merged ->> 'contact_joined')::boolean, true) END,
    'direct_messages', CASE
      WHEN jsonb_typeof(v_in -> 'direct_messages') = 'boolean' THEN (v_in ->> 'direct_messages')::boolean
      WHEN jsonb_typeof(v_in -> 'messages') = 'boolean' THEN (v_in ->> 'messages')::boolean
      ELSE coalesce((v_merged ->> 'direct_messages')::boolean, true)
    END,
    'vibe_calls', CASE
      WHEN jsonb_typeof(v_in -> 'vibe_calls') = 'boolean' THEN (v_in ->> 'vibe_calls')::boolean
      WHEN jsonb_typeof(v_in -> 'calls') = 'boolean' THEN (v_in ->> 'calls')::boolean
      ELSE coalesce((v_merged ->> 'vibe_calls')::boolean, true)
    END,
    'live_spaces', CASE
      WHEN jsonb_typeof(v_in -> 'live_spaces') = 'boolean' THEN (v_in ->> 'live_spaces')::boolean
      WHEN jsonb_typeof(v_in -> 'live') = 'boolean' THEN (v_in ->> 'live')::boolean
      ELSE coalesce((v_merged ->> 'live_spaces')::boolean, true)
    END,
    'campus_highlights', CASE WHEN jsonb_typeof(v_in -> 'campus_highlights') = 'boolean' THEN (v_in ->> 'campus_highlights')::boolean ELSE coalesce((v_merged ->> 'campus_highlights')::boolean, true) END,
    'wallet_monetization', CASE WHEN jsonb_typeof(v_in -> 'wallet_monetization') = 'boolean' THEN (v_in ->> 'wallet_monetization')::boolean ELSE coalesce((v_merged ->> 'wallet_monetization')::boolean, true) END,
    'account_alerts', CASE
      WHEN jsonb_typeof(v_in -> 'account_alerts') = 'boolean' THEN (v_in ->> 'account_alerts')::boolean
      WHEN jsonb_typeof(v_in -> 'verification') = 'boolean' THEN (v_in ->> 'verification')::boolean
      WHEN jsonb_typeof(v_in -> 'affiliate') = 'boolean' THEN (v_in ->> 'affiliate')::boolean
      ELSE coalesce((v_merged ->> 'account_alerts')::boolean, true)
    END,
    'draft_reminders', CASE WHEN jsonb_typeof(v_in -> 'draft_reminders') = 'boolean' THEN (v_in ->> 'draft_reminders')::boolean ELSE coalesce((v_merged ->> 'draft_reminders')::boolean, true) END
  );

  UPDATE public.profiles
     SET notification_preferences = v_merged
   WHERE id = v_uid;

  INSERT INTO public.notification_preferences (
    user_id,
    push_enabled,
    posts,
    suggested_posts,
    suggested,
    community_posts,
    profile_visits,
    mentions_replies,
    replies,
    comments,
    likes_reposts,
    likes,
    reposts,
    quotes,
    new_followers,
    contact_joined,
    direct_messages,
    messages,
    vibe_calls,
    calls,
    live_spaces,
    live,
    campus_highlights,
    wallet_monetization,
    account_alerts,
    verification,
    affiliate,
    draft_reminders,
    updated_at
  )
  VALUES (
    v_uid,
    (v_merged ->> 'push_enabled')::boolean,
    (v_merged ->> 'posts')::boolean,
    (v_merged ->> 'suggested_posts')::boolean,
    CASE WHEN jsonb_typeof(v_in -> 'suggested') = 'boolean' THEN (v_in ->> 'suggested')::boolean ELSE (v_merged ->> 'suggested_posts')::boolean END,
    (v_merged ->> 'community_posts')::boolean,
    (v_merged ->> 'profile_visits')::boolean,
    (v_merged ->> 'mentions_replies')::boolean,
    CASE WHEN jsonb_typeof(v_in -> 'replies') = 'boolean' THEN (v_in ->> 'replies')::boolean ELSE (v_merged ->> 'mentions_replies')::boolean END,
    CASE WHEN jsonb_typeof(v_in -> 'comments') = 'boolean' THEN (v_in ->> 'comments')::boolean ELSE (v_merged ->> 'mentions_replies')::boolean END,
    (v_merged ->> 'likes_reposts')::boolean,
    CASE WHEN jsonb_typeof(v_in -> 'likes') = 'boolean' THEN (v_in ->> 'likes')::boolean ELSE (v_merged ->> 'likes_reposts')::boolean END,
    CASE WHEN jsonb_typeof(v_in -> 'reposts') = 'boolean' THEN (v_in ->> 'reposts')::boolean ELSE (v_merged ->> 'likes_reposts')::boolean END,
    CASE WHEN jsonb_typeof(v_in -> 'quotes') = 'boolean' THEN (v_in ->> 'quotes')::boolean ELSE (v_merged ->> 'likes_reposts')::boolean END,
    (v_merged ->> 'new_followers')::boolean,
    (v_merged ->> 'contact_joined')::boolean,
    (v_merged ->> 'direct_messages')::boolean,
    CASE WHEN jsonb_typeof(v_in -> 'messages') = 'boolean' THEN (v_in ->> 'messages')::boolean ELSE (v_merged ->> 'direct_messages')::boolean END,
    (v_merged ->> 'vibe_calls')::boolean,
    CASE WHEN jsonb_typeof(v_in -> 'calls') = 'boolean' THEN (v_in ->> 'calls')::boolean ELSE (v_merged ->> 'vibe_calls')::boolean END,
    (v_merged ->> 'live_spaces')::boolean,
    CASE WHEN jsonb_typeof(v_in -> 'live') = 'boolean' THEN (v_in ->> 'live')::boolean ELSE (v_merged ->> 'live_spaces')::boolean END,
    (v_merged ->> 'campus_highlights')::boolean,
    (v_merged ->> 'wallet_monetization')::boolean,
    (v_merged ->> 'account_alerts')::boolean,
    CASE WHEN jsonb_typeof(v_in -> 'verification') = 'boolean' THEN (v_in ->> 'verification')::boolean ELSE (v_merged ->> 'account_alerts')::boolean END,
    CASE WHEN jsonb_typeof(v_in -> 'affiliate') = 'boolean' THEN (v_in ->> 'affiliate')::boolean ELSE (v_merged ->> 'account_alerts')::boolean END,
    (v_merged ->> 'draft_reminders')::boolean,
    now()
  )
  ON CONFLICT (user_id) DO UPDATE SET
    push_enabled = EXCLUDED.push_enabled,
    posts = EXCLUDED.posts,
    suggested_posts = EXCLUDED.suggested_posts,
    suggested = EXCLUDED.suggested,
    community_posts = EXCLUDED.community_posts,
    profile_visits = EXCLUDED.profile_visits,
    mentions_replies = EXCLUDED.mentions_replies,
    replies = EXCLUDED.replies,
    comments = EXCLUDED.comments,
    likes_reposts = EXCLUDED.likes_reposts,
    likes = EXCLUDED.likes,
    reposts = EXCLUDED.reposts,
    quotes = EXCLUDED.quotes,
    new_followers = EXCLUDED.new_followers,
    contact_joined = EXCLUDED.contact_joined,
    direct_messages = EXCLUDED.direct_messages,
    messages = EXCLUDED.messages,
    vibe_calls = EXCLUDED.vibe_calls,
    calls = EXCLUDED.calls,
    live_spaces = EXCLUDED.live_spaces,
    live = EXCLUDED.live,
    campus_highlights = EXCLUDED.campus_highlights,
    wallet_monetization = EXCLUDED.wallet_monetization,
    account_alerts = EXCLUDED.account_alerts,
    verification = EXCLUDED.verification,
    affiliate = EXCLUDED.affiliate,
    draft_reminders = EXCLUDED.draft_reminders,
    updated_at = now();

  RETURN v_merged;
END;
$function$;

CREATE OR REPLACE FUNCTION private.enqueue_kruz_notification(
  p_user_id uuid,
  p_actor_id uuid,
  p_kind text,
  p_title text,
  p_body text,
  p_target_tab text DEFAULT 'pulse'::text,
  p_target_post_id uuid DEFAULT NULL::uuid,
  p_channel text DEFAULT 'kruz_social'::text,
  p_extra jsonb DEFAULT '{}'::jsonb
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_prefs jsonb;
  v_np public.notification_preferences%ROWTYPE;
  v_has_np boolean := false;
  v_kind text := lower(coalesce(p_kind, ''));
  v_pref_key text;
  v_pref_allowed boolean := true;
  v_push_enabled boolean := true;
  v_conv_id uuid;
  v_comm_slug text;
  v_comm_name text;
  v_comm_icon_url text;
  v_post_kind text;
  v_recipient_handle text;
  v_actor_name text;
  v_actor_handle text;
  v_actor_avatar_url text;
  v_actor_is_square boolean := false;
  v_comment_id uuid;
  v_notif_id uuid;
  v_extra jsonb := coalesce(p_extra, '{}'::jsonb);
  v_base jsonb;
  v_out_channel text;
BEGIN
  IF p_user_id IS NULL THEN RETURN; END IF;
  IF p_actor_id IS NOT NULL AND p_actor_id = p_user_id THEN RETURN; END IF;

  SELECT coalesce(notification_preferences, '{}'::jsonb), nullif(handle, '')
    INTO v_prefs, v_recipient_handle
    FROM public.profiles
   WHERE id = p_user_id;

  v_prefs := coalesce(v_prefs, '{}'::jsonb);

  SELECT *
    INTO v_np
    FROM public.notification_preferences
   WHERE user_id = p_user_id;
  v_has_np := FOUND;

  v_pref_key := CASE v_kind
    WHEN 'post' THEN 'posts'
    WHEN 'scheduled_published' THEN 'posts'
    WHEN 'suggested_post' THEN 'suggested_posts'
    WHEN 'suggested' THEN 'suggested_posts'
    WHEN 'community_post' THEN 'community_posts'
    WHEN 'profile_visit' THEN 'profile_visits'
    WHEN 'mention' THEN 'mentions_replies'
    WHEN 'reply' THEN 'mentions_replies'
    WHEN 'comment' THEN 'mentions_replies'
    WHEN 'comment_reply' THEN 'mentions_replies'
    WHEN 'like' THEN 'likes_reposts'
    WHEN 'repost' THEN 'likes_reposts'
    WHEN 'quote' THEN 'likes_reposts'
    WHEN 'story_like' THEN 'likes_reposts'
    WHEN 'comment_like' THEN 'likes_reposts'
    WHEN 'follow' THEN 'new_followers'
    WHEN 'contact_joined' THEN 'contact_joined'
    WHEN 'message' THEN 'direct_messages'
    WHEN 'message_reaction' THEN 'direct_messages'
    WHEN 'pinned_message' THEN 'direct_messages'
    WHEN 'group_join' THEN 'direct_messages'
    WHEN 'vibe' THEN 'vibe_calls'
    WHEN 'call' THEN 'vibe_calls'
    WHEN 'live' THEN 'live_spaces'
    WHEN 'space' THEN 'live_spaces'
    WHEN 'campus' THEN 'campus_highlights'
    WHEN 'community_join' THEN 'campus_highlights'
    WHEN 'tip' THEN 'wallet_monetization'
    WHEN 'transfer' THEN 'wallet_monetization'
    WHEN 'subscribe' THEN 'wallet_monetization'
    WHEN 'withdrawal' THEN 'wallet_monetization'
    WHEN 'market_trade' THEN 'wallet_monetization'
    WHEN 'kz_reward' THEN 'wallet_monetization'
    WHEN 'verification' THEN 'account_alerts'
    WHEN 'affiliate' THEN 'account_alerts'
    WHEN 'account' THEN 'account_alerts'
    WHEN 'achievement' THEN 'account_alerts'
    WHEN 'draft_reminder' THEN 'draft_reminders'
    ELSE NULL
  END;

  IF v_pref_key IS NOT NULL THEN
    IF v_pref_key = 'posts' THEN
      IF v_prefs ? 'posts' THEN
        v_pref_allowed := coalesce((v_prefs ->> 'posts')::boolean, true);
      ELSE
        v_pref_allowed := coalesce((v_prefs ->> 'campus_highlights')::boolean, true);
      END IF;
    ELSIF v_pref_key = 'community_posts' THEN
      IF v_prefs ? 'community_posts' THEN
        v_pref_allowed := coalesce((v_prefs ->> 'community_posts')::boolean, true);
      ELSE
        v_pref_allowed := coalesce((v_prefs ->> 'campus_highlights')::boolean, true);
      END IF;
    ELSIF v_pref_key = 'contact_joined' THEN
      v_pref_allowed := coalesce((v_prefs ->> 'contact_joined')::boolean, true);
    ELSIF v_pref_key = 'draft_reminders' THEN
      v_pref_allowed := coalesce((v_prefs ->> 'draft_reminders')::boolean, true);
    ELSE
      v_pref_allowed := coalesce((v_prefs ->> v_pref_key)::boolean, true);
    END IF;

    IF NOT v_pref_allowed THEN
      RETURN;
    END IF;
  END IF;

  IF v_has_np THEN
    IF v_kind IN ('post', 'scheduled_published') AND coalesce(v_np.posts, true) = false THEN RETURN;
    ELSIF v_kind IN ('suggested_post', 'suggested') AND (coalesce(v_np.suggested_posts, true) = false OR coalesce(v_np.suggested, true) = false) THEN RETURN;
    ELSIF v_kind = 'community_post' AND coalesce(v_np.community_posts, true) = false THEN RETURN;
    ELSIF v_kind = 'profile_visit' AND coalesce(v_np.profile_visits, true) = false THEN RETURN;
    ELSIF v_kind IN ('mention', 'reply', 'comment', 'comment_reply') AND (
      coalesce(v_np.mentions_replies, true) = false
      OR (v_kind IN ('reply', 'comment_reply') AND coalesce(v_np.replies, true) = false)
      OR (v_kind = 'comment' AND coalesce(v_np.comments, true) = false)
    ) THEN RETURN;
    ELSIF v_kind IN ('like', 'repost', 'quote', 'story_like', 'comment_like') AND (
      coalesce(v_np.likes_reposts, true) = false
      OR (v_kind IN ('like', 'story_like', 'comment_like') AND coalesce(v_np.likes, true) = false)
      OR (v_kind = 'repost' AND coalesce(v_np.reposts, true) = false)
      OR (v_kind = 'quote' AND coalesce(v_np.quotes, true) = false)
    ) THEN RETURN;
    ELSIF v_kind = 'follow' AND coalesce(v_np.new_followers, true) = false THEN RETURN;
    ELSIF v_kind = 'contact_joined' AND coalesce(v_np.contact_joined, true) = false THEN RETURN;
    ELSIF v_kind IN ('message', 'message_reaction', 'pinned_message', 'group_join') AND (
      coalesce(v_np.direct_messages, true) = false OR coalesce(v_np.messages, true) = false
    ) THEN RETURN;
    ELSIF v_kind IN ('vibe', 'call') AND (
      coalesce(v_np.vibe_calls, true) = false OR coalesce(v_np.calls, true) = false
    ) THEN RETURN;
    ELSIF v_kind IN ('live', 'space') AND (
      coalesce(v_np.live_spaces, true) = false OR coalesce(v_np.live, true) = false
    ) THEN RETURN;
    ELSIF v_kind IN ('campus', 'community_join') AND coalesce(v_np.campus_highlights, true) = false THEN RETURN;
    ELSIF v_kind IN ('tip', 'transfer', 'subscribe', 'withdrawal', 'market_trade', 'kz_reward') AND coalesce(v_np.wallet_monetization, true) = false THEN RETURN;
    ELSIF v_kind IN ('verification', 'affiliate', 'account') AND (
      coalesce(v_np.account_alerts, true) = false
      OR (v_kind = 'verification' AND coalesce(v_np.verification, true) = false)
      OR (v_kind = 'affiliate' AND coalesce(v_np.affiliate, true) = false)
    ) THEN RETURN;
    ELSIF v_kind = 'draft_reminder' AND coalesce(v_np.draft_reminders, true) = false THEN RETURN;
    END IF;
  END IF;

  v_conv_id := CASE
    WHEN (v_extra ->> 'conversation_id') ~ '^[0-9a-fA-F-]{36}$' THEN (v_extra ->> 'conversation_id')::uuid
    WHEN (v_extra ->> 'target_conversation_id') ~ '^[0-9a-fA-F-]{36}$' THEN (v_extra ->> 'target_conversation_id')::uuid
    ELSE NULL
  END;
  v_comm_slug := coalesce(NULLIF(v_extra ->> 'community_slug', ''), NULLIF(v_extra ->> 'target_community_slug', ''));
  v_comment_id := CASE
    WHEN (v_extra ->> 'comment_id') ~ '^[0-9a-fA-F-]{36}$' THEN (v_extra ->> 'comment_id')::uuid
    ELSE NULL
  END;

  IF p_actor_id IS NOT NULL THEN
    SELECT
      coalesce(nullif(display_name, ''), handle, 'Someone'),
      nullif(handle, ''),
      nullif(avatar_url, ''),
      (coalesce(account_tier, '') LIKE 'org_%' AND coalesce(avatar_shape, 'circle') = 'square')
      INTO v_actor_name, v_actor_handle, v_actor_avatar_url, v_actor_is_square
      FROM public.profiles
     WHERE id = p_actor_id;
  END IF;

  IF p_target_post_id IS NOT NULL THEN
    SELECT kind INTO v_post_kind
      FROM public.posts
     WHERE id = p_target_post_id;
  END IF;

  IF v_comm_slug IS NOT NULL THEN
    SELECT nullif(name, ''), nullif(icon_url, '')
      INTO v_comm_name, v_comm_icon_url
      FROM public.communities
     WHERE lower(slug) = lower(v_comm_slug)
     LIMIT 1;
  END IF;

  v_base := jsonb_strip_nulls(jsonb_build_object(
    'kind', p_kind,
    'target_tab', p_target_tab,
    'target_post_id', p_target_post_id,
    'post_id', p_target_post_id,
    'post_kind', coalesce(NULLIF(v_extra ->> 'post_kind', ''), v_post_kind),
    'comment_id', v_comment_id,
    'target_conversation_id', v_conv_id,
    'conversation_id', v_conv_id,
    'target_community_slug', v_comm_slug,
    'community_slug', v_comm_slug,
    'community_name', coalesce(NULLIF(v_extra ->> 'community_name', ''), v_comm_name),
    'community_icon_url', coalesce(NULLIF(v_extra ->> 'community_icon_url', ''), v_comm_icon_url),
    'actor_id', p_actor_id,
    'actor_name', coalesce(NULLIF(v_extra ->> 'actor_name', ''), v_actor_name),
    'actor_handle', coalesce(NULLIF(v_extra ->> 'actor_handle', ''), v_actor_handle),
    'actor_avatar_url', coalesce(NULLIF(v_extra ->> 'actor_avatar_url', ''), v_actor_avatar_url),
    'actor_is_square', CASE WHEN v_extra ? 'actor_is_square' THEN (v_extra ->> 'actor_is_square')::boolean ELSE v_actor_is_square END
  )) || v_extra;

  INSERT INTO public.notifications (
    user_id, actor_id, kind, title, body, target_tab, target_post_id,
    target_conversation_id, target_community_slug, metadata
  )
  VALUES (
    p_user_id, p_actor_id, p_kind, p_title, p_body, p_target_tab, p_target_post_id,
    v_conv_id, v_comm_slug, v_base
  )
  RETURNING id INTO v_notif_id;

  v_push_enabled := coalesce((v_prefs ->> 'push_enabled')::boolean, true)
    AND (NOT v_has_np OR coalesce(v_np.push_enabled, true));

  IF v_push_enabled THEN
    v_out_channel := CASE
      WHEN coalesce(NULLIF(p_channel, ''), 'kruz_social') = 'kruz_social' THEN 'kruz_social_v2'
      ELSE p_channel
    END;

    INSERT INTO public.push_outbox (user_id, kind, title, body, channel, data_json)
    VALUES (
      p_user_id,
      p_kind,
      p_title,
      p_body,
      v_out_channel,
      jsonb_strip_nulls(jsonb_build_object(
        'notification_id', v_notif_id,
        'recipient_user_id', p_user_id,
        'recipient_handle', v_recipient_handle
      )) || v_base
    );
  END IF;
END;
$function$;

REVOKE ALL ON FUNCTION private.enqueue_kruz_notification(uuid, uuid, text, text, text, text, uuid, text, jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION private.enqueue_kruz_notification(uuid, uuid, text, text, text, text, uuid, text, jsonb) TO service_role;

CREATE OR REPLACE FUNCTION public.dispatch_due_draft_reminders(p_limit integer DEFAULT 100)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_limit integer := LEAST(GREATEST(COALESCE(p_limit, 100), 1), 200);
  v_now timestamptz := now();
  v_rec record;
  v_preview text;
  v_new_count integer;
  v_dispatched integer := 0;
  v_ids uuid[] := '{}'::uuid[];
BEGIN
  IF NOT private.is_service_role() THEN
    RAISE EXCEPTION 'service_role required';
  END IF;

  FOR v_rec IN
    SELECT d.id, d.user_id, d.kind, d.title, d.thread_items_json, d.reminder_count
      FROM public.post_drafts d
     WHERE (
       (d.reminder_at IS NOT NULL AND d.reminder_at <= v_now AND (d.last_reminded_at IS NULL OR d.last_reminded_at < d.reminder_at))
       OR
       (d.reminder_at IS NULL AND d.updated_at <= v_now - interval '24 hours' AND d.reminder_count < 3 AND (d.last_reminded_at IS NULL OR d.last_reminded_at <= v_now - interval '24 hours'))
     )
     ORDER BY COALESCE(d.reminder_at, d.updated_at) ASC
     LIMIT v_limit
     FOR UPDATE SKIP LOCKED
  LOOP
    v_new_count := coalesce(v_rec.reminder_count, 0) + 1;

    UPDATE public.post_drafts
       SET last_reminded_at = v_now,
           reminder_count = v_new_count
     WHERE id = v_rec.id;

    v_preview := coalesce(
      nullif(btrim(v_rec.title), ''),
      nullif(btrim(v_rec.thread_items_json -> 0 ->> 'text'), ''),
      'Finish and publish your saved draft.'
    );

    PERFORM private.enqueue_kruz_notification(
      v_rec.user_id,
      NULL,
      'draft_reminder',
      'Draft waiting on Kruz',
      left(v_preview, 70),
      'compose',
      NULL,
      'kruz_social_v2',
      jsonb_build_object(
        'draft_id', v_rec.id,
        'draft_kind', v_rec.kind,
        'dedup_key', 'draft:' || v_rec.id || ':' || v_new_count
      )
    );

    v_ids := array_append(v_ids, v_rec.id);
    v_dispatched := v_dispatched + 1;
  END LOOP;

  RETURN jsonb_build_object(
    'ok', true,
    'dispatched_count', v_dispatched,
    'draft_ids', to_jsonb(v_ids)
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.dispatch_due_draft_reminders(integer) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.dispatch_due_draft_reminders(integer) TO service_role;

-- 6. Closed-loop ranking affinity triggers (post_engagements, post_comments), set_squad_vote, get_my_ranking_signals, user_blocks search, and keyset fetch_feed_page
CREATE OR REPLACE FUNCTION private.trg_sync_engagement_affinity()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_row public.post_engagements%ROWTYPE;
  v_kind text;
  v_author_id uuid;
  v_topic text;
  v_community text;
  v_norm_topic text;
  v_delta double precision := 0.0;
  v_eng_delta integer := 0;
  v_skip_delta integer := 0;
BEGIN
  IF TG_OP = 'INSERT' THEN
    v_row := NEW;
  ELSE
    v_row := OLD;
  END IF;

  v_kind := lower(coalesce(v_row.kind, ''));
  IF v_kind NOT IN ('like', 'repost', 'bookmark', 'hide', 'skip') THEN
    RETURN NULL;
  END IF;

  SELECT author_id, topic, community_slug
    INTO v_author_id, v_topic, v_community
    FROM public.posts
   WHERE id = v_row.post_id;

  IF NOT FOUND OR v_author_id IS NULL OR v_author_id = v_row.user_id THEN
    RETURN NULL;
  END IF;

  IF v_kind = 'like' THEN
    v_delta := 0.35;
    v_eng_delta := 1;
  ELSIF v_kind IN ('repost', 'bookmark') THEN
    v_delta := 0.55;
    v_eng_delta := 1;
  ELSE
    v_delta := -0.45;
    v_skip_delta := 1;
  END IF;

  IF TG_OP = 'DELETE' THEN
    v_delta := -v_delta;
    v_eng_delta := -v_eng_delta;
    v_skip_delta := -v_skip_delta;
  END IF;

  INSERT INTO public.user_author_affinity (
    user_id, author_id, score, engagements_count, skips_count, last_interacted_at
  ) VALUES (
    v_row.user_id,
    v_author_id,
    GREATEST(-1.5, LEAST(4.0, v_delta)),
    GREATEST(0, v_eng_delta),
    GREATEST(0, v_skip_delta),
    now()
  )
  ON CONFLICT (user_id, author_id) DO UPDATE
    SET score = GREATEST(-1.5, LEAST(4.0, public.user_author_affinity.score + v_delta)),
        engagements_count = GREATEST(0, public.user_author_affinity.engagements_count + v_eng_delta),
        skips_count = GREATEST(0, public.user_author_affinity.skips_count + v_skip_delta),
        last_interacted_at = now();

  v_norm_topic := lower(btrim(coalesce(nullif(v_topic, ''), nullif(v_community, ''), '')));
  IF v_norm_topic <> '' AND length(v_norm_topic) <= 64 THEN
    INSERT INTO public.user_interest_signals (
      user_id, topic, score, engagements, skips, updated_at
    ) VALUES (
      v_row.user_id,
      v_norm_topic,
      GREATEST(-1.5, LEAST(4.0, 1.0 + v_delta)),
      GREATEST(0, v_eng_delta),
      GREATEST(0, v_skip_delta),
      now()
    )
    ON CONFLICT (user_id, topic) DO UPDATE
      SET score = GREATEST(-1.5, LEAST(4.0, public.user_interest_signals.score + v_delta)),
          engagements = GREATEST(0, public.user_interest_signals.engagements + v_eng_delta),
          skips = GREATEST(0, public.user_interest_signals.skips + v_skip_delta),
          updated_at = now();
  END IF;

  RETURN NULL;
END;
$function$;

DROP TRIGGER IF EXISTS trg_post_engagements_affinity ON public.post_engagements;
CREATE TRIGGER trg_post_engagements_affinity
  AFTER INSERT OR DELETE ON public.post_engagements
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_sync_engagement_affinity();

CREATE OR REPLACE FUNCTION private.trg_sync_comment_affinity()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_author_id uuid;
  v_topic text;
  v_community text;
  v_norm_topic text;
BEGIN
  SELECT author_id, topic, community_slug
    INTO v_author_id, v_topic, v_community
    FROM public.posts
   WHERE id = NEW.post_id;

  IF NOT FOUND OR v_author_id IS NULL OR v_author_id = NEW.author_id THEN
    RETURN NULL;
  END IF;

  INSERT INTO public.user_author_affinity (
    user_id, author_id, score, engagements_count, last_interacted_at
  ) VALUES (
    NEW.author_id, v_author_id, 0.55, 1, now()
  )
  ON CONFLICT (user_id, author_id) DO UPDATE
    SET score = GREATEST(-1.5, LEAST(4.0, public.user_author_affinity.score + 0.55)),
        engagements_count = public.user_author_affinity.engagements_count + 1,
        last_interacted_at = now();

  v_norm_topic := lower(btrim(coalesce(nullif(v_topic, ''), nullif(v_community, ''), '')));
  IF v_norm_topic <> '' AND length(v_norm_topic) <= 64 THEN
    INSERT INTO public.user_interest_signals (
      user_id, topic, score, engagements, updated_at
    ) VALUES (
      NEW.author_id, v_norm_topic, 1.55, 1, now()
    )
    ON CONFLICT (user_id, topic) DO UPDATE
      SET score = GREATEST(-1.5, LEAST(4.0, public.user_interest_signals.score + 0.55)),
          engagements = public.user_interest_signals.engagements + 1,
          updated_at = now();
  END IF;

  RETURN NULL;
END;
$function$;

DROP TRIGGER IF EXISTS trg_post_comments_affinity ON public.post_comments;
CREATE TRIGGER trg_post_comments_affinity
  AFTER INSERT ON public.post_comments
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_sync_comment_affinity();

CREATE OR REPLACE FUNCTION public.set_squad_vote(p_post_id uuid, p_direction integer)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_deleted_at timestamptz;
  v_deleted_reason text;
  v_author_id uuid;
  v_topic text;
  v_community text;
  v_norm_topic text;
  v_prev_vote integer := 0;
  v_prev_score double precision := 0.0;
  v_new_score double precision := 0.0;
  v_delta double precision := 0.0;
  v_eng_delta integer := 0;
  v_skip_delta integer := 0;
  v_up int := 0;
  v_down int := 0;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'code', 'AUTH_REQUIRED', 'message', 'Please sign in to vote.');
  END IF;
  IF p_direction IS NULL OR p_direction NOT IN (-1, 0, 1) THEN
    RETURN jsonb_build_object('ok', false, 'code', 'INVALID_VOTE', 'message', 'Invalid vote direction.');
  END IF;

  SELECT deleted_at, deleted_reason, author_id, topic, community_slug
    INTO v_deleted_at, v_deleted_reason, v_author_id, v_topic, v_community
    FROM public.posts
   WHERE id = p_post_id;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'code', 'POST_NOT_FOUND', 'message', 'This post is no longer available.');
  END IF;
  IF v_deleted_at IS NOT NULL THEN
    RETURN jsonb_build_object(
      'ok', false,
      'code', 'POST_DELETED',
      'deleted_reason', coalesce(v_deleted_reason, 'author'),
      'message', CASE
        WHEN v_deleted_reason = 'moderator' THEN 'This post is unavailable because it violated the Kruz Rules.'
        ELSE 'This post was deleted by the post author.'
      END
    );
  END IF;

  SELECT vote INTO v_prev_vote
    FROM public.squad_votes
   WHERE post_id = p_post_id AND user_id = v_uid;
  v_prev_vote := coalesce(v_prev_vote, 0);

  IF p_direction = 0 THEN
    DELETE FROM public.squad_votes WHERE post_id = p_post_id AND user_id = v_uid;
  ELSE
    INSERT INTO public.squad_votes (post_id, user_id, vote, updated_at)
    VALUES (p_post_id, v_uid, p_direction::smallint, now())
    ON CONFLICT (post_id, user_id)
    DO UPDATE SET vote = EXCLUDED.vote, updated_at = now();
  END IF;

  IF v_author_id IS NOT NULL AND v_author_id <> v_uid AND v_prev_vote <> p_direction THEN
    v_prev_score := CASE WHEN v_prev_vote = 1 THEN 0.30 WHEN v_prev_vote = -1 THEN -0.45 ELSE 0.0 END;
    v_new_score := CASE WHEN p_direction = 1 THEN 0.30 WHEN p_direction = -1 THEN -0.45 ELSE 0.0 END;
    v_delta := v_new_score - v_prev_score;
    v_eng_delta := (CASE WHEN p_direction = 1 THEN 1 ELSE 0 END) - (CASE WHEN v_prev_vote = 1 THEN 1 ELSE 0 END);
    v_skip_delta := (CASE WHEN p_direction = -1 THEN 1 ELSE 0 END) - (CASE WHEN v_prev_vote = -1 THEN 1 ELSE 0 END);

    INSERT INTO public.user_author_affinity (
      user_id, author_id, score, engagements_count, skips_count, last_interacted_at
    ) VALUES (
      v_uid,
      v_author_id,
      GREATEST(-1.5, LEAST(4.0, v_delta)),
      GREATEST(0, v_eng_delta),
      GREATEST(0, v_skip_delta),
      now()
    )
    ON CONFLICT (user_id, author_id) DO UPDATE
      SET score = GREATEST(-1.5, LEAST(4.0, public.user_author_affinity.score + v_delta)),
          engagements_count = GREATEST(0, public.user_author_affinity.engagements_count + v_eng_delta),
          skips_count = GREATEST(0, public.user_author_affinity.skips_count + v_skip_delta),
          last_interacted_at = now();

    v_norm_topic := lower(btrim(coalesce(nullif(v_topic, ''), nullif(v_community, ''), '')));
    IF v_norm_topic <> '' AND length(v_norm_topic) <= 64 THEN
      INSERT INTO public.user_interest_signals (
        user_id, topic, score, engagements, skips, updated_at
      ) VALUES (
        v_uid,
        v_norm_topic,
        GREATEST(-1.5, LEAST(4.0, 1.0 + v_delta)),
        GREATEST(0, v_eng_delta),
        GREATEST(0, v_skip_delta),
        now()
      )
      ON CONFLICT (user_id, topic) DO UPDATE
        SET score = GREATEST(-1.5, LEAST(4.0, public.user_interest_signals.score + v_delta)),
            engagements = GREATEST(0, public.user_interest_signals.engagements + v_eng_delta),
            skips = GREATEST(0, public.user_interest_signals.skips + v_skip_delta),
            updated_at = now();
    END IF;
  END IF;

  SELECT coalesce(upvotes_count, 0), coalesce(downvotes_count, 0)
    INTO v_up, v_down
    FROM public.posts
   WHERE id = p_post_id;

  RETURN jsonb_build_object(
    'ok', true,
    'vote', p_direction,
    'upvotes_count', v_up,
    'downvotes_count', v_down,
    'score', (v_up - v_down)
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.get_my_ranking_signals()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_interests text[] := '{}'::text[];
  v_campus text := '';
  v_home_hub text := '';
  v_following text[] := '{}'::text[];
  v_squads text[] := '{}'::text[];
  v_blocked uuid[] := '{}'::uuid[];
  v_hidden uuid[] := '{}'::uuid[];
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

  SELECT coalesce(array_agg(DISTINCT other_id), '{}'::uuid[])
  INTO v_blocked
  FROM (
    SELECT CASE WHEN ub.blocker_id = v_uid THEN ub.blocked_id ELSE ub.blocker_id END AS other_id
    FROM public.user_blocks ub
    WHERE ub.blocker_id = v_uid OR ub.blocked_id = v_uid
  ) b
  WHERE other_id IS NOT NULL AND other_id <> v_uid;

  SELECT coalesce(array_agg(DISTINCT pe.post_id), '{}'::uuid[])
  INTO v_hidden
  FROM public.post_engagements pe
  WHERE pe.user_id = v_uid AND pe.kind = 'hide';

  SELECT coalesce(jsonb_object_agg(t.topic, t.score), '{}'::jsonb)
  INTO v_topics
  FROM (
    SELECT topic, score
    FROM public.user_interest_signals
    WHERE user_id = v_uid
    ORDER BY abs(score) DESC, updated_at DESC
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
    ORDER BY (abs(score) * 0.6 + extract(epoch FROM last_interacted_at) / 1e9) DESC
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
    'blocked_user_ids', to_jsonb(v_blocked),
    'hidden_post_ids', to_jsonb(v_hidden),
    'topic_weights', v_topics,
    'author_signals', v_authors
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.search_profiles_with_follow_state(
  p_query text DEFAULT ''::text,
  p_limit integer DEFAULT 20
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_q text := lower(btrim(regexp_replace(coalesce(p_query, ''), '^@+', '')));
  v_lim int := greatest(1, least(coalesce(p_limit, 20), 60));
  v_out jsonb;
BEGIN
  SELECT coalesce(jsonb_agg(row_to_json(t)), '[]'::jsonb) INTO v_out
  FROM (
    SELECT
      p.id,
      p.handle,
      p.display_name,
      p.bio,
      p.campus,
      p.avatar_url,
      p.avatar_shape,
      p.account_tier,
      p.affiliated_org,
      p.affiliated_org_avatar_url,
      p.followers_count,
      p.following_count,
      CASE WHEN v_uid IS NOT NULL THEN EXISTS (
        SELECT 1 FROM public.follows f WHERE f.follower_id = v_uid AND f.followee_id = p.id
      ) ELSE false END AS is_following,
      CASE WHEN v_uid IS NOT NULL THEN EXISTS (
        SELECT 1 FROM public.follows f WHERE f.follower_id = p.id AND f.followee_id = v_uid
      ) ELSE false END AS follows_me
    FROM public.profiles p
    WHERE NOT coalesce(p.is_banned, false)
      AND coalesce(p.account_status, 'active') <> 'suspended'
      AND (
        v_uid IS NULL
        OR NOT EXISTS (
          SELECT 1 FROM public.user_blocks ub
           WHERE (ub.blocker_id = v_uid AND ub.blocked_id = p.id)
              OR (ub.blocker_id = p.id AND ub.blocked_id = v_uid)
        )
      )
      AND (
        v_q = ''
        OR lower(p.handle) LIKE '%' || v_q || '%'
        OR lower(coalesce(p.display_name, '')) LIKE '%' || v_q || '%'
      )
    ORDER BY
      CASE WHEN v_q <> '' AND lower(p.handle) = v_q THEN 0
           WHEN v_q <> '' AND lower(p.handle) LIKE v_q || '%' THEN 1
           ELSE 2 END,
      coalesce(p.followers_count, 0) DESC,
      p.created_at DESC
    LIMIT v_lim
  ) t;

  RETURN v_out;
END;
$function$;

CREATE OR REPLACE FUNCTION public.fetch_feed_page(
  p_kind text DEFAULT 'pulse'::text,
  p_tab text DEFAULT 'for-you'::text,
  p_campus text DEFAULT 'ALL'::text,
  p_cursor_ts timestamptz DEFAULT NULL,
  p_cursor_id uuid DEFAULT NULL,
  p_limit integer DEFAULT 30
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_kind text := lower(btrim(coalesce(p_kind, 'pulse')));
  v_tab text := lower(btrim(coalesce(p_tab, 'for-you')));
  v_campus text := btrim(coalesce(p_campus, 'ALL'));
  v_limit integer := LEAST(GREATEST(COALESCE(p_limit, 30), 1), 100);
  v_items jsonb := '[]'::jsonb;
  v_has_more boolean := false;
  v_next_ts timestamptz := NULL;
  v_next_id uuid := NULL;
BEGIN
  WITH raw_rows AS (
    SELECT
      p.*,
      COALESCE(p.published_at, p.created_at) AS eff_ts,
      jsonb_build_object(
        'id', pr.id,
        'handle', pr.handle,
        'display_name', pr.display_name,
        'bio', COALESCE(pr.bio, ''),
        'campus', COALESCE(pr.campus, 'ALL'),
        'home_hub', COALESCE(pr.home_hub, 'Lagos'),
        'avatar_url', pr.avatar_url,
        'banner_url', pr.banner_url,
        'avatar_shape', COALESCE(pr.avatar_shape, 'circle'),
        'account_tier', COALESCE(pr.account_tier, 'free'),
        'verified_since', pr.verified_since,
        'affiliated_org', pr.affiliated_org,
        'affiliated_org_avatar_url', pr.affiliated_org_avatar_url,
        'followers_count', COALESCE(pr.followers_count, 0),
        'following_count', COALESCE(pr.following_count, 0),
        'karma_score', COALESCE(pr.karma_score, 0),
        'is_online', COALESCE(pr.is_online, false),
        'last_seen_at', pr.last_seen_at,
        'created_at', pr.created_at
      ) AS author_obj,
      CASE
        WHEN sp.id IS NOT NULL THEN to_jsonb(sp.*) || jsonb_build_object(
          'host', jsonb_build_object(
            'id', sh.id,
            'handle', sh.handle,
            'display_name', sh.display_name,
            'avatar_url', sh.avatar_url,
            'avatar_shape', COALESCE(sh.avatar_shape, 'circle'),
            'account_tier', COALESCE(sh.account_tier, 'free'),
            'verified_since', sh.verified_since,
            'affiliated_org', sh.affiliated_org,
            'affiliated_org_avatar_url', sh.affiliated_org_avatar_url
          )
        )
        ELSE NULL
      END AS space_obj
    FROM public.posts p
    JOIN public.profiles pr ON pr.id = p.author_id
    LEFT JOIN public.audio_spaces sp ON sp.id = p.space_id
    LEFT JOIN public.profiles sh ON sh.id = sp.host_id
    WHERE p.deleted_at IS NULL
      AND p.status = 'published'
      AND (p.scheduled_for IS NULL OR p.scheduled_for <= now())
      AND p.thread_root_id IS NULL
      AND COALESCE(pr.is_banned, false) = false
      AND COALESCE(pr.account_status, 'active') NOT IN ('suspended', 'banned')
      AND (v_kind IN ('', 'all') OR p.kind = v_kind)
      AND (v_campus IN ('', 'ALL', 'all') OR upper(p.campus) = upper(v_campus))
      AND (
        v_tab <> 'following'
        OR (
          v_uid IS NOT NULL
          AND (
            p.author_id = v_uid
            OR EXISTS (
              SELECT 1 FROM public.follows f
               WHERE f.follower_id = v_uid AND f.followee_id = p.author_id
            )
          )
        )
      )
      AND (
        v_uid IS NULL
        OR NOT EXISTS (
          SELECT 1 FROM public.user_blocks ub
           WHERE (ub.blocker_id = v_uid AND ub.blocked_id = p.author_id)
              OR (ub.blocker_id = p.author_id AND ub.blocked_id = v_uid)
        )
      )
      AND (
        v_uid IS NULL
        OR NOT EXISTS (
          SELECT 1 FROM public.post_engagements pe
           WHERE pe.post_id = p.id AND pe.user_id = v_uid AND pe.kind = 'hide'
        )
      )
      AND (
        p_cursor_ts IS NULL
        OR (COALESCE(p.published_at, p.created_at), p.id) < (
          p_cursor_ts,
          COALESCE(p_cursor_id, '00000000-0000-0000-0000-000000000000'::uuid)
        )
      )
    ORDER BY COALESCE(p.published_at, p.created_at) DESC, p.id DESC
    LIMIT v_limit + 1
  ),
  sliced AS (
    SELECT * FROM raw_rows
    ORDER BY eff_ts DESC, id DESC
    LIMIT v_limit
  ),
  extra AS (
    SELECT count(*)::int AS total_fetched FROM raw_rows
  ),
  last_row AS (
    SELECT eff_ts, id FROM sliced ORDER BY eff_ts ASC, id ASC LIMIT 1
  )
  SELECT
    COALESCE((
      SELECT jsonb_agg(
        (to_jsonb(s.*) - 'eff_ts' - 'author_obj' - 'space_obj')
        || jsonb_build_object('author', s.author_obj, 'space', s.space_obj)
        ORDER BY s.eff_ts DESC, s.id DESC
      )
      FROM sliced s
    ), '[]'::jsonb),
    COALESCE((SELECT total_fetched > v_limit FROM extra), false),
    (SELECT eff_ts FROM last_row),
    (SELECT id FROM last_row)
  INTO v_items, v_has_more, v_next_ts, v_next_id;

  RETURN jsonb_build_object(
    'items', v_items,
    'next_cursor_ts', v_next_ts,
    'next_cursor_id', v_next_id,
    'has_more', v_has_more
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.fetch_feed_page(text, text, text, timestamptz, uuid, integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.fetch_feed_page(text, text, text, timestamptz, uuid, integer) TO anon, authenticated;
