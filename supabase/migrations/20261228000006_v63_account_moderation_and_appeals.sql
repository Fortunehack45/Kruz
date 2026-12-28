-- v63: Account suspension, temporary restriction, server-side enforcement & appeals workflow

-- 1. Extend public.profiles with structured moderation fields
ALTER TABLE public.profiles
  ADD COLUMN IF NOT EXISTS account_status text NOT NULL DEFAULT 'active',
  ADD COLUMN IF NOT EXISTS restricted_until timestamptz NULL,
  ADD COLUMN IF NOT EXISTS restriction_reason text NOT NULL DEFAULT '',
  ADD COLUMN IF NOT EXISTS restricted_features text[] NOT NULL DEFAULT '{}'::text[],
  ADD COLUMN IF NOT EXISTS suspended_at timestamptz NULL;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conname = 'profiles_account_status_check'
      AND conrelid = 'public.profiles'::regclass
  ) THEN
    ALTER TABLE public.profiles
      ADD CONSTRAINT profiles_account_status_check
      CHECK (account_status IN ('active', 'restricted', 'suspended'));
  END IF;
END $$;

UPDATE public.profiles
SET account_status = 'suspended',
    suspended_at = COALESCE(suspended_at, updated_at, now())
WHERE is_banned = true
  AND account_status = 'active';

-- 2. Harden private.handle_profile_update() to lock moderation fields and sync is_banned <-> account_status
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
  v_is_trusted_rpc boolean := coalesce(current_setting('app.kruz_trusted_profile_write', true), '') = '1';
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

  IF NOT v_is_admin AND NOT v_is_service AND NOT v_is_trusted_rpc THEN
    NEW.account_tier := OLD.account_tier;
    NEW.affiliated_org := OLD.affiliated_org;
    NEW.affiliated_org_avatar_url := OLD.affiliated_org_avatar_url;
    NEW.is_banned := OLD.is_banned;
    NEW.ban_reason := OLD.ban_reason;
    NEW.account_status := OLD.account_status;
    NEW.restricted_until := OLD.restricted_until;
    NEW.restriction_reason := OLD.restriction_reason;
    NEW.restricted_features := OLD.restricted_features;
    NEW.suspended_at := OLD.suspended_at;
    NEW.verified_since := OLD.verified_since;
    NEW.kz_balance := OLD.kz_balance;
    NEW.lifetime_earned_kz := OLD.lifetime_earned_kz;
  ELSE
    -- Synchronize legacy is_banned flag with account_status
    IF NEW.account_status = 'suspended' THEN
      NEW.is_banned := true;
      NEW.suspended_at := COALESCE(NEW.suspended_at, now());
    ELSIF NEW.is_banned = true AND NEW.account_status = 'active' AND OLD.account_status = 'active' THEN
      NEW.account_status := 'suspended';
      NEW.suspended_at := COALESCE(NEW.suspended_at, now());
    ELSIF NEW.account_status IN ('active', 'restricted') THEN
      NEW.is_banned := false;
    END IF;

    IF NEW.account_status = 'active' THEN
      NEW.restricted_until := NULL;
      NEW.restriction_reason := '';
      NEW.restricted_features := '{}'::text[];
      NEW.ban_reason := '';
      NEW.suspended_at := NULL;
    END IF;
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

