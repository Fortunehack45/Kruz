-- v65: Fix private.trg_enforce_account_moderation() record field error across tables
--      and add fast RPCs + notification deep-linking for reposted/quoted comments.

-- 1. Fix private.trg_enforce_account_moderation() using to_jsonb(NEW)
--    Previously: CASE WHEN TG_TABLE_NAME = 'messages' THEN NEW.sender_id ELSE NEW.author_id END
--    PostgreSQL resolves both NEW fields against the trigger table row type at plan time,
--    raising: record "new" has no field "sender_id" on posts / post_comments / stories.
CREATE OR REPLACE FUNCTION private.trg_enforce_account_moderation()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_mode text := coalesce(TG_ARGV[0], 'posting');
  v_row jsonb := to_jsonb(NEW);
  v_actor uuid;
  v_status text;
  v_features text[];
BEGIN
  v_actor := CASE
    WHEN TG_TABLE_NAME = 'messages' THEN NULLIF(v_row ->> 'sender_id', '')::uuid
    WHEN TG_TABLE_NAME = 'audio_spaces' THEN NULLIF(v_row ->> 'host_id', '')::uuid
    ELSE NULLIF(v_row ->> 'author_id', '')::uuid
  END;

  IF v_actor IS NULL THEN
    RETURN NEW;
  END IF;

  SELECT
    CASE
      WHEN coalesce(is_banned, false) OR account_status = 'suspended' THEN 'suspended'
      WHEN account_status = 'restricted' AND (restricted_until IS NULL OR restricted_until > now()) THEN 'restricted'
      ELSE 'active'
    END,
    coalesce(restricted_features, '{}'::text[])
  INTO v_status, v_features
  FROM public.profiles
  WHERE id = v_actor;

  IF v_status = 'suspended' THEN
    RAISE EXCEPTION 'Your account is suspended and cannot perform this action';
  END IF;

  IF v_status = 'restricted' THEN
    IF v_mode = 'messaging' AND ('messaging' = ANY(v_features)) THEN
      RAISE EXCEPTION 'Your account is temporarily restricted from sending messages';
    ELSIF v_mode = 'posting' AND (array_length(v_features, 1) IS NULL OR 'posting' = ANY(v_features)) THEN
      RAISE EXCEPTION 'Your account is temporarily restricted from posting';
    END IF;
  END IF;

  RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION private.trg_enforce_account_moderation() FROM PUBLIC, anon, authenticated;

DROP TRIGGER IF EXISTS trg_enforce_account_moderation ON public.posts;
CREATE TRIGGER trg_enforce_account_moderation
  BEFORE INSERT ON public.posts
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_enforce_account_moderation('posting');

DROP TRIGGER IF EXISTS trg_enforce_account_moderation ON public.post_comments;
CREATE TRIGGER trg_enforce_account_moderation
  BEFORE INSERT ON public.post_comments
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_enforce_account_moderation('posting');

DROP TRIGGER IF EXISTS trg_enforce_account_moderation ON public.stories;
CREATE TRIGGER trg_enforce_account_moderation
  BEFORE INSERT ON public.stories
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_enforce_account_moderation('posting');

DROP TRIGGER IF EXISTS trg_enforce_account_moderation ON public.messages;
CREATE TRIGGER trg_enforce_account_moderation
  BEFORE INSERT ON public.messages
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_enforce_account_moderation('messaging');

DROP TRIGGER IF EXISTS trg_enforce_account_moderation ON public.audio_spaces;
CREATE TRIGGER trg_enforce_account_moderation
  BEFORE INSERT ON public.audio_spaces
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_enforce_account_moderation('posting');

-- 2. Partial indexes for fast reposted-comment lookups
CREATE INDEX IF NOT EXISTS idx_comment_engagements_user_repost_created
  ON public.comment_engagements (user_id, created_at DESC)
  WHERE kind = 'repost';

CREATE INDEX IF NOT EXISTS idx_comment_engagements_repost_created
  ON public.comment_engagements (created_at DESC)
  WHERE kind = 'repost';

