-- Kruz v34 migration:
-- 1. Enrich v_active_stories with avatar_shape, affiliated_org_avatar_url, campus, views_count (excl. author), likes_count
-- 2. Add story RPCs: record_story_view, toggle_story_like, list_story_viewers, delete_own_story
-- 3. Add comment engagement counts & posts.quoted_comment_id
-- 4. Create comment_engagements table (like, repost, bookmark) with RLS & indexes
-- 5. Triggers for syncing comment_engagements counts/notifications and quoted post/comment counts/notifications
-- 6. RPCs: toggle_comment_engagement, list_bookmarked_comments

-- ---------------------------------------------------------------------------
-- 1. Enriched v_active_stories view
-- ---------------------------------------------------------------------------
DROP VIEW IF EXISTS public.v_active_stories;

CREATE VIEW public.v_active_stories
WITH (security_invoker = true) AS
SELECT
  s.id,
  s.author_id,
  s.slide_type,
  s.media_url,
  s.caption,
  s.text_overlay,
  s.text_style,
  s.location_label,
  s.location_style,
  s.location_offset_x,
  s.location_offset_y,
  s.music_tag,
  s.is_close_friends,
  s.expires_at,
  s.created_at,
  p.handle,
  p.display_name,
  p.avatar_url,
  p.account_tier,
  p.affiliated_org,
  p.avatar_shape,
  p.affiliated_org_avatar_url,
  p.campus,
  (
    SELECT count(*)::int
    FROM public.story_views sv
    WHERE sv.story_id = s.id
      AND sv.viewer_id <> s.author_id
  ) AS views_count,
  (
    SELECT count(*)::int
    FROM public.story_views sv
    WHERE sv.story_id = s.id
      AND sv.liked = true
  ) AS likes_count
FROM public.stories s
JOIN public.profiles p ON p.id = s.author_id
WHERE s.expires_at > now();

GRANT SELECT ON public.v_active_stories TO anon, authenticated;

-- ---------------------------------------------------------------------------
-- 2. Performance indexes for stories & quoted references
-- ---------------------------------------------------------------------------
CREATE INDEX IF NOT EXISTS story_views_viewer_id_idx
  ON public.story_views (viewer_id);

CREATE INDEX IF NOT EXISTS stories_author_expires_idx
  ON public.stories (author_id, expires_at DESC);

CREATE INDEX IF NOT EXISTS posts_quoted_post_id_idx
  ON public.posts (quoted_post_id)
  WHERE quoted_post_id IS NOT NULL;

-- ---------------------------------------------------------------------------
-- 3. Story RPCs
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.record_story_view(p_story_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (select auth.uid());
  v_author_id uuid;
  v_views_count int := 0;
  v_likes_count int := 0;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT s.author_id
    INTO v_author_id
    FROM public.stories s
   WHERE s.id = p_story_id
     AND s.expires_at > now();

  IF v_author_id IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'story_not_found');
  END IF;

  IF v_uid <> v_author_id THEN
    INSERT INTO public.story_views (story_id, viewer_id, liked, viewed_at)
    VALUES (p_story_id, v_uid, false, now())
    ON CONFLICT (story_id, viewer_id) DO NOTHING;
  END IF;

  SELECT
    count(*) FILTER (WHERE sv.viewer_id <> v_author_id)::int,
    count(*) FILTER (WHERE sv.liked = true)::int
    INTO v_views_count, v_likes_count
    FROM public.story_views sv
   WHERE sv.story_id = p_story_id;

  RETURN jsonb_build_object(
    'ok', true,
    'views_count', COALESCE(v_views_count, 0),
    'likes_count', COALESCE(v_likes_count, 0)
  );
END;
$$;

