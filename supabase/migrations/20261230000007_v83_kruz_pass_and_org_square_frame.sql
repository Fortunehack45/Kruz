-- v83: Kruz Pass persistent finish, strict org-only square profile frame enforcement,
-- and indexed resolve_kruz_pass(p_code) lookup RPC for real Code 128B barcodes.

-- 1. Persistent Kruz Pass finish preference on profiles
ALTER TABLE public.profiles
  ADD COLUMN IF NOT EXISTS pass_finish text NOT NULL DEFAULT 'flame';

ALTER TABLE public.profiles
  DROP CONSTRAINT IF EXISTS profiles_pass_finish_check;

ALTER TABLE public.profiles
  ADD CONSTRAINT profiles_pass_finish_check
  CHECK (pass_finish IN ('flame', 'obsidian', 'chalk'));

-- 2. Strict organization-only square profile frame constraint
UPDATE public.profiles
  SET avatar_shape = 'circle'
WHERE coalesce(avatar_shape, 'circle') <> 'circle'
  AND coalesce(account_tier, 'free') NOT IN ('org_starter', 'org_growth', 'org_scale', 'org_custom');

ALTER TABLE public.profiles
  DROP CONSTRAINT IF EXISTS profiles_avatar_shape_org_only_check;

ALTER TABLE public.profiles
  ADD CONSTRAINT profiles_avatar_shape_org_only_check
  CHECK (avatar_shape = 'circle' OR account_tier IN ('org_starter', 'org_growth', 'org_scale', 'org_custom'));

-- 3. Fix ordering bug in private.handle_profile_update() so avatar_shape is enforced
--    AFTER account_tier is finalized, and normalize pass_finish safely.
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
$function$;

-- 4. Functional index & public SECURITY INVOKER RPC for resolving Kruz Pass barcodes / handles
CREATE INDEX IF NOT EXISTS idx_profiles_kruz_pass_code
  ON public.profiles ((upper(left(replace(id::text, '-', ''), 8))));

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
      'affiliated_org', v_prof.affiliated_org,
      'affiliated_org_avatar_url', v_prof.affiliated_org_avatar_url,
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
