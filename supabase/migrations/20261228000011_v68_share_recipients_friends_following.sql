-- v68: Restrict in-app post sharing recipients to mutual friends and people the viewer follows
CREATE OR REPLACE FUNCTION public.list_share_recipients(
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
  IF v_uid IS NULL THEN
    RETURN '[]'::jsonb;
  END IF;

  SELECT coalesce(jsonb_agg(row_to_json(t)), '[]'::jsonb) INTO v_out
  FROM (
    SELECT
      p.id,
      p.handle,
      p.display_name,
      p.avatar_url,
      p.avatar_shape,
      p.account_tier,
      p.affiliated_org,
      p.affiliated_org_avatar_url,
      true AS is_following,
      EXISTS (
        SELECT 1 FROM public.follows f2
        WHERE f2.follower_id = p.id AND f2.followee_id = v_uid
      ) AS follows_me
    FROM public.follows f
    JOIN public.profiles p ON p.id = f.followee_id
    WHERE f.follower_id = v_uid
      AND p.id <> v_uid
      AND NOT coalesce(p.is_banned, false)
      AND coalesce(p.account_status, 'active') <> 'suspended'
      AND (
        v_q = ''
        OR lower(p.handle) LIKE '%' || v_q || '%'
        OR lower(coalesce(p.display_name, '')) LIKE '%' || v_q || '%'
      )
    ORDER BY
      CASE WHEN EXISTS (
        SELECT 1 FROM public.follows f2
        WHERE f2.follower_id = p.id AND f2.followee_id = v_uid
      ) THEN 0 ELSE 1 END,
      lower(p.handle) ASC
    LIMIT v_lim
  ) t;

  RETURN v_out;
END;
$function$;

REVOKE ALL ON FUNCTION public.list_share_recipients(text, integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.list_share_recipients(text, integer) TO authenticated, service_role;

NOTIFY pgrst, 'reload schema';
