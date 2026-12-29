-- v74: Who to Follow — up to 10 users, all users when <= 10, shuffle when > 10,
-- always pinning the account registered with fortunedomination@gmail.com first.

CREATE OR REPLACE FUNCTION public.get_suggested_creators(p_limit integer DEFAULT 10)
RETURNS jsonb
LANGUAGE sql
VOLATILE
SECURITY DEFINER
SET search_path = ''
AS $function$
  WITH cfg AS (
    SELECT COALESCE(
      (SELECT u.id FROM auth.users u WHERE lower(u.email) = 'fortunedomination@gmail.com' LIMIT 1),
      (SELECT s.featured_creator_id FROM public.app_settings s WHERE s.id = 1 LIMIT 1)
    ) AS pinned_id,
    LEAST(GREATEST(COALESCE(p_limit, 10), 1), 50) AS eff_limit
  ),
  eligible AS (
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
      p.created_at,
      (p.id = cfg.pinned_id) AS is_featured,
      CASE WHEN p.id = cfg.pinned_id THEN 0 ELSE 1 END AS feat_rank,
      CASE
        WHEN auth.uid() IS NULL THEN false
        ELSE EXISTS (
          SELECT 1
          FROM public.follows f
          WHERE f.follower_id = auth.uid()
            AND f.followee_id = p.id
        )
      END AS is_following,
      cfg.eff_limit
    FROM public.profiles AS p
    CROSS JOIN cfg
    WHERE COALESCE(p.is_banned, false) = false
      AND COALESCE(p.account_status, 'active') NOT IN ('suspended', 'banned')
      AND (auth.uid() IS NULL OR p.id <> auth.uid())
  ),
  counted AS (
    SELECT count(*)::int AS total_cnt FROM eligible
  ),
  ranked AS (
    SELECT
      e.*,
      row_number() OVER (
        ORDER BY
          e.feat_rank ASC,
          CASE WHEN c.total_cnt > e.eff_limit THEN random() ELSE 0.0 END ASC,
          COALESCE(e.followers_count, 0) DESC,
          (e.verified_since IS NOT NULL) DESC,
          e.created_at ASC
      ) AS ord
    FROM eligible AS e
    CROSS JOIN counted AS c
    ORDER BY ord ASC
    LIMIT (SELECT eff_limit FROM cfg)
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
      ORDER BY r.ord ASC
    ),
    '[]'::jsonb
  )
  FROM ranked AS r;
$function$;

CREATE OR REPLACE FUNCTION public.get_onboarding_suggestions(
  p_limit_squads integer DEFAULT 12,
  p_limit_creators integer DEFAULT 10
)
RETURNS jsonb
LANGUAGE sql
VOLATILE
SET search_path = ''
AS $function$
  SELECT jsonb_build_object(
    'squads',
    COALESCE(
      (
        SELECT jsonb_agg(
          jsonb_build_object(
            'slug', c.slug,
            'name', c.name,
            'description', COALESCE(c.description, ''),
            'accent_color', COALESCE(c.accent_color, '#FF4F04'),
            'campus', COALESCE(c.campus, 'ALL'),
            'icon_url', c.icon_url,
            'members_count', COALESCE(c.members_count, 0)
          )
          ORDER BY COALESCE(c.members_count, 0) DESC, c.created_at ASC
        )
        FROM (
          SELECT slug, name, description, accent_color, campus, icon_url, members_count, created_at
          FROM public.communities
          WHERE COALESCE(is_private, false) = false
          ORDER BY COALESCE(members_count, 0) DESC, created_at ASC
          LIMIT LEAST(GREATEST(COALESCE(p_limit_squads, 12), 1), 30)
        ) AS c
      ),
      '[]'::jsonb
    ),
    'creators',
    public.get_suggested_creators(p_limit_creators)
  );
$function$;

GRANT EXECUTE ON FUNCTION public.get_suggested_creators(integer) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.get_onboarding_suggestions(integer, integer) TO anon, authenticated;
