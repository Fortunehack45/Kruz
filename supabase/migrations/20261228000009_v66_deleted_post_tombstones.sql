-- v66: X-style Deleted/Unavailable Post Tombstones + Global Follow-State Sync RPCs
-- 1. Soft-delete columns on public.posts & public.post_comments (privacy-safe scrubbing)
-- 2. delete_own_post() scrubs content/media and preserves tombstone stub for quotes/threads/notifications
-- 3. Structured POST_DELETED / POST_NOT_FOUND returns on toggle_post_engagement, set_squad_vote, toggle_poll_vote
-- 4. get_post_availability(uuid) for deep links, notifications, chat/story shares
-- 5. get_my_following_handles() & search_profiles_with_follow_state(text, int) for single-source-of-truth follow UI

BEGIN;

ALTER TABLE public.posts
  ADD COLUMN IF NOT EXISTS deleted_at timestamptz NULL,
  ADD COLUMN IF NOT EXISTS deleted_reason text NULL
    CHECK (deleted_reason IS NULL OR deleted_reason IN ('author', 'moderator', 'suspended', 'system'));

ALTER TABLE public.post_comments
  ADD COLUMN IF NOT EXISTS deleted_at timestamptz NULL,
  ADD COLUMN IF NOT EXISTS deleted_reason text NULL
    CHECK (deleted_reason IS NULL OR deleted_reason IN ('author', 'moderator', 'suspended', 'system'));

CREATE INDEX IF NOT EXISTS posts_active_created_idx
  ON public.posts (created_at DESC)
  WHERE deleted_at IS NULL;

CREATE INDEX IF NOT EXISTS post_comments_active_post_idx
  ON public.post_comments (post_id, created_at ASC)
  WHERE deleted_at IS NULL;

-- Privacy-safe soft delete: wipes all content & media, keeps tombstone stub for quotes/threads/notifications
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
    RETURN jsonb_build_object('ok', true, 'deleted', true, 'id', p_post_id, 'already_deleted', true);
  END IF;

  v_reason := CASE WHEN v_author = v_uid THEN 'author' ELSE 'moderator' END;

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
         deleted_at = now(),
         deleted_reason = v_reason
   WHERE id = p_post_id;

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

