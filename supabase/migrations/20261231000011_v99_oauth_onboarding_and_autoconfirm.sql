-- v99: No-email-confirmation onboarding parity, OAuth onboarding state & atomic completion RPCs
-- Supports Google OAuth (skipping only password step) and Apple OAuth plumbing (disabled behind client flag).

-- 1. Backfill existing accounts so returning users skip onboarding
UPDATE public.profiles
   SET onboarding_completed = true
 WHERE coalesce(onboarding_completed, false) = false;

-- 2. Do not burn a username change when completing initial onboarding (e.g. OAuth handle pick)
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
  v_hcheck jsonb;
BEGIN
  IF TG_OP = 'INSERT' THEN
    IF NEW.handle IS NOT NULL THEN
      v_hcheck := private.validate_kruz_handle(NEW.handle);
      IF NOT coalesce((v_hcheck ->> 'valid')::boolean, false) THEN
        RAISE EXCEPTION '%', coalesce(v_hcheck ->> 'error', 'Invalid username');
      END IF;
      NEW.handle := v_hcheck ->> 'handle';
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

  IF coalesce(NEW.account_tier, 'free') NOT IN ('org_starter', 'org_growth', 'org_scale', 'org_custom') THEN
    NEW.avatar_shape := 'circle';
  ELSIF NEW.avatar_shape IS NULL OR NEW.avatar_shape NOT IN ('circle', 'square') THEN
    NEW.avatar_shape := 'circle';
  END IF;

  IF NEW.pass_finish IS NULL OR NEW.pass_finish NOT IN ('flame', 'obsidian', 'chalk') THEN
    NEW.pass_finish := COALESCE(OLD.pass_finish, 'flame');
  END IF;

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
    v_hcheck := private.validate_kruz_handle(NEW.handle);
    IF NOT coalesce((v_hcheck ->> 'valid')::boolean, false) THEN
      RAISE EXCEPTION '%', coalesce(v_hcheck ->> 'error', 'Invalid username');
    END IF;
    NEW.handle := v_hcheck ->> 'handle';
    IF coalesce(OLD.onboarding_completed, false) = true THEN
      NEW.username_changes_count := coalesce(OLD.username_changes_count, 0) + 1;
    END IF;
  END IF;

  NEW.updated_at := now();
  RETURN NEW;
END;
$function$;

-- 3. Resolve phone identity fallback from public.user_phone_identities for OAuth waitlist handle claims
CREATE OR REPLACE FUNCTION private.trg_profiles_guard_waitlist_handle()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_clean text := lower(btrim(coalesce(NEW.handle, '')));
  v_pub record;
  v_res record;
  v_user_email text;
  v_user_phone text;
BEGIN
  IF v_clean = '' THEN RETURN NEW; END IF;
  IF TG_OP = 'UPDATE' AND lower(coalesce(OLD.handle, '')) = v_clean THEN RETURN NEW; END IF;

  SELECT
    nullif(lower(btrim(coalesce(u.email, u.raw_user_meta_data->>'contact_email', ''))), ''),
    coalesce(
      nullif(btrim(coalesce(u.raw_user_meta_data->>'phone_e164', '')), ''),
      (SELECT upi.phone_e164 FROM public.user_phone_identities upi WHERE upi.user_id = NEW.id LIMIT 1)
    )
    INTO v_user_email, v_user_phone FROM auth.users u WHERE u.id = NEW.id;

  SELECT handle, status, assigned_email, assigned_phone_e164
    INTO v_pub FROM public.reserved_usernames WHERE lower(handle) = v_clean LIMIT 1;

  IF FOUND AND v_pub.status = 'active' THEN
    IF v_user_email IS NOT NULL AND v_pub.assigned_email IS NOT NULL
       AND v_user_email = lower(btrim(v_pub.assigned_email))
       AND (v_pub.assigned_phone_e164 IS NULL OR btrim(v_pub.assigned_phone_e164) = '' OR (v_user_phone IS NOT NULL AND v_user_phone = btrim(v_pub.assigned_phone_e164))) THEN
      UPDATE public.reserved_usernames SET status = 'claimed_verified', updated_at = now() WHERE lower(handle) = v_clean;
    ELSE
      RAISE EXCEPTION 'This username is reserved for a notable public figure or brand. Please choose another.' USING ERRCODE = '23505';
    END IF;
  END IF;

  SELECT id, email, phone_e164, pass_finish
    INTO v_res
    FROM public.waitlist_reservations
   WHERE lower(handle) = v_clean AND status = 'reserved'
   LIMIT 1;
  IF NOT FOUND THEN RETURN NEW; END IF;

  IF v_user_email IS NOT NULL AND v_user_email = lower(v_res.email)
     AND (v_user_phone IS NULL OR v_user_phone = v_res.phone_e164) THEN
    UPDATE public.waitlist_reservations
       SET status = 'claimed',
           claimed_by_user_id = NEW.id,
           claimed_at = now(),
           updated_at = now()
     WHERE id = v_res.id;

    IF v_res.pass_finish IN ('flame', 'obsidian', 'chalk')
       AND (TG_OP = 'INSERT' OR coalesce(NEW.pass_finish, 'flame') = 'flame') THEN
      NEW.pass_finish := v_res.pass_finish;
    END IF;

    RETURN NEW;
  END IF;

  RAISE EXCEPTION 'This username has been reserved on the waitlist. Please choose another.' USING ERRCODE = '23505';
