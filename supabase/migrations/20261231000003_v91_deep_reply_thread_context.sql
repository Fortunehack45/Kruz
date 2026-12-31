-- v91: Deep reply thread gap indicators & ancestor context for list_profile_replies.
-- Walks parent_comment_id recursively (cycle-safe, max depth 25) to return:
--   - hidden_replies_count: number of intermediate replies strictly between parent_post and parent_comment
--   - parent_comment_reply_to_handle: author handle that parent_comment itself was replying to
--   - hidden_reply_authors: up to 3 distinct non-deleted, non-anonymous authors in the skipped gap

CREATE OR REPLACE FUNCTION public.list_profile_replies(p_handle text, p_limit integer DEFAULT 40)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean text := lower(btrim(regexp_replace(coalesce(p_handle, ''), '^@+', '')));
  v_lim int := GREATEST(1, LEAST(COALESCE(p_limit, 40), 100));
  v_target_id uuid;
  v_target_suspended boolean := false;
  v_out jsonb := '[]'::jsonb;
BEGIN
  IF v_clean = '' THEN RETURN '[]'::jsonb; END IF;
  SELECT id, (coalesce(is_banned, false) OR coalesce(account_status, 'active') = 'suspended')
    INTO v_target_id, v_target_suspended
    FROM public.profiles WHERE lower(handle) = v_clean LIMIT 1;
  IF v_target_id IS NULL OR v_target_suspended THEN RETURN '[]'::jsonb; END IF;
  IF v_uid IS NOT NULL AND EXISTS (
    SELECT 1 FROM public.user_blocks ub
     WHERE (ub.blocker_id = v_uid AND ub.blocked_id = v_target_id)
        OR (ub.blocker_id = v_target_id AND ub.blocked_id = v_uid)
  ) THEN RETURN '[]'::jsonb; END IF;

  SELECT COALESCE(jsonb_agg(sub.row_json ORDER BY sub.reply_created_at DESC), '[]'::jsonb)
    INTO v_out
    FROM (
      SELECT
        c.created_at AS reply_created_at,
        jsonb_build_object(
          'reply_id', c.id,
          'post_id', c.post_id,
          'parent_comment_id', c.parent_comment_id,
          'hidden_replies_count', COALESCE(anc.hidden_count, 0),
          'parent_comment_reply_to_handle', anc.reply_to_handle,
          'hidden_reply_authors', COALESCE(anc.hidden_authors, '[]'::jsonb),
          'created_at', c.created_at,
          'body', c.body,
          'media_url', c.media_url,
          'likes_count', COALESCE(c.likes_count, 0),
          'reposts_count', COALESCE(c.reposts_count, 0),
          'bookmarks_count', COALESCE(c.bookmarks_count, 0),
          'quotes_count', COALESCE(c.quotes_count, 0),
          'viewer_liked', CASE WHEN v_uid IS NULL THEN false ELSE EXISTS (SELECT 1 FROM public.comment_engagements x WHERE x.comment_id = c.id AND x.user_id = v_uid AND x.kind = 'like') END,
          'viewer_reposted', CASE WHEN v_uid IS NULL THEN false ELSE EXISTS (SELECT 1 FROM public.comment_engagements x WHERE x.comment_id = c.id AND x.user_id = v_uid AND x.kind = 'repost') END,
          'viewer_bookmarked', CASE WHEN v_uid IS NULL THEN false ELSE EXISTS (SELECT 1 FROM public.comment_engagements x WHERE x.comment_id = c.id AND x.user_id = v_uid AND x.kind = 'bookmark') END,
          'author', jsonb_build_object(
            'id', ra.id, 'handle', ra.handle, 'display_name', COALESCE(nullif(ra.display_name, ''), ra.handle),
            'avatar_url', ra.avatar_url, 'avatar_shape', COALESCE(ra.avatar_shape, 'circle'),
            'account_tier', COALESCE(ra.account_tier, 'free'), 'verified_since', ra.verified_since,
            'affiliated_org', ra.affiliated_org, 'affiliated_org_avatar_url', ra.affiliated_org_avatar_url
          ),
          'parent_post', jsonb_build_object(
            'id', p.id, 'kind', COALESCE(p.kind, 'pulse'), 'community_slug', p.community_slug,
            'title', p.title,
            'body', CASE WHEN p.deleted_at IS NOT NULL THEN '' ELSE left(coalesce(p.body, ''), 320) END,
            'flair', p.flair, 'flair_color', p.flair_color, 'flair_text_color', p.flair_text_color,
            'media_json', CASE WHEN p.deleted_at IS NOT NULL THEN '[]'::jsonb ELSE COALESCE(p.media_json, '[]'::jsonb) END,
            'created_at', COALESCE(p.published_at, p.created_at),
            'deleted', (p.deleted_at IS NOT NULL), 'deleted_reason', p.deleted_reason,
            'author', CASE
              WHEN p.deleted_at IS NOT NULL THEN NULL
              WHEN COALESCE(p.anonymous_mask, false) THEN jsonb_build_object('id', NULL, 'handle', 'anonymous', 'display_name', 'Anonymous', 'avatar_url', NULL, 'avatar_shape', 'circle', 'account_tier', 'free')
              ELSE jsonb_build_object('id', pa.id, 'handle', pa.handle, 'display_name', COALESCE(nullif(pa.display_name, ''), pa.handle), 'avatar_url', pa.avatar_url, 'avatar_shape', COALESCE(pa.avatar_shape, 'circle'), 'account_tier', COALESCE(pa.account_tier, 'free'), 'verified_since', pa.verified_since, 'affiliated_org', pa.affiliated_org, 'affiliated_org_avatar_url', pa.affiliated_org_avatar_url)
            END
          ),
          'parent_comment', CASE
            WHEN pc.id IS NULL THEN NULL
            ELSE jsonb_build_object(
              'id', pc.id,
              'body', CASE WHEN pc.deleted_at IS NOT NULL THEN '' ELSE left(coalesce(pc.body, ''), 240) END,
              'created_at', pc.created_at, 'deleted', (pc.deleted_at IS NOT NULL),
              'author', CASE
                WHEN pc.deleted_at IS NOT NULL THEN NULL
                WHEN COALESCE(pc.anonymous_mask, false) THEN jsonb_build_object('id', NULL, 'handle', 'anonymous', 'display_name', 'Anonymous', 'avatar_url', NULL, 'avatar_shape', 'circle', 'account_tier', 'free')
                ELSE jsonb_build_object('id', pca.id, 'handle', pca.handle, 'display_name', COALESCE(nullif(pca.display_name, ''), pca.handle), 'avatar_url', pca.avatar_url, 'avatar_shape', COALESCE(pca.avatar_shape, 'circle'), 'account_tier', COALESCE(pca.account_tier, 'free'), 'verified_since', pca.verified_since, 'affiliated_org', pca.affiliated_org, 'affiliated_org_avatar_url', pca.affiliated_org_avatar_url)
              END
            )
          END
        ) AS row_json
      FROM public.post_comments c
      JOIN public.profiles ra ON ra.id = c.author_id
      JOIN public.posts p ON p.id = c.post_id
      LEFT JOIN public.profiles pa ON pa.id = p.author_id
      LEFT JOIN public.post_comments pc ON pc.id = c.parent_comment_id
      LEFT JOIN public.profiles pca ON pca.id = pc.author_id
      LEFT JOIN public.communities comm ON lower(comm.slug) = lower(p.community_slug)
      LEFT JOIN LATERAL (
        WITH RECURSIVE walk AS (
          SELECT x.id, x.parent_comment_id, x.author_id, x.deleted_at, x.anonymous_mask, 1 AS depth, ARRAY[pc.id, x.id] AS visited
            FROM public.post_comments x
           WHERE pc.parent_comment_id IS NOT NULL AND x.id = pc.parent_comment_id
          UNION ALL
          SELECT x.id, x.parent_comment_id, x.author_id, x.deleted_at, x.anonymous_mask, w.depth + 1, w.visited || x.id
            FROM walk w
            JOIN public.post_comments x ON x.id = w.parent_comment_id
           WHERE w.depth < 25 AND NOT (x.id = ANY(w.visited))
        )
        SELECT
          count(*)::int AS hidden_count,
          (SELECT pr.handle FROM walk w JOIN public.profiles pr ON pr.id = w.author_id
            WHERE w.depth = 1 AND w.deleted_at IS NULL AND COALESCE(w.anonymous_mask, false) = false LIMIT 1) AS reply_to_handle,
          COALESCE((
            SELECT jsonb_agg(jsonb_build_object(
              'id', d.id, 'handle', d.handle, 'display_name', COALESCE(nullif(d.display_name, ''), d.handle),
              'avatar_url', d.avatar_url, 'avatar_shape', COALESCE(d.avatar_shape, 'circle'), 'account_tier', COALESCE(d.account_tier, 'free')
            ))
            FROM (
              SELECT DISTINCT ON (pr.id) pr.id, pr.handle, pr.display_name, pr.avatar_url, pr.avatar_shape, pr.account_tier, w.depth
                FROM walk w JOIN public.profiles pr ON pr.id = w.author_id
               WHERE w.deleted_at IS NULL AND COALESCE(w.anonymous_mask, false) = false
               ORDER BY pr.id, w.depth ASC
               LIMIT 3
            ) d
          ), '[]'::jsonb) AS hidden_authors
        FROM walk
      ) anc ON true
      WHERE c.author_id = v_target_id
        AND c.deleted_at IS NULL
        AND COALESCE(c.anonymous_mask, false) = false
        AND (p.status = 'published' OR p.author_id = v_uid)
        AND (comm.slug IS NULL OR NOT COALESCE(comm.is_private, false) OR (v_uid IS NOT NULL AND EXISTS (SELECT 1 FROM public.community_members cm WHERE lower(cm.community_slug) = lower(comm.slug) AND cm.user_id = v_uid)))
        AND (v_uid IS NULL OR p.deleted_at IS NOT NULL OR NOT EXISTS (SELECT 1 FROM public.user_blocks ub WHERE (ub.blocker_id = v_uid AND ub.blocked_id = p.author_id) OR (ub.blocker_id = p.author_id AND ub.blocked_id = v_uid)))
      ORDER BY c.created_at DESC
      LIMIT v_lim
    ) sub;

  RETURN v_out;
END;
$function$;
