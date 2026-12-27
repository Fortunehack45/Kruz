-- Kruz v33: Auth metadata preservation, X-style post notification triggers,
-- automatic org affiliate avatar sync, community/profile directory RPCs,
-- and call_participants / call_signals RLS self-join bug fix.

-- 1. Fix critical RLS self-join & recursion bug on call_participants / call_signals
CREATE OR REPLACE FUNCTION private.is_call_member(p_call_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM public.call_participants cp
    WHERE cp.call_id = p_call_id
      AND cp.user_id = (SELECT auth.uid())
  ) OR EXISTS (
    SELECT 1
    FROM public.calls c
    WHERE c.id = p_call_id
      AND c.host_id = (SELECT auth.uid())
  );
$$;

REVOKE ALL ON FUNCTION private.is_call_member(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION private.is_call_member(uuid) TO authenticated;

DROP POLICY IF EXISTS call_participants_member_select ON public.call_participants;
CREATE POLICY call_participants_member_select
  ON public.call_participants
  FOR SELECT
  TO authenticated
  USING (
    user_id = (SELECT auth.uid())
    OR private.is_call_member(call_participants.call_id)
  );

DROP POLICY IF EXISTS call_signals_member_all ON public.call_signals;
CREATE POLICY call_signals_member_all
  ON public.call_signals
  FOR ALL
  TO authenticated
  USING (private.is_call_member(call_signals.call_id))
  WITH CHECK (
    from_user_id = (SELECT auth.uid())
    AND private.is_call_member(call_signals.call_id)
  );

-- 2. Upgrade public.handle_new_auth_user() to preserve chosen name, @handle,
--    campus, home_hub, dob, interests, and avatar_url from email signup / OAuth metadata.
CREATE OR REPLACE FUNCTION public.handle_new_auth_user()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_meta jsonb := coalesce(new.raw_user_meta_data, '{}'::jsonb);
  v_meta_handle text;
  v_raw_handle text;
  v_handle text;
  v_meta_name text;
  v_name text;
  v_campus text;
  v_hub text;
  v_avatar text;
  v_dob date := NULL;
  v_interests text[] := '{}'::text[];
BEGIN
  v_meta_handle := lower(regexp_replace(coalesce(v_meta->>'handle', ''), '[^a-z0-9_]', '', 'g'));
  v_meta_name := nullif(btrim(coalesce(v_meta->>'display_name', v_meta->>'full_name', v_meta->>'name', '')), '');
  v_campus := coalesce(nullif(btrim(v_meta->>'campus'), ''), nullif(btrim(v_meta->>'home_hub'), ''), 'ALL');
  v_hub := coalesce(nullif(btrim(v_meta->>'home_hub'), ''), nullif(v_campus, 'ALL'), 'Lagos');
  v_avatar := nullif(btrim(coalesce(v_meta->>'avatar_url', v_meta->>'picture', '')), '');

  BEGIN
    IF nullif(btrim(coalesce(v_meta->>'dob', '')), '') IS NOT NULL THEN
      v_dob := (btrim(v_meta->>'dob'))::date;
    END IF;
  EXCEPTION WHEN OTHERS THEN
    v_dob := NULL;
  END;

  BEGIN
    IF jsonb_typeof(v_meta->'interests') = 'array' THEN
      SELECT coalesce(array_agg(elem), '{}'::text[])
      INTO v_interests
      FROM (
        SELECT left(btrim(value), 40) AS elem
        FROM jsonb_array_elements_text(v_meta->'interests')
        WHERE btrim(value) <> ''
        LIMIT 20
      ) s;
    END IF;
  EXCEPTION WHEN OTHERS THEN
    v_interests := '{}'::text[];
  END;

  IF char_length(v_meta_handle) BETWEEN 3 AND 24
     AND NOT EXISTS (SELECT 1 FROM public.profiles WHERE lower(handle) = v_meta_handle) THEN
    v_handle := v_meta_handle;
  ELSE
    v_raw_handle := CASE
      WHEN char_length(v_meta_handle) >= 3 THEN v_meta_handle
      ELSE lower(regexp_replace(split_part(coalesce(new.email, 'user'), '@', 1), '[^a-z0-9_]', '', 'g'))
    END;
    IF char_length(v_raw_handle) < 3 THEN
      v_raw_handle := 'kruz_user';
    END IF;
    v_handle := left(v_raw_handle, 17) || '_' || substr(replace(new.id::text, '-', ''), 1, 6);
  END IF;

  v_name := left(
    coalesce(
      v_meta_name,
      nullif(btrim(split_part(coalesce(new.email, 'Kruz'), '@', 1)), ''),
      'Kruz User'
    ),
    16
  );

  INSERT INTO public.profiles (
    id, handle, display_name, campus, home_hub, avatar_url, dob, interests,
    account_tier, kz_balance, lifetime_earned_kz
  )
  VALUES (
    new.id, v_handle, v_name, v_campus, v_hub, v_avatar, v_dob, v_interests,
    'free', 0.00, 0.00
  )
  ON CONFLICT (id) DO NOTHING;

  RETURN new;
END;
$$;

-- 3. Upgrade X-style Post Notification Triggers
--    Modes: all_posts | all_posts_and_replies | live_only | off
CREATE OR REPLACE FUNCTION private.trg_notify_new_post()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = 'public', 'private'
AS $$
DECLARE
  v_actor_name text;
  v_quoted_author uuid;
  v_sub record;
  v_is_live boolean := coalesce(NEW.is_live_pk, false);
BEGIN
  SELECT coalesce(display_name, handle, 'Someone') INTO v_actor_name
  FROM public.profiles WHERE id = NEW.author_id;

  IF NEW.quoted_post_id IS NOT NULL THEN
    SELECT author_id INTO v_quoted_author FROM public.posts WHERE id = NEW.quoted_post_id;
    IF v_quoted_author IS NOT NULL AND v_quoted_author <> NEW.author_id THEN
      PERFORM private.enqueue_kruz_notification(
        v_quoted_author,
        NEW.author_id,
        'quote',
        v_actor_name || ' quoted your post',
        left(coalesce(NEW.body, ''), 110),
        'pulse',
        NEW.id,
        'kruz_social'
      );
    END IF;
  END IF;

  FOR v_sub IN
    SELECT subscriber_id
    FROM public.post_notification_subscriptions
    WHERE author_id = NEW.author_id
      AND subscriber_id <> NEW.author_id
      AND (
        (v_is_live AND mode IN ('all_posts', 'all_posts_and_replies', 'live_only'))
        OR (NOT v_is_live AND mode IN ('all_posts', 'all_posts_and_replies'))
      )
  LOOP
    PERFORM private.enqueue_kruz_notification(
      v_sub.subscriber_id,
      NEW.author_id,
      CASE WHEN v_is_live THEN 'live' ELSE 'post' END,
      CASE WHEN v_is_live THEN v_actor_name || ' is live now' ELSE 'New post from ' || v_actor_name END,
      left(coalesce(NEW.title, NEW.body, ''), 110),
      CASE WHEN NEW.kind = 'squad' THEN 'squads' WHEN NEW.kind = 'reel' THEN 'reels' ELSE 'pulse' END,
      NEW.id,
      'kruz_social'
    );
  END LOOP;

  RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION private.trg_notify_comment()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = 'public', 'private'
AS $$
DECLARE
  v_post_author uuid;
  v_post_kind text;
  v_actor_name text;
  v_sub record;
  v_tab text;
BEGIN
  SELECT author_id, kind INTO v_post_author, v_post_kind FROM public.posts WHERE id = NEW.post_id;
  SELECT coalesce(display_name, handle, 'Someone') INTO v_actor_name
  FROM public.profiles WHERE id = NEW.author_id;

  v_tab := CASE WHEN v_post_kind = 'squad' THEN 'squads' WHEN v_post_kind = 'reel' THEN 'reels' ELSE 'pulse' END;

  IF v_post_author IS NOT NULL AND v_post_author <> NEW.author_id THEN
    PERFORM private.enqueue_kruz_notification(
      v_post_author,
      NEW.author_id,
      CASE WHEN v_post_kind = 'pulse' THEN 'reply' ELSE 'comment' END,
      v_actor_name || CASE WHEN v_post_kind = 'pulse' THEN ' replied to your post' ELSE ' commented on your post' END,
      left(coalesce(NEW.body, ''), 110),
      v_tab,
      NEW.post_id,
      'kruz_social'
    );
  END IF;

  FOR v_sub IN
    SELECT subscriber_id
    FROM public.post_notification_subscriptions
    WHERE author_id = NEW.author_id
      AND mode = 'all_posts_and_replies'
      AND subscriber_id <> NEW.author_id
      AND subscriber_id IS DISTINCT FROM v_post_author
    LIMIT 200
  LOOP
    PERFORM private.enqueue_kruz_notification(
      v_sub.subscriber_id,
      NEW.author_id,
      'reply',
      v_actor_name || ' replied',
      left(coalesce(NEW.body, ''), 110),
      v_tab,
      NEW.post_id,
      'kruz_social'
    );
  END LOOP;

  RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION private.trg_notify_live_space()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = 'public', 'private'
AS $$
DECLARE
  v_host_name text;
  v_rec record;
BEGIN
  SELECT coalesce(display_name, handle, 'Someone') INTO v_host_name
  FROM public.profiles WHERE id = NEW.host_id;

  FOR v_rec IN
    SELECT DISTINCT uid
    FROM (
      SELECT subscriber_id AS uid
      FROM public.post_notification_subscriptions
      WHERE author_id = NEW.host_id
        AND mode IN ('all_posts', 'all_posts_and_replies', 'live_only')
      UNION
      SELECT follower_id AS uid
      FROM public.follows
      WHERE followee_id = NEW.host_id
    ) s
    WHERE s.uid <> NEW.host_id
    LIMIT 300
  LOOP
    PERFORM private.enqueue_kruz_notification(
      v_rec.uid,
      NEW.host_id,
      'live',
      v_host_name || ' started a Live Space',
      left(coalesce(NEW.title, 'Join live now'), 110),
      'pulse',
      NULL,
      'kruz_social'
    );
  END LOOP;

  RETURN NEW;
END;
$$;

-- 4. Auto-sync affiliated_org_avatar_url on profile inserts/updates & admin updates
CREATE OR REPLACE FUNCTION private.handle_profile_update()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_is_admin boolean := private.is_kruz_admin();
  v_is_service boolean := coalesce(current_setting('request.jwt.claim.role', true), '') = 'service_role'
                          OR (SELECT auth.uid()) IS NULL;
  v_clean_org text;
BEGIN
  IF NEW.account_tier NOT IN ('org_starter', 'org_growth', 'org_scale', 'org_custom') THEN
    NEW.avatar_shape := 'circle';
  END IF;

  IF TG_OP = 'INSERT' THEN
    IF NEW.handle IS NOT NULL THEN
      NEW.handle := lower(btrim(NEW.handle));
    END IF;
    v_clean_org := nullif(btrim(coalesce(NEW.affiliated_org, '')), '');
    IF v_clean_org IS NOT NULL AND lower(v_clean_org) <> 'null' THEN
      SELECT p.avatar_url INTO NEW.affiliated_org_avatar_url
      FROM public.profiles p
      WHERE lower(p.handle) = lower(v_clean_org)
         OR lower(p.display_name) = lower(v_clean_org)
      ORDER BY (lower(p.handle) = lower(v_clean_org)) DESC
      LIMIT 1;
    ELSE
      NEW.affiliated_org_avatar_url := NULL;
    END IF;
    NEW.updated_at := now();
    RETURN NEW;
  END IF;

  IF NOT v_is_admin AND NOT v_is_service THEN
    NEW.account_tier := OLD.account_tier;
    NEW.affiliated_org := OLD.affiliated_org;
    NEW.affiliated_org_avatar_url := OLD.affiliated_org_avatar_url;
    NEW.is_banned := OLD.is_banned;
    NEW.ban_reason := OLD.ban_reason;
    NEW.verified_since := OLD.verified_since;
    NEW.kz_balance := OLD.kz_balance;
    NEW.lifetime_earned_kz := OLD.lifetime_earned_kz;
  END IF;

  v_clean_org := nullif(btrim(coalesce(NEW.affiliated_org, '')), '');
  IF v_clean_org IS NULL OR lower(v_clean_org) = 'null' THEN
    NEW.affiliated_org := NULL;
    NEW.affiliated_org_avatar_url := NULL;
  ELSIF (NEW.affiliated_org IS DISTINCT FROM OLD.affiliated_org)
        OR NEW.affiliated_org_avatar_url IS NULL THEN
    SELECT p.avatar_url INTO NEW.affiliated_org_avatar_url
    FROM public.profiles p
    WHERE lower(p.handle) = lower(v_clean_org)
       OR lower(p.display_name) = lower(v_clean_org)
    ORDER BY (lower(p.handle) = lower(v_clean_org)) DESC
    LIMIT 1;
  END IF;

  IF NEW.handle IS DISTINCT FROM OLD.handle THEN
    NEW.handle := lower(btrim(NEW.handle));
    IF NEW.handle !~ '^[a-z0-9_]{3,24}$' THEN
      RAISE EXCEPTION 'Handle must be 3 to 24 lowercase letters, numbers, or underscores';
    END IF;
    NEW.username_changes_count := coalesce(OLD.username_changes_count, 0) + 1;
  END IF;

  NEW.updated_at := now();
  RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_update_user(
  p_user_id uuid,
  p_account_tier text DEFAULT NULL::text,
  p_affiliated_org text DEFAULT NULL::text,
  p_clear_affiliation boolean DEFAULT false,
  p_is_banned boolean DEFAULT NULL::boolean,
  p_ban_reason text DEFAULT NULL::text,
  p_kz_delta numeric DEFAULT 0
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin_uid uuid := (SELECT auth.uid());
  v_row public.profiles%rowtype;
  v_next_tier text;
  v_next_org text;
  v_next_org_avatar text;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  SELECT * INTO v_row FROM public.profiles WHERE id = p_user_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'User not found'; END IF;

  IF p_account_tier IS NOT NULL AND p_account_tier NOT IN ('free', 'premium', 'premium_pro', 'gov_school', 'org_starter', 'org_growth', 'org_scale', 'org_custom') THEN
    RAISE EXCEPTION 'Invalid tier';
  END IF;
  v_next_tier := coalesce(p_account_tier, v_row.account_tier);

  IF p_clear_affiliation THEN
    v_next_org := NULL;
    v_next_org_avatar := NULL;
  ELSIF p_affiliated_org IS NOT NULL THEN
    v_next_org := nullif(btrim(p_affiliated_org), '');
    IF v_next_org IS NOT NULL THEN
      SELECT p.avatar_url INTO v_next_org_avatar
      FROM public.profiles p
      WHERE lower(p.handle) = lower(v_next_org)
         OR lower(p.display_name) = lower(v_next_org)
      ORDER BY (lower(p.handle) = lower(v_next_org)) DESC
      LIMIT 1;
    ELSE
      v_next_org_avatar := NULL;
    END IF;
  ELSE
    v_next_org := v_row.affiliated_org;
    v_next_org_avatar := v_row.affiliated_org_avatar_url;
  END IF;

  UPDATE public.profiles SET
    account_tier = v_next_tier,
    avatar_shape = CASE WHEN v_next_tier IN ('org_starter', 'org_growth', 'org_scale', 'org_custom') THEN 'square' ELSE 'circle' END,
    verified_since = CASE WHEN v_next_tier <> 'free' THEN coalesce(verified_since, now()) ELSE verified_since END,
    affiliated_org = v_next_org,
    affiliated_org_avatar_url = v_next_org_avatar,
    is_banned = coalesce(p_is_banned, is_banned),
    ban_reason = coalesce(p_ban_reason, ban_reason),
    kz_balance = greatest(0, kz_balance + coalesce(p_kz_delta, 0))
  WHERE id = p_user_id
  RETURNING * INTO v_row;

  IF coalesce(p_kz_delta, 0) <> 0 THEN
    INSERT INTO public.wallet_transactions (user_id, title, subtitle, amount_kz, category)
    VALUES (
      p_user_id,
      CASE WHEN p_kz_delta > 0 THEN 'Admin KZ grant' ELSE 'Admin KZ adjustment' END,
      'Adjusted by Kruz team',
      p_kz_delta,
      'claims'
    );
  END IF;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    v_admin_uid, coalesce(private.current_admin_email(), ''),
    'user_update', 'profile', p_user_id::text,
    jsonb_build_object(
      'tier', v_next_tier,
      'affiliated_org', v_row.affiliated_org,
      'is_banned', v_row.is_banned,
      'kz_delta', coalesce(p_kz_delta, 0)
    )
  );

  RETURN to_jsonb(v_row);
END;
$$;

-- Backfill existing affiliated profiles with their org's profile picture
UPDATE public.profiles u
SET affiliated_org_avatar_url = (
  SELECT o.avatar_url
  FROM public.profiles o
  WHERE lower(o.handle) = lower(btrim(u.affiliated_org))
     OR lower(o.display_name) = lower(btrim(u.affiliated_org))
  ORDER BY (lower(o.handle) = lower(btrim(u.affiliated_org))) DESC
  LIMIT 1
)
WHERE coalesce(btrim(u.affiliated_org), '') <> ''
  AND lower(btrim(u.affiliated_org)) <> 'null';

-- 5. Reconcile community member counts from authoritative community_members rows
UPDATE public.communities c
SET members_count = (
  SELECT count(*)::integer
  FROM public.community_members cm
  WHERE cm.community_slug = c.slug
);

-- 6. Directory RPCs: community members & profile followers/following
CREATE OR REPLACE FUNCTION public.list_community_members(
  p_slug text,
  p_limit integer DEFAULT 50
)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT coalesce(jsonb_agg(row_to_json(t)), '[]'::jsonb)
  FROM (
    SELECT
      cm.user_id,
      cm.role,
      cm.joined_at,
      p.handle,
      p.display_name,
      p.avatar_url,
      p.avatar_shape,
      p.account_tier,
      p.affiliated_org,
      p.affiliated_org_avatar_url,
      p.campus
    FROM public.community_members cm
    JOIN public.profiles p ON p.id = cm.user_id
    WHERE lower(cm.community_slug) = lower(btrim(coalesce(p_slug, '')))
    ORDER BY
      CASE cm.role WHEN 'owner' THEN 0 WHEN 'admin' THEN 1 WHEN 'mod' THEN 2 ELSE 3 END,
      cm.joined_at ASC
    LIMIT greatest(1, least(coalesce(p_limit, 50), 200))
  ) t;
$$;

REVOKE ALL ON FUNCTION public.list_community_members(text, integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_community_members(text, integer) TO anon, authenticated;

CREATE OR REPLACE FUNCTION public.list_profile_connections(
  p_handle text,
  p_kind text DEFAULT 'followers',
  p_limit integer DEFAULT 60
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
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
        ) ELSE false END AS is_following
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
        ) ELSE false END AS is_following
      FROM public.follows f
      JOIN public.profiles p ON p.id = f.follower_id
      WHERE f.followee_id = v_target_id
      ORDER BY f.created_at DESC
      LIMIT v_lim
    ) t;
  END IF;

  RETURN v_out;
END;
$$;

REVOKE ALL ON FUNCTION public.list_profile_connections(text, text, integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_profile_connections(text, text, integer) TO anon, authenticated;