-- 3. Profile reposted comments RPC (visible on self & other users' Reposts tab)
CREATE OR REPLACE FUNCTION public.list_profile_reposted_comments(
  p_handle text,
  p_limit integer DEFAULT 40
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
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
    LEFT JOIN public.posts p ON p.id = c.post_id
    LEFT JOIN public.profiles pa ON pa.id = p.author_id
    WHERE ce.user_id = v_target_id
      AND ce.kind = 'repost'
      AND NOT coalesce(a.is_banned, false)
      AND coalesce(a.account_status, 'active') <> 'suspended'
    ORDER BY ce.created_at DESC
    LIMIT v_safe_limit
  ) sub;

  RETURN v_result;
END;
$$;

REVOKE ALL ON FUNCTION public.list_profile_reposted_comments(text, integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_profile_reposted_comments(text, integer) TO authenticated, anon, service_role;

-- 4. Feed reposted comments RPC (self + followed prioritized, recent)
CREATE OR REPLACE FUNCTION public.list_feed_reposted_comments(
  p_limit integer DEFAULT 20
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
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
    LEFT JOIN public.posts p ON p.id = c.post_id
    LEFT JOIN public.profiles pa ON pa.id = p.author_id
    WHERE ce.kind = 'repost'
      AND NOT coalesce(rep.is_banned, false)
      AND coalesce(rep.account_status, 'active') <> 'suspended'
      AND NOT coalesce(a.is_banned, false)
      AND coalesce(a.account_status, 'active') <> 'suspended'
    ORDER BY priority_rank ASC, ce.created_at DESC
    LIMIT v_safe_limit
  ) sub;

  RETURN v_result;
END;
$$;

REVOKE ALL ON FUNCTION public.list_feed_reposted_comments(integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_feed_reposted_comments(integer) TO authenticated, anon, service_role;

-- 5. Enrich comment repost/like notification deep-linking and drop duplicate insert
CREATE OR REPLACE FUNCTION private.trg_notify_comment_engagement()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_comment_author uuid;
  v_post_id uuid;
  v_post_kind text;
  v_body text;
  v_actor_name text;
  v_tab text;
BEGIN
  IF NEW.kind NOT IN ('like', 'repost') THEN RETURN NEW; END IF;
  SELECT c.author_id, c.post_id, left(coalesce(c.body, ''), 90), coalesce(p.kind, 'pulse')
    INTO v_comment_author, v_post_id, v_body, v_post_kind
    FROM public.post_comments c
    JOIN public.posts p ON p.id = c.post_id
   WHERE c.id = NEW.comment_id;
  IF v_comment_author IS NULL OR v_comment_author = NEW.user_id THEN RETURN NEW; END IF;

  v_tab := CASE
    WHEN v_post_kind = 'squad' THEN 'squads'
    WHEN v_post_kind = 'reel' THEN 'reels'
    ELSE 'pulse'
  END;

  SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name
    FROM public.profiles WHERE id = NEW.user_id;

  PERFORM private.enqueue_kruz_notification(
    v_comment_author,
    NEW.user_id,
    CASE WHEN NEW.kind = 'repost' THEN 'repost' ELSE 'comment_like' END,
    v_actor_name || CASE WHEN NEW.kind = 'repost' THEN ' reposted your comment' ELSE ' liked your comment' END,
    v_body,
    v_tab,
    v_post_id,
    'kruz_social',
    jsonb_strip_nulls(jsonb_build_object(
      'comment_id', NEW.comment_id,
      'post_id', v_post_id,
      'post_kind', v_post_kind
    ))
  );
  RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION private.trg_sync_comment_engagement_counts()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_comment_id uuid := COALESCE(NEW.comment_id, OLD.comment_id);
  v_kind text := COALESCE(NEW.kind, OLD.kind);
  v_delta int := CASE WHEN TG_OP = 'INSERT' THEN 1 ELSE -1 END;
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

  RETURN COALESCE(NEW, OLD);
END;
$$;