REVOKE ALL ON FUNCTION public.record_story_view(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.record_story_view(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.toggle_story_like(p_story_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (select auth.uid());
  v_author_id uuid;
  v_liked boolean := false;
  v_views_count int := 0;
  v_likes_count int := 0;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT s.author_id
    INTO v_author_id
    FROM public.stories s
   WHERE s.id = p_story_id
     AND s.expires_at > now();

  IF v_author_id IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'story_not_found');
  END IF;

  INSERT INTO public.story_views (story_id, viewer_id, liked, viewed_at)
  VALUES (p_story_id, v_uid, true, now())
  ON CONFLICT (story_id, viewer_id)
  DO UPDATE SET liked = NOT public.story_views.liked
  RETURNING liked INTO v_liked;

  SELECT
    count(*) FILTER (WHERE sv.viewer_id <> v_author_id)::int,
    count(*) FILTER (WHERE sv.liked = true)::int
    INTO v_views_count, v_likes_count
    FROM public.story_views sv
   WHERE sv.story_id = p_story_id;

  RETURN jsonb_build_object(
    'ok', true,
    'liked', COALESCE(v_liked, false),
    'views_count', COALESCE(v_views_count, 0),
    'likes_count', COALESCE(v_likes_count, 0)
  );
END;
$$;

REVOKE ALL ON FUNCTION public.toggle_story_like(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.toggle_story_like(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.list_story_viewers(p_story_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (select auth.uid());
  v_author_id uuid;
  v_result jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT s.author_id
    INTO v_author_id
    FROM public.stories s
   WHERE s.id = p_story_id;

  IF v_author_id IS NULL THEN
    RETURN '[]'::jsonb;
  END IF;

  IF v_uid <> v_author_id THEN
    RAISE EXCEPTION 'Only the story author can view the viewers list';
  END IF;

  SELECT COALESCE(jsonb_agg(row_json), '[]'::jsonb)
    INTO v_result
    FROM (
      SELECT jsonb_build_object(
        'id', p.id,
        'handle', p.handle,
        'display_name', p.display_name,
        'avatar_url', p.avatar_url,
        'avatar_shape', p.avatar_shape,
        'account_tier', p.account_tier,
        'affiliated_org', p.affiliated_org,
        'affiliated_org_avatar_url', p.affiliated_org_avatar_url,
        'campus', p.campus,
        'liked', sv.liked,
        'viewed_at', sv.viewed_at
      ) AS row_json
      FROM public.story_views sv
      JOIN public.profiles p ON p.id = sv.viewer_id
      WHERE sv.story_id = p_story_id
        AND sv.viewer_id <> v_author_id
      ORDER BY sv.liked DESC, sv.viewed_at DESC
    ) sub;

  RETURN v_result;
END;
$$;

REVOKE ALL ON FUNCTION public.list_story_viewers(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_story_viewers(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.delete_own_story(p_story_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (select auth.uid());
  v_deleted_count int := 0;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  DELETE FROM public.stories
   WHERE id = p_story_id
     AND author_id = v_uid;

  GET DIAGNOSTICS v_deleted_count = ROW_COUNT;

  RETURN jsonb_build_object(
    'ok', v_deleted_count > 0,
    'deleted', v_deleted_count > 0
  );
END;
$$;

REVOKE ALL ON FUNCTION public.delete_own_story(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.delete_own_story(uuid) TO authenticated;

-- ---------------------------------------------------------------------------
-- 4. Comment engagement columns & posts.quoted_comment_id
-- ---------------------------------------------------------------------------
ALTER TABLE public.post_comments
  ADD COLUMN IF NOT EXISTS reposts_count integer NOT NULL DEFAULT 0 CHECK (reposts_count >= 0),
  ADD COLUMN IF NOT EXISTS bookmarks_count integer NOT NULL DEFAULT 0 CHECK (bookmarks_count >= 0),
  ADD COLUMN IF NOT EXISTS quotes_count integer NOT NULL DEFAULT 0 CHECK (quotes_count >= 0);

ALTER TABLE public.posts
  ADD COLUMN IF NOT EXISTS quoted_comment_id uuid REFERENCES public.post_comments(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS posts_quoted_comment_id_idx
  ON public.posts (quoted_comment_id)
  WHERE quoted_comment_id IS NOT NULL;

-- ---------------------------------------------------------------------------
-- 5. comment_engagements table + RLS + indexes
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.comment_engagements (
  comment_id uuid NOT NULL REFERENCES public.post_comments(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  kind text NOT NULL CHECK (kind IN ('like', 'repost', 'bookmark')),
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (comment_id, user_id, kind)
);

CREATE INDEX IF NOT EXISTS comment_engagements_user_kind_created_idx
  ON public.comment_engagements (user_id, kind, created_at DESC);

CREATE INDEX IF NOT EXISTS comment_engagements_comment_kind_idx
  ON public.comment_engagements (comment_id, kind);

ALTER TABLE public.comment_engagements ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "comment_engagements_select" ON public.comment_engagements;
CREATE POLICY "comment_engagements_select"
  ON public.comment_engagements
  FOR SELECT
  TO anon, authenticated
  USING (user_id = (select auth.uid()) OR kind = 'repost');

DROP POLICY IF EXISTS "comment_engagements_insert_own" ON public.comment_engagements;
CREATE POLICY "comment_engagements_insert_own"
  ON public.comment_engagements
  FOR INSERT
  TO authenticated
  WITH CHECK (user_id = (select auth.uid()));

DROP POLICY IF EXISTS "comment_engagements_delete_own" ON public.comment_engagements;
CREATE POLICY "comment_engagements_delete_own"
  ON public.comment_engagements
  FOR DELETE
  TO authenticated
  USING (user_id = (select auth.uid()));

GRANT SELECT ON public.comment_engagements TO anon, authenticated;
GRANT INSERT, DELETE ON public.comment_engagements TO authenticated;

-- ---------------------------------------------------------------------------
-- 6. Triggers for comment_engagements & quoted counts + notifications
-- ---------------------------------------------------------------------------
CREATE SCHEMA IF NOT EXISTS private;

CREATE OR REPLACE FUNCTION private.trg_sync_comment_engagement_counts()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_comment_id uuid := COALESCE(NEW.comment_id, OLD.comment_id);
  v_kind text := COALESCE(NEW.kind, OLD.kind);
  v_delta int := CASE WHEN TG_OP = 'INSERT' THEN 1 ELSE -1 END;
  v_author_id uuid;
  v_post_id uuid;
  v_post_kind text;
  v_body text;
  v_actor_name text;
BEGIN
  IF v_kind = 'like' THEN
    UPDATE public.post_comments
       SET likes_count = GREATEST(0, likes_count + v_delta)
     WHERE id = v_comment_id;
  ELSIF v_kind = 'repost' THEN
    UPDATE public.post_comments
       SET reposts_count = GREATEST(0, reposts_count + v_delta)
     WHERE id = v_comment_id;
  ELSIF v_kind = 'bookmark' THEN
    UPDATE public.post_comments
       SET bookmarks_count = GREATEST(0, bookmarks_count + v_delta)
     WHERE id = v_comment_id;
  END IF;

  IF TG_OP = 'INSERT' AND v_kind IN ('like', 'repost') THEN
    SELECT c.author_id, c.post_id, COALESCE(p.kind, 'pulse'), LEFT(COALESCE(c.body, ''), 120)
      INTO v_author_id, v_post_id, v_post_kind, v_body
      FROM public.post_comments c
      LEFT JOIN public.posts p ON p.id = c.post_id
     WHERE c.id = v_comment_id;

    IF v_author_id IS NOT NULL AND v_author_id <> NEW.user_id THEN
      SELECT COALESCE(NULLIF(display_name, ''), '@' || handle, 'Someone')
        INTO v_actor_name
        FROM public.profiles
       WHERE id = NEW.user_id;

      INSERT INTO public.notifications (user_id, actor_id, kind, title, body, target_post_id, target_tab)
      VALUES (
        v_author_id,
        NEW.user_id,
        v_kind,
        v_actor_name || CASE WHEN v_kind = 'like' THEN ' liked your comment' ELSE ' reposted your comment' END,
        v_body,
        v_post_id,
        v_post_kind
      );
    END IF;
  END IF;

  RETURN COALESCE(NEW, OLD);
END;
$$;

DROP TRIGGER IF EXISTS trg_sync_comment_engagement_counts ON public.comment_engagements;
CREATE TRIGGER trg_sync_comment_engagement_counts
  AFTER INSERT OR DELETE ON public.comment_engagements
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_sync_comment_engagement_counts();

CREATE OR REPLACE FUNCTION private.trg_sync_quoted_counts()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_quoted_comment_id uuid := CASE WHEN TG_OP = 'INSERT' THEN NEW.quoted_comment_id ELSE OLD.quoted_comment_id END;
  v_quoted_post_id uuid := CASE WHEN TG_OP = 'INSERT' THEN NEW.quoted_post_id ELSE OLD.quoted_post_id END;
  v_delta int := CASE WHEN TG_OP = 'INSERT' THEN 1 ELSE -1 END;
  v_target_author uuid;
  v_actor_name text;
  v_snippet text;
BEGIN
  IF v_quoted_comment_id IS NOT NULL THEN
    UPDATE public.post_comments
       SET quotes_count = GREATEST(0, quotes_count + v_delta)
     WHERE id = v_quoted_comment_id;

    IF TG_OP = 'INSERT' THEN
      SELECT c.author_id, LEFT(COALESCE(NEW.body, ''), 120)
        INTO v_target_author, v_snippet
        FROM public.post_comments c
       WHERE c.id = v_quoted_comment_id;

      IF v_target_author IS NOT NULL AND v_target_author <> NEW.author_id THEN
        SELECT COALESCE(NULLIF(display_name, ''), '@' || handle, 'Someone')
          INTO v_actor_name
          FROM public.profiles
         WHERE id = NEW.author_id;

        INSERT INTO public.notifications (user_id, actor_id, kind, title, body, target_post_id, target_tab)
        VALUES (
          v_target_author,
          NEW.author_id,
          'quote',
          v_actor_name || ' quoted your comment',
          v_snippet,
          NEW.id,
          COALESCE(NEW.kind, 'pulse')
        );
      END IF;
    END IF;
  END IF;

  IF TG_OP = 'INSERT' AND v_quoted_post_id IS NOT NULL THEN
    SELECT p.author_id, LEFT(COALESCE(NEW.body, ''), 120)
      INTO v_target_author, v_snippet
      FROM public.posts p
     WHERE p.id = v_quoted_post_id;

    IF v_target_author IS NOT NULL AND v_target_author <> NEW.author_id THEN
      SELECT COALESCE(NULLIF(display_name, ''), '@' || handle, 'Someone')
        INTO v_actor_name
        FROM public.profiles
       WHERE id = NEW.author_id;

      INSERT INTO public.notifications (user_id, actor_id, kind, title, body, target_post_id, target_tab)
      VALUES (
        v_target_author,
        NEW.author_id,
        'quote',
        v_actor_name || ' quoted your post',
        v_snippet,
        NEW.id,
        COALESCE(NEW.kind, 'pulse')
      );
    END IF;
  END IF;

  RETURN COALESCE(NEW, OLD);
END;
$$;

DROP TRIGGER IF EXISTS trg_sync_quoted_counts ON public.posts;
CREATE TRIGGER trg_sync_quoted_counts
  AFTER INSERT OR DELETE ON public.posts
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_sync_quoted_counts();

-- ---------------------------------------------------------------------------
-- 7. Comment engagement RPCs
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.toggle_comment_engagement(p_comment_id uuid, p_kind text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (select auth.uid());
  v_active boolean := false;
  v_exists boolean := false;
  v_likes int := 0;
  v_reposts int := 0;
  v_bookmarks int := 0;
  v_quotes int := 0;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  IF p_kind NOT IN ('like', 'repost', 'bookmark') THEN
    RAISE EXCEPTION 'Invalid engagement kind: %', p_kind;
  END IF;

  IF NOT EXISTS (SELECT 1 FROM public.post_comments WHERE id = p_comment_id) THEN
    RETURN jsonb_build_object('ok', false, 'error', 'comment_not_found');
  END IF;

  SELECT EXISTS (
    SELECT 1
      FROM public.comment_engagements
     WHERE comment_id = p_comment_id
       AND user_id = v_uid
       AND kind = p_kind
  ) INTO v_exists;

  IF v_exists THEN
    DELETE FROM public.comment_engagements
     WHERE comment_id = p_comment_id
       AND user_id = v_uid
       AND kind = p_kind;
    v_active := false;
  ELSE
    INSERT INTO public.comment_engagements (comment_id, user_id, kind)
    VALUES (p_comment_id, v_uid, p_kind)
    ON CONFLICT DO NOTHING;
    v_active := true;
  END IF;

  SELECT likes_count, reposts_count, bookmarks_count, quotes_count
    INTO v_likes, v_reposts, v_bookmarks, v_quotes
    FROM public.post_comments
   WHERE id = p_comment_id;

  RETURN jsonb_build_object(
    'ok', true,
    'kind', p_kind,
    'active', v_active,
    'likes_count', COALESCE(v_likes, 0),
    'reposts_count', COALESCE(v_reposts, 0),
    'bookmarks_count', COALESCE(v_bookmarks, 0),
    'quotes_count', COALESCE(v_quotes, 0)
  );
END;
$$;

REVOKE ALL ON FUNCTION public.toggle_comment_engagement(uuid, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.toggle_comment_engagement(uuid, text) TO authenticated;

CREATE OR REPLACE FUNCTION public.list_bookmarked_comments(p_limit int DEFAULT 50)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (select auth.uid());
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
      LEFT JOIN public.posts p ON p.id = c.post_id
      LEFT JOIN public.profiles pa ON pa.id = p.author_id
      WHERE ce.user_id = v_uid
        AND ce.kind = 'bookmark'
      ORDER BY ce.created_at DESC
      LIMIT v_safe_limit
    ) sub;

  RETURN v_result;
END;
$$;

REVOKE ALL ON FUNCTION public.list_bookmarked_comments(int) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_bookmarked_comments(int) TO authenticated;
