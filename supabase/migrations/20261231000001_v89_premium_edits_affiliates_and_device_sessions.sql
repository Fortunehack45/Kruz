-- v89: Premium+ Post/Reel/Squad/Comment/Reply Editing (incl. media) + X-Style Version History,
--      Organization Affiliates Sync & Profile Listing Fix,
--      Instant Login Security Alerts & Active Device Sessions (X & Google Style).

-- ═════════════════════════════════════════════════════════════════════════════
-- 1. EDIT COUNTS & IMMUTABLE VERSION HISTORY TABLES
-- ═════════════════════════════════════════════════════════════════════════════
ALTER TABLE public.posts
  ADD COLUMN IF NOT EXISTS edit_count integer NOT NULL DEFAULT 0;

ALTER TABLE public.post_comments
  ADD COLUMN IF NOT EXISTS edit_count integer NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS public.post_edit_history (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  post_id uuid NOT NULL REFERENCES public.posts(id) ON DELETE CASCADE,
  version_number integer NOT NULL CHECK (version_number >= 1),
  body text NOT NULL DEFAULT '',
  title text NULL,
  flair text NULL,
  flair_id uuid NULL,
  flair_color text NULL,
  flair_text_color text NULL,
  sound_title text NULL,
  media_json jsonb NOT NULL DEFAULT '[]'::jsonb,
  edited_by uuid NULL REFERENCES public.profiles(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (post_id, version_number)
);

CREATE INDEX IF NOT EXISTS idx_post_edit_history_post_ver
  ON public.post_edit_history (post_id, version_number DESC);

CREATE INDEX IF NOT EXISTS idx_post_edit_history_edited_by
  ON public.post_edit_history (edited_by)
  WHERE edited_by IS NOT NULL;

CREATE TABLE IF NOT EXISTS public.comment_edit_history (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  comment_id uuid NOT NULL REFERENCES public.post_comments(id) ON DELETE CASCADE,
  post_id uuid NOT NULL REFERENCES public.posts(id) ON DELETE CASCADE,
  version_number integer NOT NULL CHECK (version_number >= 1),
  body text NOT NULL DEFAULT '',
  media_url text NULL,
  edited_by uuid NULL REFERENCES public.profiles(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (comment_id, version_number)
);

CREATE INDEX IF NOT EXISTS idx_comment_edit_history_comment_ver
  ON public.comment_edit_history (comment_id, version_number DESC);

CREATE INDEX IF NOT EXISTS idx_comment_edit_history_post_id
  ON public.comment_edit_history (post_id);

CREATE INDEX IF NOT EXISTS idx_comment_edit_history_edited_by
  ON public.comment_edit_history (edited_by)
  WHERE edited_by IS NOT NULL;

ALTER TABLE public.post_edit_history ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.comment_edit_history ENABLE ROW LEVEL SECURITY;

REVOKE INSERT, UPDATE, DELETE ON public.post_edit_history FROM anon, authenticated;
REVOKE INSERT, UPDATE, DELETE ON public.comment_edit_history FROM anon, authenticated;
GRANT SELECT ON public.post_edit_history TO anon, authenticated;
GRANT SELECT ON public.comment_edit_history TO anon, authenticated;

DROP POLICY IF EXISTS post_edit_history_public_read ON public.post_edit_history;
CREATE POLICY post_edit_history_public_read
  ON public.post_edit_history
  FOR SELECT
  TO anon, authenticated
  USING (
    EXISTS (
      SELECT 1
        FROM public.posts p
       WHERE p.id = post_edit_history.post_id
         AND p.deleted_at IS NULL
         AND p.status = 'published'
         AND (p.scheduled_for IS NULL OR p.scheduled_for <= now())
    )
  );

DROP POLICY IF EXISTS comment_edit_history_public_read ON public.comment_edit_history;
CREATE POLICY comment_edit_history_public_read
  ON public.comment_edit_history
  FOR SELECT
  TO anon, authenticated
  USING (
    EXISTS (
      SELECT 1
        FROM public.post_comments c
        JOIN public.posts p ON p.id = c.post_id
       WHERE c.id = comment_edit_history.comment_id
         AND c.deleted_at IS NULL
         AND p.deleted_at IS NULL
         AND p.status = 'published'
         AND (p.scheduled_for IS NULL OR p.scheduled_for <= now())
    )
  );

-- Guard direct PostgREST content edits so free users cannot bypass edit_own_post / edit_own_comment
CREATE OR REPLACE FUNCTION private.trg_guard_direct_content_edit()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
BEGIN
  IF current_setting('app.kruz_allow_content_edit', true) = '1' THEN
    RETURN NEW;
  END IF;
  IF current_user IN ('postgres', 'supabase_admin', 'service_role') THEN
    RETURN NEW;
  END IF;
  IF TG_TABLE_NAME = 'posts' THEN
    IF NEW.deleted_at IS NOT NULL OR coalesce(OLD.status, 'published') = 'scheduled' THEN
      RETURN NEW;
    END IF;
    IF NEW.body IS DISTINCT FROM OLD.body
       OR NEW.title IS DISTINCT FROM OLD.title
       OR NEW.media_json IS DISTINCT FROM OLD.media_json
       OR NEW.sound_title IS DISTINCT FROM OLD.sound_title THEN
      RAISE EXCEPTION 'Use edit_own_post to edit published posts';
    END IF;
  ELSIF TG_TABLE_NAME = 'post_comments' THEN
    IF NEW.deleted_at IS NOT NULL THEN
      RETURN NEW;
    END IF;
    IF NEW.body IS DISTINCT FROM OLD.body
       OR NEW.media_url IS DISTINCT FROM OLD.media_url THEN
      RAISE EXCEPTION 'Use edit_own_comment to edit comments and replies';
    END IF;
  END IF;
  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_posts_guard_direct_edit ON public.posts;
CREATE TRIGGER trg_posts_guard_direct_edit
  BEFORE UPDATE ON public.posts
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_guard_direct_content_edit();

DROP TRIGGER IF EXISTS trg_post_comments_guard_direct_edit ON public.post_comments;
CREATE TRIGGER trg_post_comments_guard_direct_edit
  BEFORE UPDATE ON public.post_comments
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_guard_direct_content_edit();

-- Drop old overloads to avoid PostgREST overload ambiguity
DROP FUNCTION IF EXISTS public.edit_own_post(uuid, text, text);
DROP FUNCTION IF EXISTS public.edit_own_comment(uuid, text);

-- Expanded edit_own_post: Premium+ (account_tier <> 'free'), text + title + media + flair + sound + X-style version snapshot + mention alerts
CREATE OR REPLACE FUNCTION public.edit_own_post(
  p_post_id uuid,
  p_body text DEFAULT NULL,
  p_title text DEFAULT NULL,
  p_media_json jsonb DEFAULT NULL,
  p_flair text DEFAULT NULL,
  p_flair_id uuid DEFAULT NULL,
  p_sound_title text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_account_tier text;
  v_post public.posts%ROWTYPE;
  v_updated public.posts%ROWTYPE;
  v_is_scheduled boolean;
  v_next_body text;
  v_next_title text;
  v_next_media jsonb;
  v_next_flair text;
  v_next_flair_id uuid;
  v_next_flair_color text;
  v_next_flair_text_color text;
  v_next_sound text;
  v_flair_row record;
  v_new_ver integer;
  v_old_mentions text[];
  v_mention record;
  v_actor_name text;
  v_tab text;
  v_max_edits constant integer := 10;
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
    RAISE EXCEPTION 'You can only edit your own posts';
  END IF;

  v_is_scheduled := (
    coalesce(v_post.status, 'published') = 'scheduled'
    OR (v_post.status IS NULL AND v_post.scheduled_for IS NOT NULL AND v_post.scheduled_for > now())
  );

  IF NOT v_is_scheduled THEN
    SELECT coalesce(account_tier, 'free'), coalesce(nullif(display_name, ''), handle, 'Someone')
      INTO v_account_tier, v_actor_name
      FROM public.profiles
     WHERE id = v_uid;

    IF coalesce(v_account_tier, 'free') = 'free' THEN
      RAISE EXCEPTION 'Editing posts is available on Kruz Premium and above';
    END IF;

    IF coalesce(v_post.edit_count, 0) >= v_max_edits THEN
      RAISE EXCEPTION 'Maximum edit limit reached for this post';
    END IF;
  END IF;

  v_next_body := CASE
    WHEN p_body IS NOT NULL THEN left(btrim(p_body), 2000)
    ELSE coalesce(v_post.body, '')
  END;

  v_next_title := CASE
    WHEN p_title IS NOT NULL THEN NULLIF(left(btrim(p_title), 240), '')
    ELSE v_post.title
  END;

  IF p_media_json IS NOT NULL THEN
    IF jsonb_typeof(p_media_json) <> 'array' THEN
      RAISE EXCEPTION 'Media must be a JSON array';
    END IF;
    IF jsonb_array_length(p_media_json) > 4 THEN
      RAISE EXCEPTION 'You can attach up to 4 media items';
    END IF;
    v_next_media := p_media_json;
  ELSE
    v_next_media := coalesce(v_post.media_json, '[]'::jsonb);
  END IF;

  v_next_flair := v_post.flair;
  v_next_flair_id := v_post.flair_id;
  v_next_flair_color := v_post.flair_color;
  v_next_flair_text_color := v_post.flair_text_color;

  IF p_flair_id IS NOT NULL THEN
    SELECT id, name, bg_color, text_color
      INTO v_flair_row
      FROM public.community_flairs
     WHERE id = p_flair_id
       AND lower(community_slug) = lower(coalesce(v_post.community_slug, ''))
     LIMIT 1;
    IF FOUND THEN
      v_next_flair_id := v_flair_row.id;
      v_next_flair := v_flair_row.name;
      v_next_flair_color := v_flair_row.bg_color;
      v_next_flair_text_color := v_flair_row.text_color;
    END IF;
  ELSIF p_flair IS NOT NULL THEN
    v_next_flair := NULLIF(left(btrim(p_flair), 64), '');
    IF v_next_flair IS NULL THEN
      v_next_flair_id := NULL;
      v_next_flair_color := NULL;
      v_next_flair_text_color := NULL;
    END IF;
  END IF;

  v_next_sound := CASE
    WHEN p_sound_title IS NOT NULL THEN NULLIF(left(btrim(p_sound_title), 120), '')
    ELSE v_post.sound_title
  END;

  IF v_post.kind = 'reel' THEN
    IF jsonb_array_length(v_next_media) = 0 AND v_next_body = '' THEN
      RAISE EXCEPTION 'Reel needs a video or caption';
    END IF;
  ELSE
    IF v_next_body = '' AND coalesce(v_next_title, '') = '' AND jsonb_array_length(v_next_media) = 0 THEN
      RAISE EXCEPTION 'Post cannot be empty';
    END IF;
  END IF;

  IF v_next_body = coalesce(v_post.body, '')
     AND v_next_title IS NOT DISTINCT FROM v_post.title
     AND v_next_media = coalesce(v_post.media_json, '[]'::jsonb)
     AND v_next_flair IS NOT DISTINCT FROM v_post.flair
     AND v_next_flair_id IS NOT DISTINCT FROM v_post.flair_id
     AND v_next_sound IS NOT DISTINCT FROM v_post.sound_title THEN
    RETURN jsonb_build_object(
      'ok', true,
      'unchanged', true,
      'id', v_post.id,
      'kind', v_post.kind,
      'body', v_post.body,
      'title', v_post.title,
      'media_json', v_post.media_json,
      'flair', v_post.flair,
      'flair_id', v_post.flair_id,
      'flair_color', v_post.flair_color,
      'flair_text_color', v_post.flair_text_color,
      'sound_title', v_post.sound_title,
      'edited_at', v_post.edited_at,
      'edit_count', coalesce(v_post.edit_count, 0),
      'edits_remaining', greatest(0, v_max_edits - coalesce(v_post.edit_count, 0))
    );
  END IF;

  IF NOT v_is_scheduled THEN
    v_new_ver := coalesce(v_post.edit_count, 0) + 1;
    INSERT INTO public.post_edit_history (
      post_id, version_number, body, title, flair, flair_id, flair_color, flair_text_color,
      sound_title, media_json, edited_by, created_at
    )
    VALUES (
      v_post.id,
      v_new_ver,
      coalesce(v_post.body, ''),
      v_post.title,
      v_post.flair,
      v_post.flair_id,
      v_post.flair_color,
      v_post.flair_text_color,
      v_post.sound_title,
      coalesce(v_post.media_json, '[]'::jsonb),
      v_uid,
      coalesce(v_post.edited_at, v_post.published_at, v_post.created_at)
    )
    ON CONFLICT (post_id, version_number) DO NOTHING;
  END IF;

  PERFORM set_config('app.kruz_allow_content_edit', '1', true);
  UPDATE public.posts
     SET body = v_next_body,
         title = v_next_title,
         media_json = v_next_media,
         flair = v_next_flair,
         flair_id = v_next_flair_id,
         flair_color = v_next_flair_color,
         flair_text_color = v_next_flair_text_color,
         sound_title = v_next_sound,
         edited_at = CASE WHEN v_is_scheduled THEN edited_at ELSE now() END,
         edit_count = CASE WHEN v_is_scheduled THEN edit_count ELSE coalesce(edit_count, 0) + 1 END
   WHERE id = p_post_id
  RETURNING * INTO v_updated;
  PERFORM set_config('app.kruz_allow_content_edit', '0', true);

  -- Notify newly added @mentions on published posts
  IF NOT v_is_scheduled AND NOT coalesce(v_updated.anonymous_mask, false) THEN
    SELECT coalesce(array_agg(DISTINCT lower(m[1])), ARRAY[]::text[])
      INTO v_old_mentions
      FROM regexp_matches(coalesce(v_post.body, '') || ' ' || coalesce(v_post.title, ''), '@([A-Za-z0-9_]{2,32})', 'g') m;

    v_tab := CASE WHEN v_updated.kind = 'squad' THEN 'squads' WHEN v_updated.kind = 'reel' THEN 'reels' ELSE 'pulse' END;

    FOR v_mention IN
      SELECT DISTINCT pr.id AS uid
        FROM regexp_matches(coalesce(v_updated.body, '') || ' ' || coalesce(v_updated.title, ''), '@([A-Za-z0-9_]{2,32})', 'g') m
        JOIN public.profiles pr ON lower(pr.handle) = lower(m[1])
       WHERE NOT (lower(m[1]) = ANY(v_old_mentions))
         AND pr.id <> v_uid
         AND NOT EXISTS (
           SELECT 1 FROM public.user_blocks ub
            WHERE (ub.blocker_id = v_uid AND ub.blocked_id = pr.id)
               OR (ub.blocker_id = pr.id AND ub.blocked_id = v_uid)
         )
       LIMIT 20
    LOOP
      PERFORM private.enqueue_kruz_notification(
        v_mention.uid,
        v_uid,
        'mention',
        coalesce(v_actor_name, 'Someone') || ' mentioned you',
        left(coalesce(nullif(v_updated.body, ''), v_updated.title, ''), 110),
        v_tab,
        v_updated.id,
        'kruz_social_v2',
        jsonb_strip_nulls(jsonb_build_object(
          'post_kind', v_updated.kind,
          'community_slug', NULLIF(v_updated.community_slug, ''),
          'edited', true
        ))
      );
    END LOOP;
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'id', v_updated.id,
    'kind', v_updated.kind,
    'body', v_updated.body,
    'title', v_updated.title,
    'media_json', v_updated.media_json,
    'flair', v_updated.flair,
    'flair_id', v_updated.flair_id,
    'flair_color', v_updated.flair_color,
    'flair_text_color', v_updated.flair_text_color,
    'sound_title', v_updated.sound_title,
    'edited_at', v_updated.edited_at,
    'edit_count', coalesce(v_updated.edit_count, 0),
    'edits_remaining', greatest(0, v_max_edits - coalesce(v_updated.edit_count, 0))
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.edit_own_post(uuid, text, text, jsonb, text, uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.edit_own_post(uuid, text, text, jsonb, text, uuid, text) TO authenticated, service_role;

-- Expanded edit_own_comment: fixes broken premium_tier -> account_tier, adds media edit/clear + version history + mention alerts
CREATE OR REPLACE FUNCTION public.edit_own_comment(
  p_comment_id uuid,
  p_body text DEFAULT NULL,
  p_media_url text DEFAULT NULL,
  p_clear_media boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_account_tier text;
  v_actor_name text;
  v_row public.post_comments%ROWTYPE;
  v_post_deleted timestamptz;
  v_post_kind text;
  v_next_body text;
  v_next_media text;
  v_new_ver integer;
  v_old_mentions text[];
  v_mention record;
  v_tab text;
  v_max_edits constant integer := 10;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT coalesce(account_tier, 'free'), coalesce(nullif(display_name, ''), handle, 'Someone')
    INTO v_account_tier, v_actor_name
    FROM public.profiles
   WHERE id = v_uid;

  IF coalesce(v_account_tier, 'free') = 'free' THEN
    RAISE EXCEPTION 'Editing comments and replies is available on Kruz Premium and above';
  END IF;

  SELECT * INTO v_row
    FROM public.post_comments
   WHERE id = p_comment_id;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Comment not found';
  END IF;
  IF v_row.deleted_at IS NOT NULL THEN
    RAISE EXCEPTION 'Comment was deleted';
  END IF;
  IF v_row.author_id <> v_uid THEN
    RAISE EXCEPTION 'You can only edit your own comments';
  END IF;

  SELECT deleted_at, kind
    INTO v_post_deleted, v_post_kind
    FROM public.posts
   WHERE id = v_row.post_id;
  IF v_post_deleted IS NOT NULL THEN
    RAISE EXCEPTION 'Parent post was deleted';
  END IF;

  IF coalesce(v_row.edit_count, 0) >= v_max_edits THEN
    RAISE EXCEPTION 'Maximum edit limit reached for this comment';
  END IF;

  v_next_body := CASE
    WHEN p_body IS NOT NULL THEN left(btrim(p_body), 1200)
    ELSE coalesce(v_row.body, '')
  END;

  v_next_media := CASE
    WHEN coalesce(p_clear_media, false) THEN NULL
    WHEN p_media_url IS NOT NULL THEN NULLIF(btrim(p_media_url), '')
    ELSE v_row.media_url
  END;

  IF v_next_body = '' AND v_next_media IS NULL THEN
    RAISE EXCEPTION 'Comment cannot be empty';
  END IF;

  IF v_next_body = coalesce(v_row.body, '') AND v_next_media IS NOT DISTINCT FROM v_row.media_url THEN
    RETURN jsonb_build_object(
      'ok', true,
      'unchanged', true,
      'id', v_row.id,
      'post_id', v_row.post_id,
      'body', v_row.body,
      'media_url', v_row.media_url,
      'edited_at', v_row.edited_at,
      'edit_count', coalesce(v_row.edit_count, 0),
      'edits_remaining', greatest(0, v_max_edits - coalesce(v_row.edit_count, 0))
    );
  END IF;

  v_new_ver := coalesce(v_row.edit_count, 0) + 1;
  INSERT INTO public.comment_edit_history (
    comment_id, post_id, version_number, body, media_url, edited_by, created_at
  )
  VALUES (
    v_row.id,
    v_row.post_id,
    v_new_ver,
    coalesce(v_row.body, ''),
    v_row.media_url,
    v_uid,
    coalesce(v_row.edited_at, v_row.created_at)
  )
  ON CONFLICT (comment_id, version_number) DO NOTHING;

  SELECT coalesce(array_agg(DISTINCT lower(m[1])), ARRAY[]::text[])
    INTO v_old_mentions
    FROM regexp_matches(coalesce(v_row.body, ''), '@([A-Za-z0-9_]{2,32})', 'g') m;

  PERFORM set_config('app.kruz_allow_content_edit', '1', true);
  UPDATE public.post_comments
     SET body = v_next_body,
         media_url = v_next_media,
         edited_at = now(),
         edit_count = coalesce(edit_count, 0) + 1
   WHERE id = p_comment_id
  RETURNING * INTO v_row;
  PERFORM set_config('app.kruz_allow_content_edit', '0', true);

  IF NOT coalesce(v_row.anonymous_mask, false) THEN
    v_tab := CASE WHEN v_post_kind = 'squad' THEN 'squads' WHEN v_post_kind = 'reel' THEN 'reels' ELSE 'pulse' END;
    FOR v_mention IN
      SELECT DISTINCT pr.id AS uid
        FROM regexp_matches(coalesce(v_row.body, ''), '@([A-Za-z0-9_]{2,32})', 'g') m
        JOIN public.profiles pr ON lower(pr.handle) = lower(m[1])
       WHERE NOT (lower(m[1]) = ANY(v_old_mentions))
         AND pr.id <> v_uid
         AND NOT EXISTS (
           SELECT 1 FROM public.user_blocks ub
            WHERE (ub.blocker_id = v_uid AND ub.blocked_id = pr.id)
               OR (ub.blocker_id = pr.id AND ub.blocked_id = v_uid)
         )
       LIMIT 15
    LOOP
      PERFORM private.enqueue_kruz_notification(
        v_mention.uid,
        v_uid,
        'mention',
        coalesce(v_actor_name, 'Someone') || ' mentioned you',
        left(coalesce(v_row.body, ''), 110),
        v_tab,
        v_row.post_id,
        'kruz_social_v2',
        jsonb_strip_nulls(jsonb_build_object(
          'comment_id', v_row.id,
          'post_id', v_row.post_id,
          'post_kind', v_post_kind,
          'edited', true
        ))
      );
    END LOOP;
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'id', v_row.id,
    'post_id', v_row.post_id,
    'body', v_row.body,
    'media_url', v_row.media_url,
    'edited_at', v_row.edited_at,
    'edit_count', coalesce(v_row.edit_count, 0),
    'edits_remaining', greatest(0, v_max_edits - coalesce(v_row.edit_count, 0))
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.edit_own_comment(uuid, text, text, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.edit_own_comment(uuid, text, text, boolean) TO authenticated, service_role;

-- X-style public Version History RPCs
CREATE OR REPLACE FUNCTION public.get_post_edit_history(p_post_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_post public.posts%ROWTYPE;
  v_hist jsonb;
  v_versions jsonb;
  v_latest jsonb;
BEGIN
  SELECT * INTO v_post
    FROM public.posts
   WHERE id = p_post_id;

  IF NOT FOUND OR v_post.deleted_at IS NOT NULL OR coalesce(v_post.status, 'published') <> 'published' THEN
    RETURN jsonb_build_object('ok', false, 'code', 'POST_UNAVAILABLE', 'versions', '[]'::jsonb);
  END IF;

  v_latest := jsonb_build_object(
    'version_number', coalesce(v_post.edit_count, 0) + 1,
    'body', coalesce(v_post.body, ''),
    'title', v_post.title,
    'flair', v_post.flair,
    'flair_color', v_post.flair_color,
    'flair_text_color', v_post.flair_text_color,
    'sound_title', v_post.sound_title,
    'media_json', coalesce(v_post.media_json, '[]'::jsonb),
    'created_at', coalesce(v_post.edited_at, v_post.published_at, v_post.created_at),
    'is_latest', true,
    'is_original', (coalesce(v_post.edit_count, 0) = 0)
  );

  SELECT coalesce(jsonb_agg(
    jsonb_build_object(
      'version_number', h.version_number,
      'body', h.body,
      'title', h.title,
      'flair', h.flair,
      'flair_color', h.flair_color,
      'flair_text_color', h.flair_text_color,
      'sound_title', h.sound_title,
      'media_json', coalesce(h.media_json, '[]'::jsonb),
      'created_at', h.created_at,
      'is_latest', false,
      'is_original', (h.version_number = 1)
    ) ORDER BY h.version_number DESC
  ), '[]'::jsonb)
    INTO v_hist
    FROM public.post_edit_history h
   WHERE h.post_id = p_post_id;

  v_versions := jsonb_build_array(v_latest) || v_hist;

  RETURN jsonb_build_object(
    'ok', true,
    'post_id', v_post.id,
    'kind', v_post.kind,
    'edit_count', coalesce(v_post.edit_count, 0),
    'edited_at', v_post.edited_at,
    'created_at', coalesce(v_post.published_at, v_post.created_at),
    'versions', v_versions
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.get_post_edit_history(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.get_post_edit_history(uuid) TO anon, authenticated, service_role;

CREATE OR REPLACE FUNCTION public.get_comment_edit_history(p_comment_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_row public.post_comments%ROWTYPE;
  v_post_deleted timestamptz;
  v_hist jsonb;
  v_versions jsonb;
  v_latest jsonb;
BEGIN
  SELECT * INTO v_row
    FROM public.post_comments
   WHERE id = p_comment_id;

  IF NOT FOUND OR v_row.deleted_at IS NOT NULL THEN
    RETURN jsonb_build_object('ok', false, 'code', 'COMMENT_UNAVAILABLE', 'versions', '[]'::jsonb);
  END IF;

  SELECT deleted_at INTO v_post_deleted FROM public.posts WHERE id = v_row.post_id;
  IF v_post_deleted IS NOT NULL THEN
    RETURN jsonb_build_object('ok', false, 'code', 'POST_UNAVAILABLE', 'versions', '[]'::jsonb);
  END IF;

  v_latest := jsonb_build_object(
    'version_number', coalesce(v_row.edit_count, 0) + 1,
    'body', coalesce(v_row.body, ''),
    'media_url', v_row.media_url,
    'created_at', coalesce(v_row.edited_at, v_row.created_at),
    'is_latest', true,
    'is_original', (coalesce(v_row.edit_count, 0) = 0)
  );

  SELECT coalesce(jsonb_agg(
    jsonb_build_object(
      'version_number', h.version_number,
      'body', h.body,
      'media_url', h.media_url,
      'created_at', h.created_at,
      'is_latest', false,
      'is_original', (h.version_number = 1)
    ) ORDER BY h.version_number DESC
  ), '[]'::jsonb)
    INTO v_hist
    FROM public.comment_edit_history h
   WHERE h.comment_id = p_comment_id;

  v_versions := jsonb_build_array(v_latest) || v_hist;

  RETURN jsonb_build_object(
    'ok', true,
    'comment_id', v_row.id,
    'post_id', v_row.post_id,
    'edit_count', coalesce(v_row.edit_count, 0),
    'edited_at', v_row.edited_at,
    'created_at', v_row.created_at,
    'versions', v_versions
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.get_comment_edit_history(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.get_comment_edit_history(uuid) TO anon, authenticated, service_role;

-- Privacy-safe deletion: purge edit history rows when deleting a post or comment
CREATE OR REPLACE FUNCTION public.delete_own_post(p_post_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private', 'pg_temp'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_author uuid;
  v_already_deleted timestamptz;
  v_reason text;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT author_id, deleted_at
    INTO v_author, v_already_deleted
    FROM public.posts
   WHERE id = p_post_id;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', true, 'deleted', false, 'id', p_post_id);
  END IF;

  IF v_author <> v_uid AND NOT private.is_kruz_admin() THEN
    RAISE EXCEPTION 'You can only delete your own posts';
  END IF;

  IF v_already_deleted IS NOT NULL THEN
    DELETE FROM public.post_edit_history WHERE post_id = p_post_id;
    RETURN jsonb_build_object('ok', true, 'deleted', true, 'id', p_post_id, 'already_deleted', true);
  END IF;

  v_reason := CASE WHEN v_author = v_uid THEN 'author' ELSE 'moderator' END;

  PERFORM set_config('app.kruz_allow_content_edit', '1', true);
  UPDATE public.posts
     SET body = '',
         title = NULL,
         media_json = '[]'::jsonb,
         poll_json = NULL,
         flair = NULL,
         topic = NULL,
         sound_title = NULL,
         duration_sec = 0,
         subscriber_only = false,
         space_id = NULL,
         likes_count = 0,
         reposts_count = 0,
         bookmarks_count = 0,
         upvotes_count = 0,
         downvotes_count = 0,
         edit_count = 0,
         deleted_at = now(),
         deleted_reason = v_reason
   WHERE id = p_post_id;
  PERFORM set_config('app.kruz_allow_content_edit', '0', true);

  DELETE FROM public.post_edit_history WHERE post_id = p_post_id;
  DELETE FROM public.post_engagements WHERE post_id = p_post_id;
  DELETE FROM public.squad_votes WHERE post_id = p_post_id;
  DELETE FROM public.poll_votes WHERE post_id = p_post_id;
  UPDATE public.profiles SET pinned_post_id = NULL WHERE id = v_author AND pinned_post_id = p_post_id;

  RETURN jsonb_build_object(
    'ok', true,
    'deleted', true,
    'id', p_post_id,
    'deleted_reason', v_reason
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.delete_own_comment(p_comment_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_row record;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  SELECT * INTO v_row FROM public.post_comments WHERE id = p_comment_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'Comment not found'; END IF;
  IF v_row.author_id <> v_uid THEN RAISE EXCEPTION 'You can only delete your own comments'; END IF;

  DELETE FROM public.comment_edit_history WHERE comment_id = p_comment_id;
  DELETE FROM public.post_comments WHERE id = p_comment_id;
  RETURN jsonb_build_object('ok', true, 'id', p_comment_id);
END;
$function$;

-- ═════════════════════════════════════════════════════════════════════════════
-- 2. ORGANIZATION AFFILIATES SYNC & PROFILE LISTING FIX
-- ═════════════════════════════════════════════════════════════════════════════
ALTER TABLE public.organization_affiliations
  DROP CONSTRAINT IF EXISTS organization_affiliations_status_check;

ALTER TABLE public.organization_affiliations
  ADD CONSTRAINT organization_affiliations_status_check
  CHECK (status = ANY (ARRAY['pending'::text, 'accepted'::text, 'verified'::text, 'revoked'::text]));

-- Backfill existing profiles.affiliated_org into public.organization_affiliations
INSERT INTO public.organization_affiliations (org_id, member_id, org_name, org_monogram, status)
SELECT
  o.id,
  m.id,
  coalesce(nullif(o.display_name, ''), o.handle),
  upper(left(coalesce(nullif(o.display_name, ''), o.handle), 2)),
  'accepted'
FROM public.profiles m
JOIN public.profiles o
  ON o.id <> m.id
 AND coalesce(o.account_tier, 'free') IN ('org_starter', 'org_growth', 'org_scale', 'org_custom')
 AND lower(btrim(coalesce(m.affiliated_org, ''))) IN (
   lower(coalesce(o.display_name, '')),
   lower(coalesce(o.handle, ''))
 )
WHERE coalesce(btrim(m.affiliated_org), '') <> ''
  AND coalesce(m.account_tier, 'free') <> 'free'
ON CONFLICT (org_id, member_id) DO UPDATE SET
  status = 'accepted',
  org_name = excluded.org_name;

-- Keep invite_org_affiliate / respond_org_affiliate_invite checking both 'accepted' and 'verified'
CREATE OR REPLACE FUNCTION public.list_org_affiliates()
RETURNS jsonb
LANGUAGE sql
SECURITY DEFINER
SET search_path TO ''
AS $function$
  WITH me_org AS (
    SELECT id, display_name, handle
      FROM public.profiles
     WHERE id = (SELECT auth.uid())
       AND coalesce(account_tier, 'free') IN ('org_starter', 'org_growth', 'org_scale', 'org_custom')
  ),
  combined AS (
    SELECT
      a.id::text AS id,
      a.member_id,
      p.handle,
      p.display_name,
      p.avatar_url,
      p.avatar_shape,
      coalesce(p.account_tier, 'free') AS account_tier,
      CASE WHEN a.status IN ('accepted', 'verified') THEN 'accepted' ELSE a.status END AS status,
      a.created_at,
      1 AS prio
    FROM public.organization_affiliations a
    JOIN public.profiles p ON p.id = a.member_id
    WHERE a.org_id = (SELECT auth.uid())
      AND a.status <> 'revoked'
    UNION ALL
    SELECT
      p.id::text AS id,
      p.id AS member_id,
      p.handle,
      p.display_name,
      p.avatar_url,
      p.avatar_shape,
      coalesce(p.account_tier, 'free') AS account_tier,
      'accepted'::text AS status,
      coalesce(p.updated_at, p.created_at, now()) AS created_at,
      2 AS prio
    FROM me_org o
    JOIN public.profiles p
      ON p.id <> o.id
     AND coalesce(p.account_tier, 'free') <> 'free'
     AND coalesce(btrim(p.affiliated_org), '') <> ''
     AND lower(btrim(p.affiliated_org)) IN (lower(coalesce(o.display_name, '')), lower(coalesce(o.handle, '')))
  ),
  dedup AS (
    SELECT DISTINCT ON (member_id) *
      FROM combined
     ORDER BY member_id, prio ASC, created_at DESC
  )
  SELECT coalesce(jsonb_agg(jsonb_build_object(
    'id', id,
    'member_id', member_id,
    'handle', handle,
    'display_name', display_name,
    'avatar_url', avatar_url,
    'avatar_shape', avatar_shape,
    'account_tier', account_tier,
    'status', status,
    'created_at', created_at
  ) ORDER BY created_at DESC), '[]'::jsonb)
  FROM dedup;
$function$;

REVOKE ALL ON FUNCTION public.list_org_affiliates() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.list_org_affiliates() TO authenticated, service_role;

-- Public profile Affiliates tab RPC: returns ALL active affiliates for any organization account
CREATE OR REPLACE FUNCTION public.list_profile_org_affiliates(p_org_handle text)
RETURNS jsonb
LANGUAGE sql
SECURITY DEFINER
SET search_path TO ''
AS $function$
  WITH target_org AS (
    SELECT id, display_name, handle, avatar_url
      FROM public.profiles
     WHERE lower(handle) = lower(btrim(regexp_replace(coalesce(p_org_handle, ''), '^@', '')))
       AND coalesce(account_tier, 'free') IN ('org_starter', 'org_growth', 'org_scale', 'org_custom')
     LIMIT 1
  ),
  combined AS (
    SELECT
      p.id,
      p.handle,
      coalesce(nullif(p.display_name, ''), p.handle) AS display_name,
      coalesce(p.bio, '') AS bio,
      coalesce(p.campus, 'ALL') AS campus,
      p.avatar_url,
      coalesce(p.avatar_shape, 'circle') AS avatar_shape,
      coalesce(p.account_tier, 'free') AS account_tier,
      (coalesce(p.account_tier, 'free') <> 'free') AS verified,
      coalesce(p.followers_count, 0) AS followers_count,
      coalesce(nullif(p.affiliated_org, ''), o.display_name, o.handle) AS affiliated_org,
      coalesce(nullif(p.affiliated_org_avatar_url, ''), o.avatar_url) AS affiliated_org_avatar_url,
      a.created_at AS sort_at
    FROM target_org o
    JOIN public.organization_affiliations a
      ON a.org_id = o.id
     AND a.status IN ('accepted', 'verified')
    JOIN public.profiles p
      ON p.id = a.member_id
     AND p.id <> o.id
     AND coalesce(p.account_tier, 'free') <> 'free'
    UNION ALL
    SELECT
      p.id,
      p.handle,
      coalesce(nullif(p.display_name, ''), p.handle) AS display_name,
      coalesce(p.bio, '') AS bio,
      coalesce(p.campus, 'ALL') AS campus,
      p.avatar_url,
      coalesce(p.avatar_shape, 'circle') AS avatar_shape,
      coalesce(p.account_tier, 'free') AS account_tier,
      (coalesce(p.account_tier, 'free') <> 'free') AS verified,
      coalesce(p.followers_count, 0) AS followers_count,
      coalesce(nullif(p.affiliated_org, ''), o.display_name, o.handle) AS affiliated_org,
      coalesce(nullif(p.affiliated_org_avatar_url, ''), o.avatar_url) AS affiliated_org_avatar_url,
      coalesce(p.updated_at, p.created_at, now()) AS sort_at
    FROM target_org o
    JOIN public.profiles p
      ON p.id <> o.id
     AND coalesce(p.account_tier, 'free') <> 'free'
     AND coalesce(btrim(p.affiliated_org), '') <> ''
     AND lower(btrim(p.affiliated_org)) IN (lower(coalesce(o.display_name, '')), lower(coalesce(o.handle, '')))
  ),
  dedup AS (
    SELECT DISTINCT ON (id) *
      FROM combined
     ORDER BY id, sort_at DESC
  )
  SELECT coalesce(jsonb_agg(jsonb_build_object(
    'id', id,
    'handle', handle,
    'display_name', display_name,
    'bio', bio,
    'campus', campus,
    'avatar_url', avatar_url,
    'avatar_shape', avatar_shape,
    'account_tier', account_tier,
    'verified', verified,
    'followers_count', followers_count,
    'affiliated_org', affiliated_org,
    'affiliated_org_avatar_url', affiliated_org_avatar_url
  ) ORDER BY lower(display_name) ASC, lower(handle) ASC), '[]'::jsonb)
  FROM dedup;
$function$;

REVOKE ALL ON FUNCTION public.list_profile_org_affiliates(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_profile_org_affiliates(text) TO anon, authenticated, service_role;

-- Case-insensitive remove_org_affiliate clearing both affiliated_org & affiliated_org_avatar_url
CREATE OR REPLACE FUNCTION public.remove_org_affiliate(p_handle text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_org_id uuid := (SELECT auth.uid());
  v_clean text := lower(btrim(regexp_replace(coalesce(p_handle, ''), '^@', '')));
  v_member_id uuid;
  v_org record;
BEGIN
  IF v_org_id IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  SELECT id, display_name, handle INTO v_org FROM public.profiles WHERE id = v_org_id;
  SELECT id INTO v_member_id FROM public.profiles WHERE lower(handle) = v_clean LIMIT 1;
  IF v_member_id IS NULL THEN RAISE EXCEPTION 'User not found'; END IF;

  DELETE FROM public.organization_affiliations
   WHERE org_id = v_org_id AND member_id = v_member_id;

  PERFORM set_config('app.kruz_trusted_profile_write', '1', true);
  UPDATE public.profiles
     SET affiliated_org = NULL,
         affiliated_org_avatar_url = NULL
   WHERE id = v_member_id
     AND lower(btrim(coalesce(affiliated_org, ''))) IN (
       lower(coalesce(v_org.display_name, '')),
       lower(coalesce(v_org.handle, ''))
     );
  PERFORM set_config('app.kruz_trusted_profile_write', '0', true);

  RETURN jsonb_build_object('ok', true, 'handle', v_clean);
END;
$function$;

REVOKE ALL ON FUNCTION public.remove_org_affiliate(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.remove_org_affiliate(text) TO authenticated, service_role;

-- Auto-sync organization_affiliations whenever profiles.affiliated_org is updated
CREATE OR REPLACE FUNCTION private.trg_sync_profile_affiliation()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_org record;
BEGIN
  IF NEW.affiliated_org IS NOT DISTINCT FROM OLD.affiliated_org THEN
    RETURN NEW;
  END IF;

  IF coalesce(btrim(NEW.affiliated_org), '') = '' OR coalesce(NEW.account_tier, 'free') = 'free' THEN
    DELETE FROM public.organization_affiliations
     WHERE member_id = NEW.id AND status IN ('accepted', 'verified');
    RETURN NEW;
  END IF;

  SELECT id, display_name, handle
    INTO v_org
    FROM public.profiles
   WHERE id <> NEW.id
     AND coalesce(account_tier, 'free') IN ('org_starter', 'org_growth', 'org_scale', 'org_custom')
     AND lower(btrim(NEW.affiliated_org)) IN (lower(coalesce(display_name, '')), lower(coalesce(handle, '')))
   LIMIT 1;

  IF FOUND THEN
    DELETE FROM public.organization_affiliations
     WHERE member_id = NEW.id
       AND org_id <> v_org.id
       AND status IN ('accepted', 'verified');

    INSERT INTO public.organization_affiliations (org_id, member_id, org_name, org_monogram, status)
    VALUES (
      v_org.id,
      NEW.id,
      coalesce(nullif(v_org.display_name, ''), v_org.handle),
      upper(left(coalesce(nullif(v_org.display_name, ''), v_org.handle), 2)),
      'accepted'
    )
    ON CONFLICT (org_id, member_id) DO UPDATE SET
      status = 'accepted',
      org_name = excluded.org_name;
  END IF;

  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_profiles_sync_affiliation_rows ON public.profiles;
CREATE TRIGGER trg_profiles_sync_affiliation_rows
  AFTER UPDATE OF affiliated_org ON public.profiles
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_sync_profile_affiliation();

-- ═════════════════════════════════════════════════════════════════════════════
-- 3. INSTANT LOGIN SECURITY ALERTS & ACTIVE DEVICE SESSIONS (X & GOOGLE STYLE)
-- ═════════════════════════════════════════════════════════════════════════════
CREATE TABLE IF NOT EXISTS public.user_device_sessions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  device_key text NOT NULL,
  auth_session_id uuid NULL,
  platform text NOT NULL DEFAULT 'unknown' CHECK (platform IN ('android', 'ios', 'web', 'desktop', 'unknown')),
  device_name text NOT NULL DEFAULT 'Unknown device',
  os_name text NOT NULL DEFAULT '',
  os_version text NOT NULL DEFAULT '',
  browser_or_app text NOT NULL DEFAULT '',
  app_version text NOT NULL DEFAULT '',
  ip_address text NULL,
  location_label text NULL,
  user_agent text NULL,
  status text NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'revoked')),
  verified_by_user boolean NOT NULL DEFAULT false,
  verified_at timestamptz NULL,
  login_count integer NOT NULL DEFAULT 1,
  created_at timestamptz NOT NULL DEFAULT now(),
  last_active_at timestamptz NOT NULL DEFAULT now(),
  revoked_at timestamptz NULL,
  revoked_reason text NULL,
  UNIQUE (user_id, device_key)
);

CREATE INDEX IF NOT EXISTS idx_user_device_sessions_user_status
  ON public.user_device_sessions (user_id, status, last_active_at DESC);

CREATE INDEX IF NOT EXISTS idx_user_device_sessions_auth_sid
  ON public.user_device_sessions (auth_session_id)
  WHERE auth_session_id IS NOT NULL;

ALTER TABLE public.user_device_sessions ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS user_device_sessions_read_own ON public.user_device_sessions;
CREATE POLICY user_device_sessions_read_own
  ON public.user_device_sessions
  FOR SELECT
  TO authenticated
  USING ((SELECT auth.uid()) = user_id);

REVOKE ALL ON public.user_device_sessions FROM anon;
REVOKE INSERT, UPDATE, DELETE ON public.user_device_sessions FROM authenticated;
GRANT SELECT ON public.user_device_sessions TO authenticated;

DO $$
BEGIN
  ALTER PUBLICATION supabase_realtime ADD TABLE public.user_device_sessions;
EXCEPTION
  WHEN duplicate_object THEN NULL;
  WHEN undefined_object THEN NULL;
END $$;

-- Update private.enqueue_kruz_notification so login_alert ALWAYS bypasses mute preferences and ALWAYS pushes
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
  v_is_security_alert boolean := (lower(coalesce(p_kind, '')) = 'login_alert');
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

  IF NOT v_is_security_alert THEN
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

  v_push_enabled := v_is_security_alert OR (
    coalesce((v_prefs ->> 'push_enabled')::boolean, true)
    AND (NOT v_has_np OR coalesce(v_np.push_enabled, true))
  );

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

-- Register/heartbeat device session + fire instant security login alert when p_is_new_login = true
CREATE OR REPLACE FUNCTION public.register_login_session(
  p_device_key text,
  p_platform text,
  p_device_name text,
  p_os_name text DEFAULT '',
  p_os_version text DEFAULT '',
  p_browser_or_app text DEFAULT '',
  p_app_version text DEFAULT '',
  p_ip_address text DEFAULT NULL,
  p_location_label text DEFAULT NULL,
  p_user_agent text DEFAULT NULL,
  p_is_new_login boolean DEFAULT true
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private', 'pg_temp'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean_key text := left(btrim(coalesce(p_device_key, '')), 128);
  v_platform text := lower(btrim(coalesce(p_platform, 'unknown')));
  v_device_name text := left(coalesce(nullif(btrim(p_device_name), ''), 'Unknown device'), 120);
  v_os_name text := left(btrim(coalesce(p_os_name, '')), 60);
  v_os_ver text := left(btrim(coalesce(p_os_version, '')), 40);
  v_browser text := left(btrim(coalesce(p_browser_or_app, '')), 80);
  v_app_ver text := left(btrim(coalesce(p_app_version, '')), 40);
  v_ip text := NULLIF(left(btrim(coalesce(p_ip_address, '')), 64), '');
  v_loc text := NULLIF(left(btrim(coalesce(p_location_label, '')), 120), '');
  v_ua text := NULLIF(left(btrim(coalesce(p_user_agent, '')), 360), '');
  v_auth_sid_raw text := '';
  v_auth_sid uuid := NULL;
  v_row public.user_device_sessions%ROWTYPE;
  v_os_label text;
  v_summary text;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required');
  END IF;
  IF v_clean_key = '' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Missing device key');
  END IF;
  IF v_platform NOT IN ('android', 'ios', 'web', 'desktop', 'unknown') THEN
    v_platform := 'unknown';
  END IF;

  BEGIN
    v_auth_sid_raw := coalesce((SELECT auth.jwt()) ->> 'session_id', '');
    IF v_auth_sid_raw ~ '^[0-9a-fA-F-]{36}$' THEN
      v_auth_sid := v_auth_sid_raw::uuid;
    END IF;
  EXCEPTION WHEN OTHERS THEN
    v_auth_sid := NULL;
  END;

  INSERT INTO public.user_device_sessions (
    user_id, device_key, auth_session_id, platform, device_name,
    os_name, os_version, browser_or_app, app_version, ip_address,
    location_label, user_agent, status, verified_by_user, verified_at,
    login_count, last_active_at, revoked_at, revoked_reason
  )
  VALUES (
    v_uid, v_clean_key, v_auth_sid, v_platform, v_device_name,
    v_os_name, v_os_ver, v_browser, v_app_ver, v_ip,
    v_loc, v_ua, 'active', false, NULL,
    1, now(), NULL, NULL
  )
  ON CONFLICT (user_id, device_key) DO UPDATE SET
    auth_session_id = coalesce(EXCLUDED.auth_session_id, public.user_device_sessions.auth_session_id),
    platform = EXCLUDED.platform,
    device_name = EXCLUDED.device_name,
    os_name = CASE WHEN EXCLUDED.os_name <> '' THEN EXCLUDED.os_name ELSE public.user_device_sessions.os_name END,
    os_version = CASE WHEN EXCLUDED.os_version <> '' THEN EXCLUDED.os_version ELSE public.user_device_sessions.os_version END,
    browser_or_app = CASE WHEN EXCLUDED.browser_or_app <> '' THEN EXCLUDED.browser_or_app ELSE public.user_device_sessions.browser_or_app END,
    app_version = CASE WHEN EXCLUDED.app_version <> '' THEN EXCLUDED.app_version ELSE public.user_device_sessions.app_version END,
    ip_address = coalesce(EXCLUDED.ip_address, public.user_device_sessions.ip_address),
    location_label = coalesce(EXCLUDED.location_label, public.user_device_sessions.location_label),
    user_agent = coalesce(EXCLUDED.user_agent, public.user_device_sessions.user_agent),
    status = 'active',
    revoked_at = NULL,
    revoked_reason = NULL,
    verified_by_user = CASE WHEN p_is_new_login THEN false ELSE public.user_device_sessions.verified_by_user END,
    verified_at = CASE WHEN p_is_new_login THEN NULL ELSE public.user_device_sessions.verified_at END,
    login_count = CASE WHEN p_is_new_login THEN public.user_device_sessions.login_count + 1 ELSE public.user_device_sessions.login_count END,
    last_active_at = now()
  RETURNING * INTO v_row;

  IF coalesce(p_is_new_login, false) THEN
    v_os_label := btrim(v_row.os_name || ' ' || v_row.os_version);
    v_summary := v_row.device_name
      || CASE WHEN v_os_label <> '' THEN ' · ' || v_os_label ELSE '' END
      || CASE WHEN coalesce(v_row.location_label, '') <> '' THEN ' · ' || v_row.location_label ELSE '' END;

    PERFORM private.enqueue_kruz_notification(
      v_uid,
      NULL,
      'login_alert',
      'New login to your Kruz account',
      left(v_summary, 180),
      'settings',
      NULL,
      'kruz_social_v2',
      jsonb_strip_nulls(jsonb_build_object(
        'session_id', v_row.id,
        'device_key', v_row.device_key,
        'device_name', v_row.device_name,
        'platform', v_row.platform,
        'os_name', v_row.os_name,
        'os_version', v_row.os_version,
        'browser_or_app', v_row.browser_or_app,
        'app_version', v_row.app_version,
        'ip_address', v_row.ip_address,
        'location_label', v_row.location_label,
        'login_at', now(),
        'resolution', 'pending'
      ))
    );
  END IF;

  RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_row));
END;
$function$;

REVOKE ALL ON FUNCTION public.register_login_session(text, text, text, text, text, text, text, text, text, text, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.register_login_session(text, text, text, text, text, text, text, text, text, text, boolean) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.list_my_device_sessions(p_current_device_key text DEFAULT NULL)
RETURNS jsonb
LANGUAGE sql
SECURITY DEFINER
SET search_path TO ''
AS $function$
  WITH mine AS (
    SELECT
      id,
      device_key,
      platform,
      device_name,
      os_name,
      os_version,
      browser_or_app,
      app_version,
      ip_address,
      location_label,
      status,
      verified_by_user,
      verified_at,
      login_count,
      created_at,
      last_active_at,
      revoked_at,
      revoked_reason,
      (p_current_device_key IS NOT NULL AND device_key = p_current_device_key) AS is_current
    FROM public.user_device_sessions
    WHERE user_id = (SELECT auth.uid())
  )
  SELECT jsonb_build_object(
    'ok', true,
    'active', coalesce((
      SELECT jsonb_agg(to_jsonb(m) ORDER BY m.is_current DESC, m.last_active_at DESC)
        FROM mine m
       WHERE m.status = 'active'
    ), '[]'::jsonb),
    'recent_revoked', coalesce((
      SELECT jsonb_agg(to_jsonb(r) ORDER BY r.revoked_at DESC NULLS LAST)
        FROM (SELECT * FROM mine WHERE status = 'revoked' ORDER BY revoked_at DESC NULLS LAST LIMIT 10) r
    ), '[]'::jsonb)
  );
$function$;

REVOKE ALL ON FUNCTION public.list_my_device_sessions(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.list_my_device_sessions(text) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.check_my_device_session(p_device_key text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_row record;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'active', false, 'revoked', false);
  END IF;
  SELECT status, revoked_reason, revoked_at
    INTO v_row
    FROM public.user_device_sessions
   WHERE user_id = v_uid AND device_key = btrim(coalesce(p_device_key, ''))
   LIMIT 1;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', true, 'active', true, 'revoked', false);
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'active', (v_row.status = 'active'),
    'revoked', (v_row.status = 'revoked'),
    'revoked_reason', v_row.revoked_reason,
    'revoked_at', v_row.revoked_at
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.check_my_device_session(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.check_my_device_session(text) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.confirm_login_session(p_session_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required');
  END IF;

  UPDATE public.user_device_sessions
     SET verified_by_user = true,
         verified_at = now()
   WHERE id = p_session_id AND user_id = v_uid;

  UPDATE public.notifications
     SET read_at = coalesce(read_at, now()),
         metadata = coalesce(metadata, '{}'::jsonb) || jsonb_build_object('resolution', 'confirmed', 'resolved_at', now())
   WHERE user_id = v_uid
     AND kind = 'login_alert'
     AND metadata ->> 'session_id' = p_session_id::text;

  RETURN jsonb_build_object('ok', true, 'session_id', p_session_id, 'resolution', 'confirmed');
END;
$function$;

REVOKE ALL ON FUNCTION public.confirm_login_session(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.confirm_login_session(uuid) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.revoke_device_session(p_session_id uuid, p_reason text DEFAULT 'user_revoked')
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_auth_sid uuid;
  v_device_key text;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required');
  END IF;

  UPDATE public.user_device_sessions
     SET status = 'revoked',
         revoked_at = now(),
         revoked_reason = left(coalesce(nullif(btrim(p_reason), ''), 'user_revoked'), 80)
   WHERE id = p_session_id AND user_id = v_uid
  RETURNING auth_session_id, device_key INTO v_auth_sid, v_device_key;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Session not found');
  END IF;

  BEGIN
    IF v_auth_sid IS NOT NULL THEN
      DELETE FROM auth.sessions WHERE id = v_auth_sid AND user_id = v_uid;
    END IF;
  EXCEPTION WHEN insufficient_privilege THEN
    NULL;
  END;

  UPDATE public.notifications
     SET read_at = coalesce(read_at, now()),
         metadata = coalesce(metadata, '{}'::jsonb) || jsonb_build_object('resolution', 'revoked', 'resolved_at', now())
   WHERE user_id = v_uid
     AND kind = 'login_alert'
     AND metadata ->> 'session_id' = p_session_id::text;

  RETURN jsonb_build_object(
    'ok', true,
    'session_id', p_session_id,
    'device_key', v_device_key,
    'resolution', 'revoked'
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.revoke_device_session(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.revoke_device_session(uuid, text) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.revoke_all_other_device_sessions(
  p_keep_device_key text,
  p_include_current boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_keep text := btrim(coalesce(p_keep_device_key, ''));
  v_sids uuid[];
  v_ids text[];
  v_revoked_count integer := 0;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required');
  END IF;

  WITH updated AS (
    UPDATE public.user_device_sessions
       SET status = 'revoked',
           revoked_at = now(),
           revoked_reason = 'logout_all'
     WHERE user_id = v_uid
       AND status = 'active'
       AND (coalesce(p_include_current, false) OR device_key <> v_keep)
    RETURNING id, auth_session_id
  )
  SELECT
    count(*)::int,
    coalesce(array_agg(auth_session_id) FILTER (WHERE auth_session_id IS NOT NULL), ARRAY[]::uuid[]),
    coalesce(array_agg(id::text), ARRAY[]::text[])
    INTO v_revoked_count, v_sids, v_ids
    FROM updated;

  BEGIN
    IF array_length(v_sids, 1) > 0 THEN
      DELETE FROM auth.sessions WHERE user_id = v_uid AND id = ANY(v_sids);
    END IF;
  EXCEPTION WHEN insufficient_privilege THEN
    NULL;
  END;

  IF array_length(v_ids, 1) > 0 THEN
    UPDATE public.notifications
       SET read_at = coalesce(read_at, now()),
           metadata = coalesce(metadata, '{}'::jsonb) || jsonb_build_object('resolution', 'revoked', 'resolved_at', now())
     WHERE user_id = v_uid
       AND kind = 'login_alert'
       AND (metadata ->> 'session_id') = ANY(v_ids)
       AND coalesce(metadata ->> 'resolution', 'pending') = 'pending';
  END IF;

  RETURN jsonb_build_object('ok', true, 'revoked_count', v_revoked_count);
END;
$function$;

REVOKE ALL ON FUNCTION public.revoke_all_other_device_sessions(text, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.revoke_all_other_device_sessions(text, boolean) TO authenticated, service_role;
