-- v35.1:
-- 1. Preserve historical campus on old posts: drop trg_profiles_sync_campus_to_posts
--    so changing campus only updates profile/UI and NEW posts going forward.
-- 2. Return follows_me on get_profile_relationship & list_profile_connections so
--    clients render "Follow back" when a user follows you.

DROP TRIGGER IF EXISTS trg_profiles_sync_campus_to_posts ON public.profiles;
DROP FUNCTION IF EXISTS private.sync_profile_campus_to_posts();

CREATE OR REPLACE FUNCTION public.get_profile_relationship(p_target_handle text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare
  v_uid uuid := (select auth.uid());
  v_clean text := lower(btrim(regexp_replace(coalesce(p_target_handle, ''), '^@', '')));
  v_target record;
  v_is_following boolean := false;
  v_follows_me boolean := false;
  v_notif_mode text := 'off';
  v_followers int := 0;
  v_following int := 0;
begin
  select id, followers_count, following_count into v_target
  from public.profiles where lower(handle) = v_clean limit 1;
  if not found then
    return jsonb_build_object(
      'found', false,
      'following', false,
      'follows_me', false,
      'notif_mode', 'off',
      'followers_count', 0,
      'following_count', 0
    );
  end if;

  select count(*)::int into v_followers from public.follows where followee_id = v_target.id;
  select count(*)::int into v_following from public.follows where follower_id = v_target.id;

  if v_uid is not null then
    v_is_following := exists (select 1 from public.follows where follower_id = v_uid and followee_id = v_target.id);
    v_follows_me := exists (select 1 from public.follows where follower_id = v_target.id and followee_id = v_uid);
    select coalesce(mode, 'all_posts') into v_notif_mode
    from public.post_notification_subscriptions
    where subscriber_id = v_uid and author_id = v_target.id
    limit 1;
    if not found then v_notif_mode := 'off'; end if;
  end if;

  return jsonb_build_object(
    'found', true,
    'target_id', v_target.id,
    'following', v_is_following,
    'follows_me', v_follows_me,
    'notif_mode', coalesce(v_notif_mode, 'off'),
    'followers_count', v_followers,
    'following_count', v_following
  );
end;
$function$;

CREATE OR REPLACE FUNCTION public.list_profile_connections(p_handle text, p_kind text DEFAULT 'followers'::text, p_limit integer DEFAULT 60)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean text := lower(btrim(regexp_replace(coalesce(p_handle, ''), '^@', '')));
  v_target_id uuid;
  v_kind text := lower(btrim(coalesce(p_kind, 'followers')));
  v_lim integer := greatest(1, least(coalesce(p_limit, 60), 200));
  v_out jsonb;
BEGIN
  SELECT id INTO v_target_id FROM public.profiles WHERE lower(handle) = v_clean LIMIT 1;
  IF v_target_id IS NULL THEN
    RETURN '[]'::jsonb;
  END IF;

  IF v_kind = 'following' THEN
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
        CASE WHEN v_uid IS NOT NULL THEN EXISTS (
          SELECT 1 FROM public.follows f2 WHERE f2.follower_id = v_uid AND f2.followee_id = p.id
        ) ELSE false END AS is_following,
        CASE WHEN v_uid IS NOT NULL THEN EXISTS (
          SELECT 1 FROM public.follows f3 WHERE f3.follower_id = p.id AND f3.followee_id = v_uid
        ) ELSE false END AS follows_me
      FROM public.follows f
      JOIN public.profiles p ON p.id = f.followee_id
      WHERE f.follower_id = v_target_id
      ORDER BY f.created_at DESC
      LIMIT v_lim
    ) t;
  ELSE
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
        CASE WHEN v_uid IS NOT NULL THEN EXISTS (
          SELECT 1 FROM public.follows f2 WHERE f2.follower_id = v_uid AND f2.followee_id = p.id
        ) ELSE false END AS is_following,
        CASE WHEN v_uid IS NOT NULL THEN EXISTS (
          SELECT 1 FROM public.follows f3 WHERE f3.follower_id = p.id AND f3.followee_id = v_uid
        ) ELSE false END AS follows_me
      FROM public.follows f
      JOIN public.profiles p ON p.id = f.follower_id
      WHERE f.followee_id = v_target_id
      ORDER BY f.created_at DESC
      LIMIT v_lim
    ) t;
  END IF;

  RETURN v_out;
END;
$function$;