END;
$function$;

-- 4. Read current user's onboarding and OAuth provider status
CREATE OR REPLACE FUNCTION public.get_my_onboarding_state()
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_user record;
  v_prof record;
  v_provider text := 'email';
  v_providers text[] := '{}'::text[];
  v_has_phone boolean := false;
  v_meta jsonb := '{}'::jsonb;
  v_email text := '';
  v_name text := '';
  v_avatar text := '';
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Not authenticated.');
  END IF;

  SELECT u.email, u.raw_app_meta_data, u.raw_user_meta_data
    INTO v_user
    FROM auth.users u
   WHERE u.id = v_uid
   LIMIT 1;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Account not found.');
  END IF;

  v_meta := coalesce(v_user.raw_user_meta_data, '{}'::jsonb);
  v_provider := lower(coalesce(nullif(btrim(v_user.raw_app_meta_data->>'provider'), ''), 'email'));

  IF jsonb_typeof(v_user.raw_app_meta_data->'providers') = 'array' THEN
    SELECT coalesce(array_agg(lower(btrim(value))), '{}'::text[])
      INTO v_providers
      FROM jsonb_array_elements_text(v_user.raw_app_meta_data->'providers')
     WHERE btrim(value) <> '';
  END IF;
  IF v_provider <> '' AND NOT (v_provider = ANY(v_providers)) THEN
    v_providers := array_append(v_providers, v_provider);
  END IF;

  SELECT p.handle, p.display_name, p.avatar_url, p.campus, p.home_hub, p.onboarding_completed
    INTO v_prof
    FROM public.profiles p
   WHERE p.id = v_uid
   LIMIT 1;

  SELECT EXISTS (
    SELECT 1 FROM public.user_phone_identities upi WHERE upi.user_id = v_uid
  ) INTO v_has_phone;

  v_email := lower(btrim(coalesce(v_user.email, v_meta->>'contact_email', '')));
  v_name := left(
    coalesce(
      nullif(btrim(coalesce(v_meta->>'full_name', v_meta->>'name', v_meta->>'display_name', '')), ''),
      nullif(btrim(coalesce(v_prof.display_name, '')), ''),
      ''
    ),
    50
  );
  v_avatar := coalesce(
    nullif(btrim(coalesce(v_prof.avatar_url, '')), ''),
    nullif(btrim(coalesce(v_meta->>'avatar_url', v_meta->>'picture', '')), ''),
    ''
  );

  RETURN jsonb_build_object(
    'ok', true,
    'onboarding_completed', coalesce(v_prof.onboarding_completed, false),
    'provider', v_provider,
    'providers', v_providers,
    'is_oauth', (v_provider IN ('google', 'apple') OR ('google' = ANY(v_providers)) OR ('apple' = ANY(v_providers))),
    'email', v_email,
    'display_name', v_name,
    'avatar_url', v_avatar,
    'handle', coalesce(v_prof.handle, ''),
    'campus', coalesce(v_prof.campus, 'ALL'),
    'home_hub', coalesce(v_prof.home_hub, 'Lagos'),
    'has_phone', v_has_phone
  );
