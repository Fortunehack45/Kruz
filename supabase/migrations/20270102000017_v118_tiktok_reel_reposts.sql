-- v118: TikTok-style Reels repost RPCs (idempotent set/note/clear, friend repost pills, profile Reposts tab reels) + reposts_count reconciliation.

CREATE OR REPLACE FUNCTION public.set_post_repost(
  p_post_id uuid,
  p_active boolean,
  p_note text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean_note text := NULLIF(left(btrim(coalesce(p_note, '')), 120), '');
  v_deleted_at timestamptz;
  v_deleted_reason text;
  v_reposts integer := 0;
  v_saved_note text := '';
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'code', 'AUTH_REQUIRED', 'message', 'Please sign in to continue.');
  END IF;

  IF p_post_id IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'code', 'INVALID_POST', 'message', 'Invalid post.');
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

  IF coalesce(p_active, false) THEN
    INSERT INTO public.post_engagements (post_id, user_id, kind, note)
    VALUES (p_post_id, v_uid, 'repost', v_clean_note)
    ON CONFLICT (post_id, user_id, kind)
    DO UPDATE SET note = CASE
      WHEN p_note IS NULL THEN public.post_engagements.note
      ELSE EXCLUDED.note
    END;

    SELECT coalesce(note, '')
      INTO v_saved_note
      FROM public.post_engagements
     WHERE post_id = p_post_id
       AND user_id = v_uid
       AND kind = 'repost';
  ELSE
    DELETE FROM public.post_engagements
     WHERE post_id = p_post_id
       AND user_id = v_uid
       AND kind = 'repost';
    v_saved_note := '';
  END IF;

  SELECT coalesce(reposts_count, 0)
    INTO v_reposts
    FROM public.posts
   WHERE id = p_post_id;

  RETURN jsonb_build_object(
    'ok', true,
    'active', coalesce(p_active, false),
    'note', coalesce(v_saved_note, ''),
    'reposts_count', v_reposts
  );
END;
$$;

