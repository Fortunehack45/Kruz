-- v50: Include real is_following flag in get_suggested_creators for authenticated viewers
CREATE OR REPLACE FUNCTION public.get_suggested_creators(p_limit integer DEFAULT 12)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path = ''
AS $$
  WITH cfg AS (
    SELECT featured_creator_id
    FROM public.app_settings
    WHERE id = 1
    LIMIT 1
  ),
  ranked AS (
    SELECT
      p.id,
      p.handle,
      p.display_name,
      p.bio,
      p.campus,
      p.home_hub,
      p.avatar_url,
      p.avatar_shape,
      p.account_tier,
      p.verified_since,
      p.affiliated_org,
      p.affiliated_org_avatar_url,
      p.followers_count,
      (p.id = cfg.featured_creator_id) AS is_featured,
      CASE WHEN p.id = cfg.featured_creator_id THEN 0 ELSE 1 END AS feat_rank,
      CASE
        WHEN auth.uid() IS NULL THEN false
        ELSE EXISTS (
          SELECT 1
          FROM public.follows f
          WHERE f.follower_id = auth.uid()
            AND f.followee_id = p.id
        )
      END AS is_following
    FROM public.profiles AS p
    LEFT JOIN cfg ON true
    WHERE COALESCE(p.is_banned, false) = false
      AND (auth.uid() IS NULL OR p.id <> auth.uid())
    ORDER BY
      CASE WHEN p.id = cfg.featured_creator_id THEN 0 ELSE 1 END ASC,
      COALESCE(p.followers_count, 0) DESC,
      (p.verified_since IS NOT NULL) DESC,
      p.created_at ASC
    LIMIT LEAST(GREATEST(COALESCE(p_limit, 12), 1), 50)
  )
  SELECT COALESCE(
    jsonb_agg(
      jsonb_build_object(
        'id', r.id,
        'handle', r.handle,
        'display_name', r.display_name,
        'bio', COALESCE(r.bio, ''),
        'campus', COALESCE(r.campus, 'ALL'),
        'home_hub', COALESCE(r.home_hub, 'Lagos'),
        'avatar_url', r.avatar_url,
        'avatar_shape', COALESCE(r.avatar_shape, 'circle'),
        'account_tier', COALESCE(r.account_tier, 'free'),
        'verified', (r.verified_since IS NOT NULL OR r.account_tier IN ('premium', 'premium_pro', 'gov_school', 'org_starter', 'org_growth', 'org_scale', 'org_custom')),
        'verified_since', r.verified_since,
        'affiliated_org', r.affiliated_org,
        'affiliated_org_avatar_url', r.affiliated_org_avatar_url,
        'followers_count', COALESCE(r.followers_count, 0),
        'is_featured', COALESCE(r.is_featured, false),
        'is_following', COALESCE(r.is_following, false)
      )
      ORDER BY r.feat_rank ASC, COALESCE(r.followers_count, 0) DESC, (r.verified_since IS NOT NULL) DESC
    ),
    '[]'::jsonb
  )
  FROM ranked AS r;
$$;

GRANT EXECUTE ON FUNCTION public.get_suggested_creators(integer) TO anon, authenticated;
