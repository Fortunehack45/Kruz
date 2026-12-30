-- v84: Enforce affiliate badge rules:
-- 1. Only Premium or above accounts (account_tier <> 'free') can be given or hold an affiliate badge.
-- 2. A user can only be affiliated with ONE organization at a time (partial unique index + RPC guards).
-- 3. Automatically clean up affiliations when downgraded to 'free' or cleared, and add leave_org_affiliation().

-- 1. Backfill any invalid/duplicate data before adding constraints
UPDATE public.profiles
   SET affiliated_org = NULL,
       affiliated_org_avatar_url = NULL
 WHERE coalesce(account_tier, 'free') = 'free'
   AND (affiliated_org IS NOT NULL OR affiliated_org_avatar_url IS NOT NULL);

DELETE FROM public.organization_affiliations a
 USING public.profiles p
 WHERE p.id = a.member_id
   AND coalesce(p.account_tier, 'free') = 'free';

DELETE FROM public.organization_affiliations a
 USING (
   SELECT id
   FROM (
     SELECT id,
            row_number() OVER (PARTITION BY member_id ORDER BY created_at DESC, id DESC) AS rn
     FROM public.organization_affiliations
     WHERE status = 'accepted'
   ) ranked
   WHERE ranked.rn > 1
 ) dup
 WHERE a.id = dup.id;

-- 2. Table constraint: affiliation requires Premium or above
ALTER TABLE public.profiles
  DROP CONSTRAINT IF EXISTS profiles_affiliate_requires_premium_check;

ALTER TABLE public.profiles
  ADD CONSTRAINT profiles_affiliate_requires_premium_check
  CHECK (
    affiliated_org IS NULL
    OR account_tier IN ('premium', 'premium_pro', 'gov_school', 'org_starter', 'org_growth', 'org_scale', 'org_custom')
  );

-- 3. Partial unique index: at most ONE accepted organization affiliation per user
CREATE UNIQUE INDEX IF NOT EXISTS uq_org_affiliations_one_accepted_per_member
  ON public.organization_affiliations (member_id)
  WHERE status = 'accepted';

-- 4. Trigger update: force affiliated_org = NULL for 'free' tier AFTER account_tier is finalized
CREATE OR REPLACE FUNCTION private.handle_profile_update()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_is_admin boolean := private.is_kruz_admin();
  v_is_service boolean := coalesce(current_setting('request.jwt.claim.role', true), '') = 'service_role'
                          OR (SELECT auth.uid()) IS NULL;
  v_is_trusted_rpc boolean := coalesce(current_setting('app.kruz_trusted_profile_write', true), '') = '1';
  v_clean_org text;
BEGIN
  IF TG_OP = 'INSERT' THEN
    IF NEW.handle IS NOT NULL THEN
      NEW.handle := lower(btrim(NEW.handle));
    END IF;
    IF NEW.pass_finish IS NULL OR NEW.pass_finish NOT IN ('flame', 'obsidian', 'chalk') THEN
      NEW.pass_finish := 'flame';
    END IF;
    IF coalesce(NEW.account_tier, 'free') NOT IN ('org_starter', 'org_growth', 'org_scale', 'org_custom') THEN
      NEW.avatar_shape := 'circle';
    ELSIF NEW.avatar_shape IS NULL OR NEW.avatar_shape NOT IN ('circle', 'square') THEN
      NEW.avatar_shape := 'circle';
    END IF;
    IF coalesce(NEW.account_tier, 'free') = 'free' THEN
      NEW.affiliated_org := NULL;
      NEW.affiliated_org_avatar_url := NULL;
    ELSE
      v_clean_org := nullif(btrim(coalesce(NEW.affiliated_org, '')), '');
      IF v_clean_org IS NOT NULL AND lower(v_clean_org) <> 'null' THEN
        SELECT p.avatar_url INTO NEW.affiliated_org_avatar_url
        FROM public.profiles p
        WHERE lower(p.handle) = lower(v_clean_org)
           OR lower(p.display_name) = lower(v_clean_org)
        ORDER BY (lower(p.handle) = lower(v_clean_org)) DESC
        LIMIT 1;
      ELSE
        NEW.affiliated_org := NULL;
        NEW.affiliated_org_avatar_url := NULL;
      END IF;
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

  -- Enforce org-only square profile frame AFTER account_tier is finalized
  IF coalesce(NEW.account_tier, 'free') NOT IN ('org_starter', 'org_growth', 'org_scale', 'org_custom') THEN
    NEW.avatar_shape := 'circle';
  ELSIF NEW.avatar_shape IS NULL OR NEW.avatar_shape NOT IN ('circle', 'square') THEN
    NEW.avatar_shape := 'circle';
  END IF;

  -- Normalize pass_finish safely
  IF NEW.pass_finish IS NULL OR NEW.pass_finish NOT IN ('flame', 'obsidian', 'chalk') THEN
    NEW.pass_finish := COALESCE(OLD.pass_finish, 'flame');
  END IF;

  -- Enforce Premium-or-above rule for affiliation AFTER account_tier is finalized
  IF coalesce(NEW.account_tier, 'free') = 'free' THEN
    NEW.affiliated_org := NULL;
    NEW.affiliated_org_avatar_url := NULL;
  ELSE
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
$function$;