REVOKE ALL ON FUNCTION public.delete_own_post(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.delete_own_post(uuid) TO authenticated, service_role;

-- Hardened toggle_post_engagement: structured JSON instead of raw exceptions on deleted/missing posts
CREATE OR REPLACE FUNCTION public.toggle_post_engagement(
  p_post_id uuid,
  p_kind text,
  p_note text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_kind text := lower(btrim(coalesce(p_kind, '')));
  v_clean_note text := NULLIF(btrim(p_note), '');
  v_deleted_at timestamptz;
  v_deleted_reason text;
  v_active boolean;
  v_likes int := 0;
  v_reposts int := 0;
  v_bookmarks int := 0;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'code', 'AUTH_REQUIRED', 'message', 'Please sign in to continue.');
  END IF;
  IF v_kind NOT IN ('like', 'repost', 'bookmark', 'hide', 'skip') THEN
    RETURN jsonb_build_object('ok', false, 'code', 'INVALID_KIND', 'message', 'Unsupported action.');
  END IF;

  SELECT deleted_at, deleted_reason
    INTO v_deleted_at, v_deleted_reason
    FROM public.posts
   WHERE id = p_post_id;

  IF NOT FOUND THEN
    RETURN jsonb_build_object(
      'ok', false,
      'code', 'POST_NOT_FOUND',
      'message', 'This post is no longer available.'
    );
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

  IF v_kind = 'repost' AND p_note IS NOT NULL THEN
    INSERT INTO public.post_engagements (post_id, user_id, kind, note)
    VALUES (p_post_id, v_uid, v_kind, v_clean_note)
    ON CONFLICT (post_id, user_id, kind)
    DO UPDATE SET note = EXCLUDED.note;
    v_active := true;
  ELSIF EXISTS (
    SELECT 1 FROM public.post_engagements
    WHERE post_id = p_post_id AND user_id = v_uid AND kind = v_kind
  ) THEN
    DELETE FROM public.post_engagements
    WHERE post_id = p_post_id AND user_id = v_uid AND kind = v_kind;
    v_active := false;
  ELSE
    INSERT INTO public.post_engagements (post_id, user_id, kind, note)
    VALUES (p_post_id, v_uid, v_kind, CASE WHEN v_kind = 'repost' THEN v_clean_note ELSE NULL END)
    ON CONFLICT (post_id, user_id, kind) DO NOTHING;
    v_active := true;
  END IF;

  SELECT coalesce(likes_count, 0), coalesce(reposts_count, 0), coalesce(bookmarks_count, 0)
    INTO v_likes, v_reposts, v_bookmarks
    FROM public.posts
   WHERE id = p_post_id;

  RETURN jsonb_build_object(
    'ok', true,
    'active', v_active,
    'likes_count', v_likes,
    'reposts_count', v_reposts,
    'bookmarks_count', v_bookmarks
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.toggle_post_engagement(p_post_id uuid, p_kind text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
BEGIN
  RETURN public.toggle_post_engagement(p_post_id, p_kind, NULL::text);
END;
$function$;

REVOKE ALL ON FUNCTION public.toggle_post_engagement(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.toggle_post_engagement(uuid, text) TO authenticated, service_role;
REVOKE ALL ON FUNCTION public.toggle_post_engagement(uuid, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.toggle_post_engagement(uuid, text, text) TO authenticated, service_role;

-- Hardened set_squad_vote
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
  v_up int := 0;
  v_down int := 0;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'code', 'AUTH_REQUIRED', 'message', 'Please sign in to vote.');
  END IF;
  IF p_direction IS NULL OR p_direction NOT IN (-1, 0, 1) THEN
    RETURN jsonb_build_object('ok', false, 'code', 'INVALID_VOTE', 'message', 'Invalid vote direction.');
  END IF;

  SELECT deleted_at, deleted_reason
    INTO v_deleted_at, v_deleted_reason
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

  IF p_direction = 0 THEN
    DELETE FROM public.squad_votes WHERE post_id = p_post_id AND user_id = v_uid;
  ELSE
    INSERT INTO public.squad_votes (post_id, user_id, vote, updated_at)
    VALUES (p_post_id, v_uid, p_direction::smallint, now())
    ON CONFLICT (post_id, user_id)
    DO UPDATE SET vote = EXCLUDED.vote, updated_at = now();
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

REVOKE ALL ON FUNCTION public.set_squad_vote(uuid, integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.set_squad_vote(uuid, integer) TO authenticated, service_role;

-- Hardened toggle_poll_vote
CREATE OR REPLACE FUNCTION public.toggle_poll_vote(p_post_id uuid, p_option_id text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_deleted_at timestamptz;
  v_deleted_reason text;
  v_existing text;
  v_counts jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'code', 'AUTH_REQUIRED', 'message', 'Please sign in to vote.');
  END IF;

  SELECT deleted_at, deleted_reason
    INTO v_deleted_at, v_deleted_reason
    FROM public.posts
   WHERE id = p_post_id;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'code', 'POST_NOT_FOUND', 'message', 'This poll is no longer available.');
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

  SELECT option_id INTO v_existing
    FROM public.poll_votes
   WHERE post_id = p_post_id AND user_id = v_uid
     FOR UPDATE;

  IF v_existing = p_option_id THEN
    DELETE FROM public.poll_votes WHERE post_id = p_post_id AND user_id = v_uid;
    v_existing := NULL;
  ELSE
    INSERT INTO public.poll_votes (post_id, user_id, option_id, updated_at)
    VALUES (p_post_id, v_uid, p_option_id, now())
    ON CONFLICT (post_id, user_id) DO UPDATE SET option_id = EXCLUDED.option_id, updated_at = now();
    v_existing := p_option_id;
  END IF;

  SELECT coalesce(jsonb_object_agg(option_id, cnt), '{}'::jsonb)
    INTO v_counts
    FROM (SELECT option_id, count(*)::int AS cnt FROM public.poll_votes WHERE post_id = p_post_id GROUP BY option_id) sub;

  RETURN jsonb_build_object('ok', true, 'user_voted_id', v_existing, 'counts', v_counts);
END;
$function$;

REVOKE ALL ON FUNCTION public.toggle_poll_vote(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.toggle_poll_vote(uuid, text) TO authenticated, service_role;

-- Availability lookup for deep links, notifications, chat/story shares
CREATE OR REPLACE FUNCTION public.get_post_availability(p_post_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_row record;
  v_suspended boolean := false;
BEGIN
  IF p_post_id IS NULL THEN
    RETURN jsonb_build_object('status', 'not_found');
  END IF;

  SELECT p.id, p.kind, p.community_slug, p.deleted_at, p.deleted_reason, p.author_id
    INTO v_row
    FROM public.posts p
   WHERE p.id = p_post_id;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('status', 'not_found');
  END IF;

  IF v_row.deleted_at IS NOT NULL THEN
    RETURN jsonb_build_object(
      'status', CASE WHEN v_row.deleted_reason = 'moderator' THEN 'deleted_moderator' ELSE 'deleted_author' END,
      'kind', v_row.kind,
      'community_slug', v_row.community_slug
    );
  END IF;

  SELECT (coalesce(pr.is_banned, false) OR pr.account_status = 'suspended')
    INTO v_suspended
    FROM public.profiles pr
   WHERE pr.id = v_row.author_id;

  IF coalesce(v_suspended, false) THEN
    RETURN jsonb_build_object(
      'status', 'author_suspended',
      'kind', v_row.kind,
      'community_slug', v_row.community_slug
    );
  END IF;

  RETURN jsonb_build_object(
    'status', 'active',
    'kind', v_row.kind,
    'community_slug', v_row.community_slug
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.get_post_availability(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.get_post_availability(uuid) TO anon, authenticated, service_role;

-- Single-source-of-truth follow handles for the signed-in viewer
CREATE OR REPLACE FUNCTION public.get_my_following_handles()
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
  SELECT coalesce(jsonb_agg(lower(p.handle) ORDER BY lower(p.handle)), '[]'::jsonb)
  FROM public.follows f
  JOIN public.profiles p ON p.id = f.followee_id
  WHERE (SELECT auth.uid()) IS NOT NULL
    AND f.follower_id = (SELECT auth.uid())
    AND p.handle IS NOT NULL
    AND btrim(p.handle) <> '';
$function$;

REVOKE ALL ON FUNCTION public.get_my_following_handles() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_my_following_handles() TO authenticated, service_role;

-- Search profiles with live viewer follow state (fixes stale "Follow" on Search page)
CREATE OR REPLACE FUNCTION public.search_profiles_with_follow_state(
  p_query text DEFAULT ''::text,
  p_limit integer DEFAULT 20
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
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

REVOKE ALL ON FUNCTION public.search_profiles_with_follow_state(text, integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.search_profiles_with_follow_state(text, integer) TO anon, authenticated, service_role;

NOTIFY pgrst, 'reload schema';

COMMIT;