END;
$function$;

REVOKE EXECUTE ON FUNCTION public.get_my_onboarding_state() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_my_onboarding_state() TO authenticated;

-- 5. Atomically validate and finish OAuth onboarding (skips only password)
CREATE OR REPLACE FUNCTION public.complete_oauth_onboarding(
  p_display_name text,
  p_handle text,
  p_phone_e164 text,
  p_country_code text DEFAULT 'NG'::text,
  p_dob date DEFAULT NULL::date,
  p_gender text DEFAULT NULL::text,
  p_campus text DEFAULT 'ALL'::text,
  p_home_hub text DEFAULT 'Lagos'::text,
  p_interests text[] DEFAULT '{}'::text[],
  p_avatar_url text DEFAULT NULL::text,
  p_clear_avatar boolean DEFAULT false
)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'private', 'extensions'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_email text := '';
  v_name text;
  v_e164 text;
  v_cc text;
  v_hash text;
  v_existing_owner uuid;
  v_gender text;
  v_campus text;
  v_hub text;
  v_hcheck jsonb;
  v_clean_handle text;
  v_avail jsonb;
  v_interests text[] := '{}'::text[];
  v_avatar text;
  v_prof record;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Please sign in first.');
  END IF;

  v_name := left(btrim(coalesce(p_display_name, '')), 50);
  IF v_name = '' THEN
    RETURN jsonb_build_object('ok', false, 'field', 'display_name', 'error', 'Enter your display name.');
  END IF;

  v_e164 := regexp_replace(btrim(coalesce(p_phone_e164, '')), '[^0-9+]', '', 'g');
  IF v_e164 !~ '^\+[1-9][0-9]{6,14}$' THEN
    RETURN jsonb_build_object('ok', false, 'field', 'phone', 'error', 'Enter a valid phone number with country code.');
  END IF;

  v_cc := upper(left(coalesce(nullif(btrim(p_country_code), ''), 'NG'), 4));
  v_hash := encode(extensions.digest('kruz_phone_v1:' || v_e164, 'sha256'), 'hex');

  SELECT user_id INTO v_existing_owner
    FROM public.user_phone_identities
   WHERE phone_e164 = v_e164 OR phone_hash = v_hash
   LIMIT 1;

  IF v_existing_owner IS NOT NULL AND v_existing_owner <> v_uid THEN
    RETURN jsonb_build_object(
      'ok', false,
      'field', 'phone',
      'error', 'This phone number is already linked to another Kruz account.'
    );
  END IF;

  IF p_dob IS NULL OR p_dob > (current_date - interval '13 years')::date THEN
    RETURN jsonb_build_object('ok', false, 'field', 'dob', 'error', 'You must be at least 13 years old to join Kruz.');
  END IF;

  v_gender := lower(btrim(coalesce(p_gender, '')));
  IF v_gender NOT IN ('female', 'male', 'non_binary', 'prefer_not_to_say') THEN
    RETURN jsonb_build_object('ok', false, 'field', 'gender', 'error', 'Please select your gender to continue.');
  END IF;

  SELECT nullif(lower(btrim(coalesce(u.email, u.raw_user_meta_data->>'contact_email', ''))), '')
    INTO v_email
    FROM auth.users u
   WHERE u.id = v_uid
   LIMIT 1;

  v_hcheck := private.validate_kruz_handle(p_handle);
  IF NOT coalesce((v_hcheck ->> 'valid')::boolean, false) THEN
    RETURN jsonb_build_object(
      'ok', false,
      'field', 'handle',
      'reason', 'invalid',
      'error', coalesce(v_hcheck ->> 'error', 'Choose a valid username.')
    );
  END IF;
  v_clean_handle := v_hcheck ->> 'handle';

  v_avail := public.check_handle_availability(v_clean_handle, v_email, v_e164);
  IF NOT coalesce((v_avail ->> 'available')::boolean, false) THEN
    RETURN jsonb_build_object(
      'ok', false,
      'field', 'handle',
      'reason', coalesce(v_avail ->> 'reason', 'taken'),
      'error', coalesce(v_avail ->> 'message', 'This username is not available. Please choose another.')
    );
  END IF;

  -- Upsert phone identity BEFORE profile handle update so waitlist claim trigger resolves phone
  INSERT INTO public.user_phone_identities (user_id, phone_e164, phone_hash, country_code, phone_verified, updated_at)
  VALUES (v_uid, v_e164, v_hash, v_cc, false, now())
  ON CONFLICT (user_id) DO UPDATE SET
    phone_e164 = EXCLUDED.phone_e164,
    phone_hash = EXCLUDED.phone_hash,
    country_code = EXCLUDED.country_code,
    updated_at = now();

  PERFORM private.notify_contacts_user_joined(v_uid, v_hash);

  IF p_interests IS NOT NULL AND cardinality(p_interests) > 0 THEN
    SELECT coalesce(array_agg(elem), '{}'::text[])
      INTO v_interests
      FROM (
        SELECT left(btrim(x), 40) AS elem
          FROM unnest(p_interests) AS x
         WHERE btrim(coalesce(x, '')) <> ''
         LIMIT 20
      ) s;
  END IF;

  v_campus := left(coalesce(nullif(btrim(p_campus), ''), 'ALL'), 24);
  v_hub := left(coalesce(nullif(btrim(p_home_hub), ''), nullif(v_campus, 'ALL'), 'Lagos'), 40);
  v_avatar := nullif(btrim(coalesce(p_avatar_url, '')), '');

  UPDATE public.profiles
     SET handle = v_clean_handle,
         display_name = v_name,
         campus = v_campus,
         home_hub = v_hub,
         dob = p_dob,
         gender = v_gender,
         interests = v_interests,
         avatar_url = CASE
           WHEN p_clear_avatar THEN NULL
           WHEN v_avatar IS NOT NULL THEN v_avatar
           ELSE avatar_url
         END,
         avatar_shape = 'circle',
         onboarding_completed = true,
         updated_at = now()
   WHERE id = v_uid
  RETURNING id, handle, display_name, campus, home_hub, avatar_url, onboarding_completed
    INTO v_prof;

  IF NOT FOUND THEN
    INSERT INTO public.profiles (
      id, handle, display_name, campus, home_hub, dob, gender, interests, avatar_url, avatar_shape, onboarding_completed
    ) VALUES (
      v_uid, v_clean_handle, v_name, v_campus, v_hub, p_dob, v_gender, v_interests,
      CASE WHEN p_clear_avatar THEN NULL ELSE v_avatar END,
      'circle', true
    )
    RETURNING id, handle, display_name, campus, home_hub, avatar_url, onboarding_completed
      INTO v_prof;
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'profile', jsonb_build_object(
      'id', v_prof.id,
      'handle', v_prof.handle,
      'display_name', v_prof.display_name,
      'campus', v_prof.campus,
      'home_hub', v_prof.home_hub,
      'avatar_url', v_prof.avatar_url,
      'onboarding_completed', v_prof.onboarding_completed
    )
  );
EXCEPTION
  WHEN unique_violation THEN
    RETURN jsonb_build_object('ok', false, 'field', 'handle', 'reason', 'taken', 'error', 'This username is already taken or reserved. Please choose another.');
  WHEN OTHERS THEN
    RETURN jsonb_build_object('ok', false, 'error', coalesce(nullif(btrim(SQLERRM), ''), 'Could not finish account setup.'));
END;
$function$;

REVOKE EXECUTE ON FUNCTION public.complete_oauth_onboarding(text, text, text, text, date, text, text, text, text[], text, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.complete_oauth_onboarding(text, text, text, text, date, text, text, text, text[], text, boolean) TO authenticated;