-- 5. Cleanup trigger for organization_affiliations when tier drops to free or affiliation is cleared
CREATE OR REPLACE FUNCTION private.cleanup_cleared_org_affiliations()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
BEGIN
  IF coalesce(NEW.account_tier, 'free') = 'free' OR NEW.affiliated_org IS NULL THEN
    DELETE FROM public.organization_affiliations
     WHERE member_id = NEW.id;
  END IF;
  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_cleanup_cleared_org_affiliations ON public.profiles;
CREATE TRIGGER trg_cleanup_cleared_org_affiliations
  AFTER UPDATE OF account_tier, affiliated_org ON public.profiles
  FOR EACH ROW
  WHEN (coalesce(NEW.account_tier, 'free') = 'free' OR NEW.affiliated_org IS NULL)
  EXECUTE FUNCTION private.cleanup_cleared_org_affiliations();

-- 6. Hardened invite_org_affiliate: org-only inviter, Premium+ target, single-org rule
CREATE OR REPLACE FUNCTION public.invite_org_affiliate(p_handle text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_org_id uuid := (SELECT auth.uid());
  v_org record;
  v_member record;
  v_clean text;
BEGIN
  IF v_org_id IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;

  SELECT id, display_name, handle, account_tier
    INTO v_org
    FROM public.profiles
   WHERE id = v_org_id;

  IF NOT FOUND OR coalesce(v_org.account_tier, 'free') NOT IN ('org_starter', 'org_growth', 'org_scale', 'org_custom') THEN
    RAISE EXCEPTION 'Only verified organization accounts can invite affiliates';
  END IF;

  v_clean := lower(btrim(regexp_replace(coalesce(p_handle, ''), '^@', '')));
  IF v_clean = '' THEN RAISE EXCEPTION 'Enter a valid @username'; END IF;

  SELECT id, display_name, handle, avatar_url, account_tier, affiliated_org
    INTO v_member
    FROM public.profiles
   WHERE lower(handle) = v_clean
   LIMIT 1;

  IF NOT FOUND THEN RAISE EXCEPTION 'User @% not found', v_clean; END IF;
  IF v_member.id = v_org_id THEN RAISE EXCEPTION 'You cannot invite your own organization'; END IF;

  IF coalesce(v_member.account_tier, 'free') = 'free' THEN
    RAISE EXCEPTION 'Only Premium or higher accounts can receive an affiliate badge';
  END IF;

  IF EXISTS (
    SELECT 1
      FROM public.organization_affiliations
     WHERE member_id = v_member.id
       AND status = 'accepted'
       AND org_id <> v_org_id
  ) OR (
    coalesce(btrim(v_member.affiliated_org), '') <> ''
    AND lower(btrim(v_member.affiliated_org)) NOT IN (
      lower(coalesce(v_org.display_name, '')),
      lower(coalesce(v_org.handle, ''))
    )
  ) THEN
    RAISE EXCEPTION 'User @% is already affiliated with another organization. A user can only be affiliated with one account.', v_member.handle;
  END IF;

  INSERT INTO public.organization_affiliations (org_id, member_id, org_name, org_monogram, status)
  VALUES (
    v_org_id,
    v_member.id,
    coalesce(nullif(v_org.display_name, ''), v_org.handle),
    upper(left(coalesce(nullif(v_org.display_name, ''), v_org.handle), 2)),
    'pending'
  )
  ON CONFLICT (org_id, member_id) DO UPDATE SET
    status = CASE WHEN public.organization_affiliations.status = 'accepted' THEN 'accepted' ELSE 'pending' END,
    org_name = excluded.org_name;

  INSERT INTO public.notifications (user_id, actor_id, kind, title, body, entity_type, entity_id)
  VALUES (
    v_member.id,
    v_org_id,
    'affiliate',
    coalesce(nullif(v_org.display_name, ''), '@' || v_org.handle) || ' invited you to affiliate',
    'Accept to display their official organization badge on your profile.',
    'organization',
    v_org_id::text
  );

  RETURN jsonb_build_object(
    'ok', true,
    'member_id', v_member.id,
    'handle', v_member.handle,
    'display_name', v_member.display_name,
    'status', 'pending'
  );
END;
$function$;

-- 7. Hardened respond_org_affiliate_invite: Premium+ check & strictly one org per user
CREATE OR REPLACE FUNCTION public.respond_org_affiliate_invite(p_org_id uuid, p_accept boolean)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_aff record;
  v_me record;
  v_org record;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;

  SELECT * INTO v_aff
    FROM public.organization_affiliations
   WHERE org_id = p_org_id AND member_id = v_uid
   LIMIT 1;
  IF NOT FOUND THEN RAISE EXCEPTION 'Affiliation invite not found'; END IF;

  IF p_accept THEN
    SELECT account_tier, affiliated_org INTO v_me FROM public.profiles WHERE id = v_uid;
    IF coalesce(v_me.account_tier, 'free') = 'free' THEN
      DELETE FROM public.organization_affiliations WHERE id = v_aff.id;
      RAISE EXCEPTION 'Only Premium or higher accounts can hold an affiliate badge';
    END IF;

    SELECT display_name, handle, avatar_url INTO v_org FROM public.profiles WHERE id = p_org_id;

    IF EXISTS (
      SELECT 1
        FROM public.organization_affiliations
       WHERE member_id = v_uid
         AND status = 'accepted'
         AND org_id <> p_org_id
    ) OR (
      coalesce(btrim(v_me.affiliated_org), '') <> ''
      AND lower(btrim(v_me.affiliated_org)) NOT IN (
        lower(coalesce(v_org.display_name, '')),
        lower(coalesce(v_org.handle, ''))
      )
    ) THEN
      RAISE EXCEPTION 'You can only be affiliated with one organization at a time. Remove your current affiliation first.';
    END IF;

    UPDATE public.organization_affiliations SET status = 'accepted' WHERE id = v_aff.id;
    DELETE FROM public.organization_affiliations
     WHERE member_id = v_uid
       AND status = 'pending'
       AND id <> v_aff.id;

    PERFORM set_config('app.kruz_trusted_profile_write', '1', true);
    UPDATE public.profiles
       SET affiliated_org = v_aff.org_name,
           affiliated_org_avatar_url = v_org.avatar_url
     WHERE id = v_uid;
    PERFORM set_config('app.kruz_trusted_profile_write', '0', true);

    RETURN jsonb_build_object(
      'ok', true,
      'status', 'accepted',
      'org_name', v_aff.org_name,
      'org_avatar_url', v_org.avatar_url
    );
  ELSE
    DELETE FROM public.organization_affiliations WHERE id = v_aff.id;
    RETURN jsonb_build_object('ok', true, 'status', 'declined');
  END IF;
END;
$function$;

-- 8. Allow a user to leave their single affiliation cleanly
CREATE OR REPLACE FUNCTION public.leave_org_affiliation()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  DELETE FROM public.organization_affiliations WHERE member_id = v_uid;
  PERFORM set_config('app.kruz_trusted_profile_write', '1', true);
  UPDATE public.profiles
     SET affiliated_org = NULL,
         affiliated_org_avatar_url = NULL
   WHERE id = v_uid;
  PERFORM set_config('app.kruz_trusted_profile_write', '0', true);
  RETURN jsonb_build_object('ok', true);
END;
$function$;

GRANT EXECUTE ON FUNCTION public.leave_org_affiliation() TO authenticated;

-- 9. Update admin_update_user to enforce Premium+ affiliation, single org consistency,
--    and preserve an existing org account's chosen circle vs square frame
CREATE OR REPLACE FUNCTION public.admin_update_user(
  p_user_id uuid,
  p_account_tier text DEFAULT NULL::text,
  p_affiliated_org text DEFAULT NULL::text,
  p_clear_affiliation boolean DEFAULT false,
  p_is_banned boolean DEFAULT NULL::boolean,
  p_ban_reason text DEFAULT NULL::text,
  p_kz_delta numeric DEFAULT 0,
  p_account_status text DEFAULT NULL::text,
  p_restricted_until timestamp with time zone DEFAULT NULL::timestamp with time zone,
  p_restriction_reason text DEFAULT NULL::text,
  p_restricted_features text[] DEFAULT NULL::text[]
)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_admin_uid uuid := (SELECT auth.uid());
  v_row public.profiles%rowtype;
  v_prev_status text;
  v_next_tier text;
  v_next_org text;
  v_next_org_avatar text;
  v_matched_org_id uuid;
  v_next_status text;
  v_next_banned boolean;
  v_next_ban_reason text;
  v_next_until timestamptz;
  v_next_rest_reason text;
  v_next_features text[];
  v_next_suspended_at timestamptz;
  v_was_org boolean;
  v_is_org boolean;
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
  v_was_org := coalesce(v_row.account_tier, 'free') IN ('org_starter', 'org_growth', 'org_scale', 'org_custom');
  v_is_org := v_next_tier IN ('org_starter', 'org_growth', 'org_scale', 'org_custom');

  IF p_clear_affiliation THEN
    v_next_org := NULL;
    v_next_org_avatar := NULL;
  ELSIF p_affiliated_org IS NOT NULL THEN
    v_next_org := nullif(btrim(p_affiliated_org), '');
    IF v_next_org IS NOT NULL THEN
      IF v_next_tier = 'free' THEN
        RAISE EXCEPTION 'Only Premium or higher accounts can receive an affiliate badge';
      END IF;
      SELECT p.id, p.avatar_url INTO v_matched_org_id, v_next_org_avatar
        FROM public.profiles p
       WHERE lower(p.handle) = lower(v_next_org) OR lower(p.display_name) = lower(v_next_org)
       ORDER BY (lower(p.handle) = lower(v_next_org)) DESC
       LIMIT 1;
    ELSE
      v_next_org_avatar := NULL;
    END IF;
  ELSE
    IF v_next_tier = 'free' THEN
      v_next_org := NULL;
      v_next_org_avatar := NULL;
    ELSE
      v_next_org := v_row.affiliated_org;
      v_next_org_avatar := v_row.affiliated_org_avatar_url;
    END IF;
  END IF;

  v_next_status := coalesce(p_account_status, CASE WHEN p_is_banned IS NULL THEN v_prev_status WHEN p_is_banned THEN 'suspended' ELSE 'active' END);
  IF v_next_status = 'suspended' THEN
    v_next_banned := true; v_next_ban_reason := coalesce(p_ban_reason, v_row.ban_reason, '');
    v_next_until := NULL; v_next_rest_reason := ''; v_next_features := '{}'::text[]; v_next_suspended_at := coalesce(v_row.suspended_at, now());
  ELSIF v_next_status = 'restricted' THEN
    v_next_banned := false; v_next_ban_reason := ''; v_next_until := p_restricted_until;
    v_next_rest_reason := coalesce(p_restriction_reason, v_row.restriction_reason, '');
    v_next_features := coalesce(p_restricted_features, v_row.restricted_features, ARRAY['posting']::text[]); v_next_suspended_at := NULL;
  ELSE
    v_next_banned := false; v_next_ban_reason := ''; v_next_until := NULL;
    v_next_rest_reason := ''; v_next_features := '{}'::text[]; v_next_suspended_at := NULL;
  END IF;

  UPDATE public.profiles SET
    account_tier = v_next_tier,
    avatar_shape = CASE
      WHEN v_is_org THEN CASE WHEN v_was_org THEN coalesce(v_row.avatar_shape, 'square') ELSE 'square' END
      ELSE 'circle'
    END,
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

  -- Keep organization_affiliations consistent with single-org & Premium+ rules
  IF v_next_tier = 'free' OR v_next_org IS NULL THEN
    DELETE FROM public.organization_affiliations WHERE member_id = p_user_id;
  ELSIF p_affiliated_org IS NOT NULL THEN
    DELETE FROM public.organization_affiliations
     WHERE member_id = p_user_id
       AND (v_matched_org_id IS NULL OR org_id <> v_matched_org_id);
    IF v_matched_org_id IS NOT NULL AND v_matched_org_id <> p_user_id THEN
      INSERT INTO public.organization_affiliations (org_id, member_id, org_name, org_monogram, status)
      VALUES (v_matched_org_id, p_user_id, v_next_org, upper(left(v_next_org, 2)), 'accepted')
      ON CONFLICT (org_id, member_id) DO UPDATE SET status = 'accepted', org_name = excluded.org_name;
    END IF;
  END IF;

  IF v_next_status IS DISTINCT FROM v_prev_status THEN
    IF v_next_status = 'suspended' THEN
      PERFORM private.enqueue_kruz_notification(p_user_id, NULL, 'account', 'Account suspended',
        CASE WHEN v_next_ban_reason <> '' THEN v_next_ban_reason ELSE 'Your account has been suspended for violating the Kruz Rules.' END,
        'profile', NULL, 'kruz_account', jsonb_build_object('account_status', 'suspended', 'actor_name', 'Kruz Safety'));
    ELSIF v_next_status = 'restricted' THEN
      PERFORM private.enqueue_kruz_notification(p_user_id, NULL, 'account', 'Account temporarily restricted',
        CASE WHEN v_next_rest_reason <> '' THEN v_next_rest_reason ELSE 'Some features on your account are temporarily limited.' END,
        'profile', NULL, 'kruz_account', jsonb_build_object('account_status', 'restricted', 'actor_name', 'Kruz Safety'));
    ELSIF v_next_status = 'active' AND v_prev_status IN ('restricted', 'suspended') THEN
      PERFORM private.enqueue_kruz_notification(p_user_id, NULL, 'account', 'Account restored',
        'Your Kruz account is active again with full access.', 'profile', NULL, 'kruz_account',
        jsonb_build_object('account_status', 'active', 'actor_name', 'Kruz Safety'));
    END IF;
  END IF;

  IF coalesce(p_kz_delta, 0) <> 0 THEN
    INSERT INTO public.wallet_transactions (user_id, title, subtitle, amount_kz, category)
    VALUES (p_user_id, CASE WHEN p_kz_delta > 0 THEN 'Admin KZ grant' ELSE 'Admin KZ adjustment' END, 'Adjusted by Kruz team', p_kz_delta, 'claims');
    IF p_kz_delta > 0 THEN
      PERFORM private.enqueue_kruz_notification(p_user_id, NULL, 'kz_reward', '+' || round(p_kz_delta, 2)::text || ' KZ Bonus Credited',
        'Granted to your Kruz Points wallet.', 'wallet', NULL, 'kruz_account',
        jsonb_strip_nulls(jsonb_build_object('tx_type', 'kz_reward', 'amount_kz', round(p_kz_delta, 2), 'actor_name', 'Kruz Rewards')));
    END IF;
  END IF;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (v_admin_uid, coalesce(private.current_admin_email(), ''), 'user_update', 'profile', p_user_id::text,
    jsonb_build_object('tier', v_next_tier, 'affiliated_org', v_row.affiliated_org, 'account_status', v_row.account_status,
      'is_banned', v_row.is_banned, 'restricted_until', v_row.restricted_until, 'kz_delta', coalesce(p_kz_delta, 0)));

  RETURN to_jsonb(v_row);
END;
$function$;

-- 10. Update resolve_kruz_pass so free accounts never expose affiliated_org fields
CREATE OR REPLACE FUNCTION public.resolve_kruz_pass(p_code text)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE
 SECURITY INVOKER
 SET search_path TO ''
AS $function$
DECLARE
  v_raw text := btrim(coalesce(p_code, ''));
  v_clean text := regexp_replace(v_raw, '^@+', '');
  v_upper text := upper(v_clean);
  v_prof public.profiles%rowtype;
  v_achievements_count int := 0;
  v_is_org boolean := false;
  v_can_affiliate boolean := false;
BEGIN
  IF v_clean = '' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Kruz Pass not found');
  END IF;

  IF v_upper ~ '^KRZ-[0-9A-F]{8}$' THEN
    SELECT p.*
      INTO v_prof
      FROM public.profiles p
     WHERE upper(left(replace(p.id::text, '-', ''), 8)) = right(v_upper, 8)
       AND coalesce(p.is_banned, false) = false
       AND coalesce(p.account_status, 'active') <> 'suspended'
     LIMIT 1;
  ELSE
    SELECT p.*
      INTO v_prof
      FROM public.profiles p
     WHERE lower(p.handle) = lower(v_clean)
       AND coalesce(p.is_banned, false) = false
       AND coalesce(p.account_status, 'active') <> 'suspended'
     LIMIT 1;
  END IF;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Kruz Pass not found');
  END IF;

  SELECT count(*)::int
    INTO v_achievements_count
    FROM public.user_achievements ua
   WHERE ua.user_id = v_prof.id
     AND coalesce(ua.tier_level, 0) > 0;

  v_is_org := coalesce(v_prof.account_tier, 'free') IN ('org_starter', 'org_growth', 'org_scale', 'org_custom');
  v_can_affiliate := coalesce(v_prof.account_tier, 'free') <> 'free';

  RETURN jsonb_build_object(
    'ok', true,
    'profile', jsonb_build_object(
      'id', v_prof.id,
      'kruz_id', 'KRZ-' || upper(left(replace(v_prof.id::text, '-', ''), 8)),
      'handle', v_prof.handle,
      'display_name', v_prof.display_name,
      'bio', coalesce(v_prof.bio, ''),
      'campus', coalesce(v_prof.campus, 'ALL'),
      'location', coalesce(v_prof.location, ''),
      'avatar_url', v_prof.avatar_url,
      'avatar_shape', CASE WHEN v_is_org AND coalesce(v_prof.avatar_shape, 'circle') = 'square' THEN 'square' ELSE 'circle' END,
      'account_tier', coalesce(v_prof.account_tier, 'free'),
      'affiliated_org', CASE WHEN v_can_affiliate THEN v_prof.affiliated_org ELSE NULL END,
      'affiliated_org_avatar_url', CASE WHEN v_can_affiliate THEN v_prof.affiliated_org_avatar_url ELSE NULL END,
      'pass_finish', CASE WHEN v_prof.pass_finish IN ('flame', 'obsidian', 'chalk') THEN v_prof.pass_finish ELSE 'flame' END,
      'followers_count', coalesce(v_prof.followers_count, 0),
      'following_count', coalesce(v_prof.following_count, 0),
      'karma_score', coalesce(v_prof.karma_score, 0),
      'achievements_count', v_achievements_count,
      'created_at', v_prof.created_at
    )
  );
END;
$function$;

GRANT EXECUTE ON FUNCTION public.resolve_kruz_pass(text) TO anon, authenticated;