-- 3. Create public.account_appeals table with strict RLS
CREATE TABLE IF NOT EXISTS public.account_appeals (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  appeal_type text NOT NULL CHECK (appeal_type IN ('suspended', 'restricted')),
  reason_snapshot text NOT NULL DEFAULT '',
  message text NOT NULL CHECK (char_length(btrim(message)) BETWEEN 10 AND 1500),
  status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'under_review', 'approved', 'rejected')),
  reviewer_id uuid NULL REFERENCES public.profiles(id) ON DELETE SET NULL,
  reviewer_note text NOT NULL DEFAULT '',
  reviewed_at timestamptz NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_account_appeals_user_created
  ON public.account_appeals (user_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_account_appeals_open_status
  ON public.account_appeals (status, created_at ASC)
  WHERE status IN ('pending', 'under_review');

ALTER TABLE public.account_appeals ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Users can view own appeals" ON public.account_appeals;
CREATE POLICY "Users can view own appeals"
  ON public.account_appeals
  FOR SELECT
  TO authenticated
  USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "Users can submit own appeals" ON public.account_appeals;
CREATE POLICY "Users can submit own appeals"
  ON public.account_appeals
  FOR INSERT
  TO authenticated
  WITH CHECK ((SELECT auth.uid()) = user_id);

REVOKE ALL ON public.account_appeals FROM PUBLIC, anon;
GRANT SELECT, INSERT ON public.account_appeals TO authenticated;
GRANT ALL ON public.account_appeals TO service_role;

-- 4. Server-side moderation enforcement helper & triggers
CREATE OR REPLACE FUNCTION private.effective_account_status(p_user_id uuid)
RETURNS text
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_status text;
  v_banned boolean;
  v_until timestamptz;
BEGIN
  IF p_user_id IS NULL THEN
    RETURN 'active';
  END IF;
  SELECT account_status, is_banned, restricted_until
    INTO v_status, v_banned, v_until
  FROM public.profiles
  WHERE id = p_user_id;
  IF NOT FOUND THEN
    RETURN 'active';
  END IF;
  IF coalesce(v_banned, false) OR v_status = 'suspended' THEN
    RETURN 'suspended';
  END IF;
  IF v_status = 'restricted' THEN
    IF v_until IS NOT NULL AND v_until <= now() THEN
      RETURN 'active';
    END IF;
    RETURN 'restricted';
  END IF;
  RETURN 'active';
END;
$$;

REVOKE ALL ON FUNCTION private.effective_account_status(uuid) FROM PUBLIC, anon, authenticated;

CREATE OR REPLACE FUNCTION private.trg_enforce_account_moderation()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_mode text := coalesce(TG_ARGV[0], 'posting');
  v_actor uuid;
  v_status text;
  v_until timestamptz;
  v_features text[];
BEGIN
  IF TG_TABLE_NAME = 'messages' THEN
    v_actor := NEW.sender_id;
  ELSE
    v_actor := NEW.author_id;
  END IF;

  IF v_actor IS NULL THEN
    RETURN NEW;
  END IF;

  SELECT
    CASE
      WHEN coalesce(is_banned, false) OR account_status = 'suspended' THEN 'suspended'
      WHEN account_status = 'restricted' AND (restricted_until IS NULL OR restricted_until > now()) THEN 'restricted'
      ELSE 'active'
    END,
    restricted_until,
    coalesce(restricted_features, '{}'::text[])
  INTO v_status, v_until, v_features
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

-- 5. Owner & public moderation RPCs
CREATE OR REPLACE FUNCTION public.get_my_account_moderation_status()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_prof public.profiles%rowtype;
  v_appeal jsonb := NULL;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_authenticated');
  END IF;

  SELECT * INTO v_prof FROM public.profiles WHERE id = v_uid;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'profile_not_found');
  END IF;

  -- Auto-expire temporary restriction when past restricted_until
  IF v_prof.account_status = 'restricted' AND v_prof.restricted_until IS NOT NULL AND v_prof.restricted_until <= now() THEN
    PERFORM set_config('app.kruz_trusted_profile_write', '1', true);
    UPDATE public.profiles
    SET account_status = 'active',
        is_banned = false,
        restricted_until = NULL,
        restriction_reason = '',
        restricted_features = '{}'::text[],
        ban_reason = '',
        suspended_at = NULL
    WHERE id = v_uid
    RETURNING * INTO v_prof;
  END IF;

  SELECT jsonb_build_object(
    'id', a.id,
    'appeal_type', a.appeal_type,
    'message', a.message,
    'status', a.status,
    'reviewer_note', a.reviewer_note,
    'reviewed_at', a.reviewed_at,
    'created_at', a.created_at
  )
  INTO v_appeal
  FROM public.account_appeals a
  WHERE a.user_id = v_uid
  ORDER BY a.created_at DESC
  LIMIT 1;

  RETURN jsonb_build_object(
    'ok', true,
    'account_status', CASE WHEN coalesce(v_prof.is_banned, false) THEN 'suspended' ELSE coalesce(v_prof.account_status, 'active') END,
    'is_banned', coalesce(v_prof.is_banned, false) OR coalesce(v_prof.account_status, 'active') = 'suspended',
    'ban_reason', coalesce(v_prof.ban_reason, ''),
    'restriction_reason', coalesce(v_prof.restriction_reason, ''),
    'restricted_until', v_prof.restricted_until,
    'restricted_features', coalesce(v_prof.restricted_features, '{}'::text[]),
    'suspended_at', v_prof.suspended_at,
    'latest_appeal', v_appeal
  );