REVOKE ALL ON FUNCTION public.set_post_repost(uuid, boolean, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.set_post_repost(uuid, boolean, text) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.list_reel_friend_reposts(p_post_ids uuid[])
RETURNS TABLE (
  post_id uuid,
  user_id uuid,
  handle text,
  display_name text,
  avatar_url text,
  avatar_shape text,
  account_tier text,
  note text,
  reposted_at timestamptz
)
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $$
  WITH viewer AS (
    SELECT (SELECT auth.uid()) AS uid
  ),
  ranked AS (
    SELECT
      pe.post_id,
      pe.user_id,
      pr.handle,
      coalesce(nullif(btrim(pr.display_name), ''), pr.handle, 'User') AS display_name,
      pr.avatar_url,
      coalesce(nullif(btrim(pr.avatar_shape), ''), 'circle') AS avatar_shape,
      coalesce(nullif(btrim(pr.account_tier), ''), 'free') AS account_tier,
      NULLIF(btrim(coalesce(pe.note, '')), '') AS note,
      pe.created_at AS reposted_at,
      EXISTS (
        SELECT 1
          FROM public.follows f, viewer v
         WHERE v.uid IS NOT NULL
           AND f.follower_id = v.uid
           AND f.followee_id = pe.user_id
      ) AS is_following
    FROM public.post_engagements pe
    JOIN public.profiles pr ON pr.id = pe.user_id
    CROSS JOIN viewer v
    WHERE p_post_ids IS NOT NULL
      AND pe.post_id = ANY(p_post_ids)
      AND pe.kind = 'repost'
      AND (v.uid IS NULL OR pe.user_id <> v.uid)
      AND coalesce(pr.account_status, 'active') <> 'suspended'
      AND (
        v.uid IS NULL
        OR NOT EXISTS (
          SELECT 1
            FROM public.user_blocks ub
           WHERE (ub.blocker_id = v.uid AND ub.blocked_id = pe.user_id)
              OR (ub.blocker_id = pe.user_id AND ub.blocked_id = v.uid)
        )
      )
  )
  SELECT DISTINCT ON (r.post_id)
    r.post_id,
    r.user_id,
    r.handle,
    r.display_name,
    r.avatar_url,
    r.avatar_shape,
    r.account_tier,
    r.note,
    r.reposted_at
  FROM ranked r
  ORDER BY
    r.post_id,
    r.is_following DESC,
    (r.note IS NOT NULL) DESC,
    r.reposted_at DESC;
$$;

REVOKE ALL ON FUNCTION public.list_reel_friend_reposts(uuid[]) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_reel_friend_reposts(uuid[]) TO anon, authenticated, service_role;

CREATE OR REPLACE FUNCTION public.list_profile_reposted_reels(
  p_handle text,
  p_limit integer DEFAULT 40
)
RETURNS TABLE (
  post_id uuid,
  author_id uuid,
  author_handle text,
  author_name text,
  author_avatar_url text,
  author_avatar_shape text,
  author_tier text,
  affiliated_org text,
  affiliated_org_avatar_url text,
  campus text,
  caption text,
  sound_title text,
  media_json jsonb,
  likes_count integer,
  replies_count integer,
  reposts_count integer,
  views_count integer,
  is_live_pk boolean,
  repost_note text,
  reposted_at timestamptz,
  created_at timestamptz
)
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_target_uid uuid;
BEGIN
  IF p_handle IS NULL OR btrim(p_handle) = '' THEN
    RETURN;
  END IF;

  SELECT pr.id
    INTO v_target_uid
    FROM public.profiles pr
   WHERE lower(pr.handle) = lower(ltrim(btrim(p_handle), '@'))
     AND coalesce(pr.account_status, 'active') <> 'suspended'
   LIMIT 1;

  IF v_target_uid IS NULL THEN
    RETURN;
  END IF;

  RETURN QUERY
  SELECT
    p.id AS post_id,
    p.author_id,
    a.handle AS author_handle,
    coalesce(nullif(btrim(a.display_name), ''), a.handle, 'User') AS author_name,
    a.avatar_url AS author_avatar_url,
    coalesce(nullif(btrim(a.avatar_shape), ''), 'circle') AS author_avatar_shape,
    coalesce(nullif(btrim(a.account_tier), ''), 'free') AS author_tier,
    a.affiliated_org,
    a.affiliated_org_avatar_url,
    coalesce(p.campus, 'ALL') AS campus,
    coalesce(p.body, '') AS caption,
    coalesce(nullif(btrim(p.sound_title), ''), 'Original audio') AS sound_title,
    coalesce(p.media_json, '[]'::jsonb) AS media_json,
    coalesce(p.likes_count, 0) AS likes_count,
    coalesce(p.replies_count, 0) AS replies_count,
    coalesce(p.reposts_count, 0) AS reposts_count,
    coalesce(p.views_count, 0) AS views_count,
    coalesce(p.is_live_pk, false) AS is_live_pk,
    coalesce(NULLIF(btrim(coalesce(pe.note, '')), ''), '') AS repost_note,
    pe.created_at AS reposted_at,
    p.created_at
  FROM public.post_engagements pe
  JOIN public.posts p ON p.id = pe.post_id
  JOIN public.profiles a ON a.id = p.author_id
  WHERE pe.user_id = v_target_uid
    AND pe.kind = 'repost'
    AND p.kind = 'reel'
    AND p.deleted_at IS NULL
    AND coalesce(p.status, 'published') = 'published'
    AND coalesce(a.account_status, 'active') <> 'suspended'
  ORDER BY pe.created_at DESC
  LIMIT LEAST(GREATEST(coalesce(p_limit, 40), 1), 100);
END;
$$;

REVOKE ALL ON FUNCTION public.list_profile_reposted_reels(text, integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_profile_reposted_reels(text, integer) TO anon, authenticated, service_role;

-- One-time reconciliation of posts.reposts_count for reels against actual post_engagements rows.
WITH actual AS (
  SELECT
    p.id,
    COUNT(pe.user_id)::integer AS real_count
  FROM public.posts p
  LEFT JOIN public.post_engagements pe
    ON pe.post_id = p.id
   AND pe.kind = 'repost'
  WHERE p.kind = 'reel'
  GROUP BY p.id
)
UPDATE public.posts p
   SET reposts_count = a.real_count
  FROM actual a
 WHERE p.id = a.id
   AND coalesce(p.reposts_count, 0) <> a.real_count;