END;
$$;

REVOKE ALL ON FUNCTION public.get_my_account_moderation_status() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_my_account_moderation_status() TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.submit_account_appeal(p_message text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean text := btrim(coalesce(p_message, ''));
  v_status text;
  v_reason text;
  v_row public.account_appeals%rowtype;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Please sign in to submit an appeal';
  END IF;
  IF char_length(v_clean) < 10 THEN
    RAISE EXCEPTION 'Please write at least 10 characters explaining your appeal';
  END IF;
  IF char_length(v_clean) > 1500 THEN
    RAISE EXCEPTION 'Appeal message must be 1,500 characters or fewer';
  END IF;

  SELECT
    CASE
      WHEN coalesce(is_banned, false) OR account_status = 'suspended' THEN 'suspended'
      WHEN account_status = 'restricted' AND (restricted_until IS NULL OR restricted_until > now()) THEN 'restricted'
      ELSE 'active'
    END,
    CASE
      WHEN coalesce(is_banned, false) OR account_status = 'suspended' THEN coalesce(ban_reason, '')
      ELSE coalesce(restriction_reason, '')
    END
  INTO v_status, v_reason
  FROM public.profiles
  WHERE id = v_uid;

  IF v_status = 'active' THEN
    RAISE EXCEPTION 'Your account is currently active and does not need an appeal';
  END IF;

  IF EXISTS (
    SELECT 1 FROM public.account_appeals
    WHERE user_id = v_uid AND status IN ('pending', 'under_review')
  ) THEN
    RAISE EXCEPTION 'You already have an appeal under review';
  END IF;

  INSERT INTO public.account_appeals (user_id, appeal_type, reason_snapshot, message, status)
  VALUES (v_uid, v_status, v_reason, v_clean, 'pending')
  RETURNING * INTO v_row;

  RETURN jsonb_build_object(
    'ok', true,
    'appeal', jsonb_build_object(
      'id', v_row.id,
      'appeal_type', v_row.appeal_type,
      'message', v_row.message,
      'status', v_row.status,
      'reviewer_note', v_row.reviewer_note,
      'reviewed_at', v_row.reviewed_at,
      'created_at', v_row.created_at
    )
  );
END;
$$;

REVOKE ALL ON FUNCTION public.submit_account_appeal(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.submit_account_appeal(text) TO authenticated, service_role;

-- 6. Update get_profile_relationship & toggle_follow (never leak private ban/restriction reason!)
CREATE OR REPLACE FUNCTION public.get_profile_relationship(p_target_handle text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean text := lower(btrim(regexp_replace(coalesce(p_target_handle, ''), '^@', '')));
  v_target record;
  v_eff_status text := 'active';
  v_is_following boolean := false;
  v_follows_me boolean := false;
  v_notif_mode text := 'off';
  v_followers int := 0;
  v_following int := 0;
BEGIN
  SELECT id, followers_count, following_count, account_status, is_banned, restricted_until, restricted_features
    INTO v_target
  FROM public.profiles
  WHERE lower(handle) = v_clean
  LIMIT 1;

  IF NOT FOUND THEN
    RETURN jsonb_build_object(
      'found', false,
      'following', false,
      'follows_me', false,
      'notif_mode', 'off',
      'followers_count', 0,
      'following_count', 0,
      'account_status', 'active',
      'is_banned', false,
      'restricted_until', NULL,
      'restricted_features', '[]'::jsonb
    );
  END IF;

  v_eff_status := CASE
    WHEN coalesce(v_target.is_banned, false) OR v_target.account_status = 'suspended' THEN 'suspended'
    WHEN v_target.account_status = 'restricted' AND (v_target.restricted_until IS NULL OR v_target.restricted_until > now()) THEN 'restricted'
    ELSE 'active'
  END;

  IF v_eff_status = 'suspended' THEN
    RETURN jsonb_build_object(
      'found', true,
      'target_id', v_target.id,
      'following', false,
      'follows_me', false,
      'notif_mode', 'off',
      'followers_count', 0,
      'following_count', 0,
      'account_status', 'suspended',
      'is_banned', true,
      'restricted_until', NULL,
      'restricted_features', '[]'::jsonb
    );
  END IF;

  SELECT count(*)::int INTO v_followers FROM public.follows WHERE followee_id = v_target.id;
  SELECT count(*)::int INTO v_following FROM public.follows WHERE follower_id = v_target.id;

  IF v_uid IS NOT NULL THEN
    v_is_following := EXISTS (SELECT 1 FROM public.follows WHERE follower_id = v_uid AND followee_id = v_target.id);
    v_follows_me := EXISTS (SELECT 1 FROM public.follows WHERE follower_id = v_target.id AND followee_id = v_uid);
    SELECT coalesce(mode, 'all_posts') INTO v_notif_mode
    FROM public.post_notification_subscriptions
    WHERE subscriber_id = v_uid AND author_id = v_target.id
    LIMIT 1;
    IF NOT FOUND THEN v_notif_mode := 'off'; END IF;
  END IF;

  RETURN jsonb_build_object(
    'found', true,
    'target_id', v_target.id,
    'following', v_is_following,
    'follows_me', v_follows_me,
    'notif_mode', coalesce(v_notif_mode, 'off'),
    'followers_count', v_followers,
    'following_count', v_following,
    'account_status', v_eff_status,
    'is_banned', false,
    'restricted_until', CASE WHEN v_eff_status = 'restricted' THEN v_target.restricted_until ELSE NULL END,
    'restricted_features', CASE WHEN v_eff_status = 'restricted' THEN to_jsonb(coalesce(v_target.restricted_features, '{}'::text[])) ELSE '[]'::jsonb END
  );
END;
$$;

CREATE OR REPLACE FUNCTION public.toggle_follow(p_target_handle text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean text := lower(btrim(regexp_replace(coalesce(p_target_handle, ''), '^@', '')));
  v_target_id uuid;
  v_target_suspended boolean := false;
  v_now_following boolean;
  v_followers int;
  v_following int;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  SELECT id, (coalesce(is_banned, false) OR account_status = 'suspended')
    INTO v_target_id, v_target_suspended
  FROM public.profiles
  WHERE lower(handle) = v_clean
  LIMIT 1;
  IF v_target_id IS NULL THEN RAISE EXCEPTION 'Account @% not found', v_clean; END IF;
  IF v_target_id = v_uid THEN RAISE EXCEPTION 'You cannot follow yourself'; END IF;

  IF EXISTS (SELECT 1 FROM public.follows WHERE follower_id = v_uid AND followee_id = v_target_id) THEN
    DELETE FROM public.follows WHERE follower_id = v_uid AND followee_id = v_target_id;
    v_now_following := false;
  ELSE
    IF v_target_suspended THEN
      RAISE EXCEPTION 'This account is suspended';
    END IF;
    INSERT INTO public.follows (follower_id, followee_id) VALUES (v_uid, v_target_id) ON CONFLICT DO NOTHING;
    v_now_following := true;
  END IF;

  SELECT count(*)::int INTO v_followers FROM public.follows WHERE followee_id = v_target_id;
  SELECT count(*)::int INTO v_following FROM public.follows WHERE follower_id = v_uid;

  UPDATE public.profiles SET followers_count = v_followers WHERE id = v_target_id;
  UPDATE public.profiles SET following_count = v_following WHERE id = v_uid;

  RETURN jsonb_build_object(
    'following', v_now_following,
    'followers_count', v_followers,
    'following_count', v_following,
    'target_id', v_target_id
  );
END;
$$;

-- 7. Update admin_list_users & admin_update_user (drop legacy 7-arg signature to prevent PGRST203)
CREATE OR REPLACE FUNCTION public.admin_list_users(p_query text, p_limit integer)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_q text := lower(btrim(coalesce(p_query, '')));
  v_lim int := least(greatest(coalesce(p_limit, 50), 1), 100);
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  RETURN coalesce((
    SELECT jsonb_agg(
      jsonb_build_object(
        'id', p.id,
        'handle', p.handle,
        'display_name', p.display_name,
        'email', u.email,
        'campus', p.campus,
        'avatar_url', p.avatar_url,
        'avatar_shape', p.avatar_shape,
        'account_tier', p.account_tier,
        'affiliated_org', p.affiliated_org,
        'kz_balance', p.kz_balance,
        'followers_count', p.followers_count,
        'is_banned', p.is_banned,
        'ban_reason', p.ban_reason,
        'account_status', CASE WHEN coalesce(p.is_banned, false) THEN 'suspended' ELSE coalesce(p.account_status, 'active') END,
        'restricted_until', p.restricted_until,
        'restriction_reason', coalesce(p.restriction_reason, ''),
        'restricted_features', coalesce(p.restricted_features, '{}'::text[]),
        'suspended_at', p.suspended_at,
        'created_at', p.created_at
      )
      ORDER BY p.created_at DESC
    )
    FROM (
      SELECT *
      FROM public.profiles
      WHERE v_q = '' OR lower(handle) LIKE '%' || v_q || '%' OR lower(display_name) LIKE '%' || v_q || '%' OR lower(campus) LIKE '%' || v_q || '%'
      ORDER BY created_at DESC
      LIMIT v_lim
    ) p
    LEFT JOIN auth.users u ON u.id = p.id
  ), '[]'::jsonb);
END;
$$;
REVOKE ALL ON FUNCTION public.admin_list_users(text, int) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_list_users(text, int) TO authenticated;

DROP FUNCTION IF EXISTS public.admin_update_user(uuid, text, text, boolean, boolean, text, numeric);

CREATE OR REPLACE FUNCTION public.admin_update_user(
  p_user_id uuid,
  p_account_tier text DEFAULT NULL,
  p_affiliated_org text DEFAULT NULL,
  p_clear_affiliation boolean DEFAULT false,
  p_is_banned boolean DEFAULT NULL,
  p_ban_reason text DEFAULT NULL,
  p_kz_delta numeric DEFAULT 0,
  p_account_status text DEFAULT NULL,
  p_restricted_until timestamptz DEFAULT NULL,
  p_restriction_reason text DEFAULT NULL,
  p_restricted_features text[] DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin_uid uuid := (SELECT auth.uid());
  v_row public.profiles%rowtype;
  v_prev_status text;
  v_next_tier text;
  v_next_org text;
  v_next_org_avatar text;
  v_next_status text;
  v_next_banned boolean;
  v_next_ban_reason text;
  v_next_until timestamptz;
  v_next_rest_reason text;
  v_next_features text[];
  v_next_suspended_at timestamptz;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  SELECT * INTO v_row FROM public.profiles WHERE id = p_user_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'User not found'; END IF;

  v_prev_status := CASE WHEN coalesce(v_row.is_banned, false) THEN 'suspended' ELSE coalesce(v_row.account_status, 'active') END;

  IF p_account_tier IS NOT NULL AND p_account_tier NOT IN ('free', 'premium', 'premium_pro', 'gov_school', 'org_starter', 'org_growth', 'org_scale', 'org_custom') THEN
    RAISE EXCEPTION 'Invalid tier';
  END IF;
  IF p_account_status IS NOT NULL AND p_account_status NOT IN ('active', 'restricted', 'suspended') THEN
    RAISE EXCEPTION 'Invalid account status';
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

  -- Determine next moderation state (supports both new p_account_status and legacy p_is_banned)
  IF p_account_status IS NOT NULL THEN
    v_next_status := p_account_status;
  ELSIF p_is_banned IS NOT NULL THEN
    v_next_status := CASE WHEN p_is_banned THEN 'suspended' ELSE 'active' END;
  ELSE
    v_next_status := v_prev_status;
  END IF;

  IF v_next_status = 'suspended' THEN
    v_next_banned := true;
    v_next_ban_reason := coalesce(p_ban_reason, v_row.ban_reason, '');
    v_next_until := NULL;
    v_next_rest_reason := '';
    v_next_features := '{}'::text[];
    v_next_suspended_at := coalesce(v_row.suspended_at, now());
  ELSIF v_next_status = 'restricted' THEN
    v_next_banned := false;
    v_next_ban_reason := '';
    v_next_until := p_restricted_until;
    v_next_rest_reason := coalesce(p_restriction_reason, v_row.restriction_reason, '');
    v_next_features := coalesce(p_restricted_features, v_row.restricted_features, ARRAY['posting']::text[]);
    v_next_suspended_at := NULL;
  ELSE
    v_next_banned := false;
    v_next_ban_reason := '';
    v_next_until := NULL;
    v_next_rest_reason := '';
    v_next_features := '{}'::text[];
    v_next_suspended_at := NULL;
  END IF;

  UPDATE public.profiles SET
    account_tier = v_next_tier,
    avatar_shape = CASE WHEN v_next_tier IN ('org_starter', 'org_growth', 'org_scale', 'org_custom') THEN 'square' ELSE 'circle' END,
    verified_since = CASE WHEN v_next_tier <> 'free' THEN coalesce(verified_since, now()) ELSE verified_since END,
    affiliated_org = v_next_org,
    affiliated_org_avatar_url = v_next_org_avatar,
    account_status = v_next_status,
    is_banned = v_next_banned,
    ban_reason = v_next_ban_reason,
    restricted_until = v_next_until,
    restriction_reason = v_next_rest_reason,
    restricted_features = v_next_features,
    suspended_at = v_next_suspended_at,
    kz_balance = greatest(0, kz_balance + coalesce(p_kz_delta, 0))
  WHERE id = p_user_id
  RETURNING * INTO v_row;

  IF v_next_status IS DISTINCT FROM v_prev_status THEN
    IF v_next_status = 'suspended' THEN
      PERFORM private.enqueue_kruz_notification(
        p_user_id, NULL, 'account',
        'Account suspended',
        CASE WHEN v_next_ban_reason <> '' THEN v_next_ban_reason ELSE 'Your account has been suspended for violating the Kruz Rules.' END,
        'profile', NULL, 'kruz_account',
        jsonb_build_object('account_status', 'suspended', 'actor_name', 'Kruz Safety')
      );
    ELSIF v_next_status = 'restricted' THEN
      PERFORM private.enqueue_kruz_notification(
        p_user_id, NULL, 'account',
        'Account temporarily restricted',
        CASE WHEN v_next_rest_reason <> '' THEN v_next_rest_reason ELSE 'Some features on your account are temporarily limited.' END,
        'profile', NULL, 'kruz_account',
        jsonb_build_object('account_status', 'restricted', 'actor_name', 'Kruz Safety')
      );
    ELSIF v_next_status = 'active' AND v_prev_status IN ('restricted', 'suspended') THEN
      PERFORM private.enqueue_kruz_notification(
        p_user_id, NULL, 'account',
        'Account restored',
        'Your Kruz account is active again with full access.',
        'profile', NULL, 'kruz_account',
        jsonb_build_object('account_status', 'active', 'actor_name', 'Kruz Safety')
      );
    END IF;
  END IF;

  IF coalesce(p_kz_delta, 0) <> 0 THEN
    INSERT INTO public.wallet_transactions (user_id, title, subtitle, amount_kz, category)
    VALUES (
      p_user_id,
      CASE WHEN p_kz_delta > 0 THEN 'Admin KZ grant' ELSE 'Admin KZ adjustment' END,
      'Adjusted by Kruz team',
      p_kz_delta,
      'claims'
    );

    IF p_kz_delta > 0 THEN
      PERFORM private.enqueue_kruz_notification(
        p_user_id, NULL, 'kz_reward',
        '+' || round(p_kz_delta, 2)::text || ' KZ Bonus Credited',
        'Granted to your Kruz Points wallet.',
        'wallet', NULL, 'kruz_account',
        jsonb_strip_nulls(jsonb_build_object(
          'tx_type', 'kz_reward',
          'amount_kz', round(p_kz_delta, 2),
          'actor_name', 'Kruz Rewards'
        ))
      );
    END IF;
  END IF;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    v_admin_uid, coalesce(private.current_admin_email(), ''),
    'user_update', 'profile', p_user_id::text,
    jsonb_build_object(
      'tier', v_next_tier,
      'affiliated_org', v_row.affiliated_org,
      'account_status', v_row.account_status,
      'is_banned', v_row.is_banned,
      'restricted_until', v_row.restricted_until,
      'restricted_features', v_row.restricted_features,
      'kz_delta', coalesce(p_kz_delta, 0)
    )
  );

  RETURN to_jsonb(v_row);
END;
$$;
REVOKE ALL ON FUNCTION public.admin_update_user(uuid, text, text, boolean, boolean, text, numeric, text, timestamptz, text, text[]) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_update_user(uuid, text, text, boolean, boolean, text, numeric, text, timestamptz, text, text[]) TO authenticated;

-- 8. Admin appeals queue RPCs
CREATE OR REPLACE FUNCTION public.admin_list_appeals(p_status text DEFAULT NULL)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_status text := nullif(btrim(coalesce(p_status, '')), '');
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  RETURN coalesce((
    SELECT jsonb_agg(
      jsonb_build_object(
        'id', a.id,
        'user_id', a.user_id,
        'handle', p.handle,
        'display_name', p.display_name,
        'avatar_url', p.avatar_url,
        'account_status', CASE WHEN coalesce(p.is_banned, false) THEN 'suspended' ELSE coalesce(p.account_status, 'active') END,
        'appeal_type', a.appeal_type,
        'reason_snapshot', a.reason_snapshot,
        'message', a.message,
        'status', a.status,
        'reviewer_note', a.reviewer_note,
        'reviewed_at', a.reviewed_at,
        'created_at', a.created_at
      )
      ORDER BY CASE WHEN a.status IN ('pending', 'under_review') THEN 0 ELSE 1 END, a.created_at ASC
    )
    FROM public.account_appeals a
    JOIN public.profiles p ON p.id = a.user_id
    WHERE v_status IS NULL OR v_status = 'all' OR a.status = v_status
  ), '[]'::jsonb);
END;
$$;
REVOKE ALL ON FUNCTION public.admin_list_appeals(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_list_appeals(text) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_review_appeal(
  p_appeal_id uuid,
  p_decision text,
  p_reviewer_note text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin_uid uuid := (SELECT auth.uid());
  v_dec text := lower(btrim(coalesce(p_decision, '')));
  v_note text := btrim(coalesce(p_reviewer_note, ''));
  v_app public.account_appeals%rowtype;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  IF v_dec NOT IN ('approved', 'rejected', 'under_review') THEN
    RAISE EXCEPTION 'Decision must be approved, rejected, or under_review';
  END IF;

  SELECT * INTO v_app FROM public.account_appeals WHERE id = p_appeal_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'Appeal not found'; END IF;

  UPDATE public.account_appeals
  SET status = v_dec,
      reviewer_id = v_admin_uid,
      reviewer_note = v_note,
      reviewed_at = CASE WHEN v_dec IN ('approved', 'rejected') THEN now() ELSE NULL END
  WHERE id = p_appeal_id
  RETURNING * INTO v_app;

  IF v_dec = 'approved' THEN
    UPDATE public.profiles
    SET account_status = 'active',
        is_banned = false,
        ban_reason = '',
        restriction_reason = '',
        restricted_until = NULL,
        restricted_features = '{}'::text[],
        suspended_at = NULL
    WHERE id = v_app.user_id;

    PERFORM private.enqueue_kruz_notification(
      v_app.user_id, NULL, 'account',
      'Your appeal was approved',
      CASE WHEN v_note <> '' THEN v_note ELSE 'Your Kruz account has been restored with full access.' END,
      'profile', NULL, 'kruz_account',
      jsonb_build_object('account_status', 'active', 'appeal_id', v_app.id, 'actor_name', 'Kruz Safety')
    );
  ELSIF v_dec = 'rejected' THEN
    PERFORM private.enqueue_kruz_notification(
      v_app.user_id, NULL, 'account',
      'Appeal update',
      CASE WHEN v_note <> '' THEN v_note ELSE 'After review, the current action on your account remains in place.' END,
      'profile', NULL, 'kruz_account',
      jsonb_build_object('appeal_id', v_app.id, 'appeal_status', 'rejected', 'actor_name', 'Kruz Safety')
    );
  END IF;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    v_admin_uid, coalesce(private.current_admin_email(), ''),
    'appeal_' || v_dec, 'account_appeal', v_app.id::text,
    jsonb_build_object('user_id', v_app.user_id, 'decision', v_dec, 'note', v_note)
  );

  RETURN jsonb_build_object('ok', true, 'id', v_app.id, 'status', v_app.status);
END;
$$;
REVOKE ALL ON FUNCTION public.admin_review_appeal(uuid, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_review_appeal(uuid, text, text) TO authenticated;

NOTIFY pgrst, 'reload schema';
