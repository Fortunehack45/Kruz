-- v93: Strict X-style username validation (ASCII a-z, 0-9, single internal _, 4-15 chars, must include a letter, no signs/spaces)

CREATE OR REPLACE FUNCTION private.validate_kruz_handle(p_raw text)
RETURNS jsonb
LANGUAGE plpgsql
IMMUTABLE
SET search_path TO ''
AS $function$
DECLARE
  v_trimmed text := btrim(coalesce(p_raw, ''));
  v_stripped text := regexp_replace(v_trimmed, '^@', '');
  v_clean text := lower(v_stripped);
BEGIN
  IF v_clean = '' THEN
    RETURN jsonb_build_object(
      'valid', false,
      'handle', '',
      'code', 'empty',
      'error', 'Enter a username.'
    );
  END IF;

  IF v_clean !~ '^[a-z0-9_]+$' THEN
    RETURN jsonb_build_object(
      'valid', false,
      'handle', v_clean,
      'code', 'invalid_chars',
      'error', 'Only letters, numbers, and underscores (_) are allowed — no spaces or signs.'
    );
  END IF;

  IF left(v_clean, 1) = '_' OR right(v_clean, 1) = '_' THEN
    RETURN jsonb_build_object(
      'valid', false,
      'handle', v_clean,
      'code', 'edge_underscore',
      'error', 'Username cannot start or end with an underscore.'
    );
  END IF;

  IF position('__' in v_clean) > 0 THEN
    RETURN jsonb_build_object(
      'valid', false,
      'handle', v_clean,
      'code', 'double_underscore',
      'error', 'Username cannot contain consecutive underscores.'
    );
  END IF;

  IF char_length(v_clean) < 4 OR char_length(v_clean) > 15 THEN
    RETURN jsonb_build_object(
      'valid', false,
      'handle', v_clean,
      'code', 'invalid_length',
      'error', 'Username must be 4 to 15 characters.'
    );
  END IF;

  IF v_clean !~ '[a-z]' THEN
    RETURN jsonb_build_object(
      'valid', false,
      'handle', v_clean,
      'code', 'needs_letter',
      'error', 'Username must include at least one letter.'
    );
  END IF;

  RETURN jsonb_build_object(
    'valid', true,
    'handle', v_clean,
    'code', 'ok',
    'error', NULL
  );
END;
$function$;

ALTER TABLE public.profiles DROP CONSTRAINT IF EXISTS profiles_handle_check;
ALTER TABLE public.profiles ADD CONSTRAINT profiles_handle_check CHECK (
  handle ~ '^[a-z0-9_]{4,15}$'
  AND handle ~ '[a-z]'
  AND left(handle, 1) <> '_'
  AND right(handle, 1) <> '_'
  AND position('__' in handle) = 0
);

ALTER TABLE public.waitlist_reservations DROP CONSTRAINT IF EXISTS waitlist_reservations_handle_check;
ALTER TABLE public.waitlist_reservations ADD CONSTRAINT waitlist_reservations_handle_check CHECK (
  handle ~ '^[a-z0-9_]{4,15}$'
  AND handle ~ '[a-z]'
  AND left(handle, 1) <> '_'
  AND right(handle, 1) <> '_'
  AND position('__' in handle) = 0
);

CREATE OR REPLACE FUNCTION public.check_handle_availability(
  p_handle text,
  p_email text DEFAULT NULL::text,
  p_phone_e164 text DEFAULT NULL::text
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_check jsonb := private.validate_kruz_handle(p_handle);
  v_clean text := coalesce(v_check ->> 'handle', '');
  v_reserved text[] := ARRAY[
    'admin', 'administrator', 'root', 'support', 'help', 'system', 'official',
    'security', 'staff', 'mod', 'moderator', 'api', 'www', 'login', 'signup',
    'settings', 'explore', 'search', 'notifications', 'messages', 'null',
    'undefined', 'kruzapp', 'kruzsocial', 'waitlist', 'blog', 'download'
  ];
  v_uid uuid := (SELECT auth.uid());
  v_taken boolean := false;
  v_pub record;
  v_res record;
  v_caller_email text := nullif(lower(btrim(coalesce(p_email, ''))), '');
  v_caller_phone text := nullif(btrim(coalesce(p_phone_e164, '')), '');
  v_auth_email text;
  v_auth_phone text;
  v_override_allowed boolean := false;
  v_cache_clear boolean := false;
BEGIN
  IF NOT coalesce((v_check ->> 'valid')::boolean, false) THEN
    RETURN jsonb_build_object(
      'handle', v_clean,
      'valid', false,
      'available', false,
      'reason', 'invalid',
      'error_code', coalesce(v_check ->> 'code', 'invalid'),
      'reserved_for_you', false,
      'override_allowed', false,
      'cached_notability_clear', true,
      'message', coalesce(v_check ->> 'error', 'Use 4 to 15 letters, numbers, or single underscores.')
    );
  END IF;

  IF v_clean = ANY(v_reserved) OR private.is_official_kruz_pattern(v_clean) THEN
    RETURN jsonb_build_object(
      'handle', v_clean, 'valid', true, 'available', false, 'reason', 'reserved',
      'reserved_for_you', false, 'override_allowed', false, 'cached_notability_clear', true,
      'message', 'This username is reserved by Kruz. Please choose another.'
    );
  END IF;

  SELECT EXISTS (
    SELECT 1 FROM public.profiles p WHERE lower(p.handle) = v_clean AND (v_uid IS NULL OR p.id <> v_uid)
  ) INTO v_taken;

  IF v_taken THEN
    RETURN jsonb_build_object(
      'handle', v_clean, 'valid', true, 'available', false, 'reason', 'taken',
      'reserved_for_you', false, 'override_allowed', false, 'cached_notability_clear', true,
      'message', 'This username has already been used. Please choose another.'
    );
  END IF;

  IF v_uid IS NOT NULL THEN
    SELECT
      nullif(lower(btrim(coalesce(u.email, u.raw_user_meta_data->>'contact_email', ''))), ''),
      nullif(btrim(coalesce(u.raw_user_meta_data->>'phone_e164', '')), '')
      INTO v_auth_email, v_auth_phone
      FROM auth.users u WHERE u.id = v_uid;
    IF v_caller_email IS NULL THEN v_caller_email := v_auth_email; END IF;
    IF v_caller_phone IS NULL THEN v_caller_phone := v_auth_phone; END IF;
  END IF;

  SELECT handle, category, entity_name, status, assigned_email, assigned_phone_e164
    INTO v_pub FROM public.reserved_usernames WHERE lower(handle) = v_clean LIMIT 1;

  IF FOUND THEN
    IF v_pub.status = 'allowed_override' THEN
      v_override_allowed := true;
    ELSIF v_pub.status = 'active' THEN
      IF v_caller_email IS NOT NULL
         AND v_pub.assigned_email IS NOT NULL
         AND v_caller_email = lower(btrim(v_pub.assigned_email))
         AND (v_pub.assigned_phone_e164 IS NULL OR btrim(v_pub.assigned_phone_e164) = '' OR (v_caller_phone IS NOT NULL AND v_caller_phone = btrim(v_pub.assigned_phone_e164))) THEN
        RETURN jsonb_build_object(
          'handle', v_clean, 'valid', true, 'available', true, 'reason', 'reserved_for_you',
          'reserved_for_you', true, 'override_allowed', true, 'cached_notability_clear', true,
          'message', 'This verified username is reserved for you!'
        );
      END IF;
      RETURN jsonb_build_object(
        'handle', v_clean, 'valid', true, 'available', false, 'reason', 'public_figure_reserved',
        'reserved_category', v_pub.category, 'reserved_for_you', false, 'override_allowed', false, 'cached_notability_clear', false,
        'message', '@' || v_clean || ' is reserved for a notable public figure or brand. If this is you, contact verification to claim it.'
      );
    END IF;
  END IF;

  SELECT w.id, w.email, w.phone_e164, w.status
    INTO v_res FROM public.waitlist_reservations w WHERE lower(w.handle) = v_clean AND w.status = 'reserved' LIMIT 1;

  IF FOUND THEN
    IF v_caller_email IS NOT NULL AND v_caller_email = lower(v_res.email)
       AND ((v_caller_phone IS NOT NULL AND v_caller_phone = v_res.phone_e164) OR (v_caller_phone IS NULL AND v_uid IS NOT NULL)) THEN
      RETURN jsonb_build_object(
        'handle', v_clean, 'valid', true, 'available', true, 'reason', 'reserved_for_you',
        'reserved_for_you', true, 'override_allowed', true, 'cached_notability_clear', true,
        'message', 'This username is reserved for you on the waitlist!'
      );
    END IF;
    RETURN jsonb_build_object(
      'handle', v_clean, 'valid', true, 'available', false, 'reason', 'waitlist_reserved',
      'reserved_for_you', false, 'override_allowed', false, 'cached_notability_clear', true,
      'message', 'This username has been reserved on the waitlist. Please choose another.'
    );
  END IF;

  IF NOT v_override_allowed THEN
    SELECT EXISTS (
      SELECT 1 FROM public.handle_notability_cache c
       WHERE lower(c.handle) = v_clean AND c.is_notable = false AND c.expires_at > now()
    ) INTO v_cache_clear;
  ELSE
    v_cache_clear := true;
  END IF;

  RETURN jsonb_build_object(
    'handle', v_clean, 'valid', true, 'available', true, 'reason', 'available',
    'reserved_for_you', false, 'override_allowed', v_override_allowed, 'cached_notability_clear', v_cache_clear,
    'message', 'Available'
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.reserve_waitlist_username(
  p_handle text,
  p_email text,
  p_phone_e164 text,
  p_full_name text DEFAULT ''::text,
  p_campus text DEFAULT 'ALL'::text,
  p_referred_by text DEFAULT NULL::text,
  p_pass_finish text DEFAULT 'flame'::text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_check jsonb := private.validate_kruz_handle(p_handle);
  v_clean text := coalesce(v_check ->> 'handle', '');
  v_email text := lower(btrim(coalesce(p_email, '')));
  v_phone text := btrim(coalesce(p_phone_e164, ''));
  v_name text := left(btrim(coalesce(p_full_name, '')), 60);
  v_campus text := coalesce(nullif(upper(btrim(coalesce(p_campus, 'ALL'))), ''), 'ALL');
  v_ref_by text := nullif(upper(btrim(coalesce(p_referred_by, ''))), '');
  v_finish text := lower(btrim(coalesce(p_pass_finish, 'flame')));
  v_sys_reserved text[] := ARRAY[
    'admin', 'administrator', 'root', 'support', 'help', 'system', 'official',
    'security', 'staff', 'mod', 'moderator', 'api', 'www', 'login', 'signup',
    'settings', 'explore', 'search', 'notifications', 'messages', 'null',
    'undefined', 'kruzapp', 'kruzsocial', 'waitlist', 'blog', 'download'
  ];
  v_pub record;
  v_existing record;
  v_ref_owner record;
  v_ref_code text;
  v_row public.waitlist_reservations%ROWTYPE;
  v_total_reserved bigint := 0;
  v_attempt int := 0;
BEGIN
  IF v_finish NOT IN ('flame', 'obsidian', 'chalk') THEN
    v_finish := 'flame';
  END IF;

  IF NOT coalesce((v_check ->> 'valid')::boolean, false) THEN
    RETURN jsonb_build_object(
      'ok', false,
      'reason', 'invalid',
      'error', coalesce(v_check ->> 'error', 'Username must be 4 to 15 letters, numbers, or single underscores.')
    );
  END IF;

  IF v_clean = ANY(v_sys_reserved) OR private.is_official_kruz_pattern(v_clean) THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'reserved', 'error', 'This username is reserved by Kruz. Please choose another.');
  END IF;

  IF v_email = '' OR v_email !~* '^[^\s@]+@[^\s@]+\.[^\s@]{2,}$' THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'invalid_email', 'error', 'Please enter a valid email address.');
  END IF;

  IF v_phone !~ '^\+[1-9][0-9]{6,14}$' THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'invalid_phone', 'error', 'Please enter a valid phone number with country code.');
  END IF;

  IF EXISTS (SELECT 1 FROM public.profiles WHERE lower(handle) = v_clean) THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'taken', 'error', '@' || v_clean || ' has already been used. Please choose another username.');
  END IF;

  SELECT handle, category, status, assigned_email, assigned_phone_e164
    INTO v_pub FROM public.reserved_usernames WHERE lower(handle) = v_clean LIMIT 1;
  IF FOUND AND v_pub.status = 'active' THEN
    IF NOT (
      v_pub.assigned_email IS NOT NULL AND v_email = lower(btrim(v_pub.assigned_email))
      AND (v_pub.assigned_phone_e164 IS NULL OR btrim(v_pub.assigned_phone_e164) = '' OR v_phone = btrim(v_pub.assigned_phone_e164))
    ) THEN
      RETURN jsonb_build_object('ok', false, 'reason', 'public_figure_reserved', 'error', '@' || v_clean || ' is reserved for a notable public figure or brand. If this is you, contact verification to claim it.');
    END IF;
  END IF;

  SELECT id, handle, status, position, referral_code
    INTO v_existing FROM public.waitlist_reservations
   WHERE lower(email) = v_email AND status IN ('reserved', 'claimed') LIMIT 1;
  IF FOUND THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'email_exists', 'existing_handle', v_existing.handle, 'existing_status', v_existing.status, 'error', 'This email address has already reserved a username on the waitlist.');
  END IF;

  SELECT id, handle, status INTO v_existing FROM public.waitlist_reservations
   WHERE phone_e164 = v_phone AND status IN ('reserved', 'claimed') LIMIT 1;
  IF FOUND THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'phone_exists', 'error', 'This phone number has already reserved a username on the waitlist.');
  END IF;

  IF EXISTS (SELECT 1 FROM public.waitlist_reservations WHERE lower(handle) = v_clean AND status IN ('reserved', 'claimed')) THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'waitlist_reserved', 'error', '@' || v_clean || ' has already been reserved on the waitlist. Please choose another username.');
  END IF;

  IF v_ref_by IS NOT NULL THEN
    SELECT id, email, phone_e164
      INTO v_ref_owner
      FROM public.waitlist_reservations
     WHERE referral_code = v_ref_by
       AND status IN ('reserved', 'claimed')
     LIMIT 1;
    IF NOT FOUND
       OR lower(v_ref_owner.email) = v_email
       OR v_ref_owner.phone_e164 = v_phone THEN
      v_ref_by := NULL;
    END IF;
  END IF;

  LOOP
    v_attempt := v_attempt + 1;
    v_ref_code := 'KRUZ-' || upper(substr(md5(gen_random_uuid()::text), 1, 6));
    BEGIN
      INSERT INTO public.waitlist_reservations (
        handle, email, phone_e164, full_name, campus, referral_code, referred_by, pass_finish, status, source
      )
      VALUES (
        v_clean, v_email, v_phone, v_name, v_campus, v_ref_code, v_ref_by, v_finish, 'reserved', 'website'
      )
      RETURNING * INTO v_row;
      EXIT;
    EXCEPTION WHEN unique_violation THEN
      IF v_attempt < 3 AND NOT EXISTS (
        SELECT 1 FROM public.waitlist_reservations
         WHERE status IN ('reserved', 'claimed') AND (lower(handle) = v_clean OR lower(email) = v_email OR phone_e164 = v_phone)
      ) THEN CONTINUE; END IF;
      IF EXISTS (SELECT 1 FROM public.waitlist_reservations WHERE lower(handle) = v_clean AND status IN ('reserved', 'claimed')) THEN
        RETURN jsonb_build_object('ok', false, 'reason', 'waitlist_reserved', 'error', '@' || v_clean || ' was just reserved by someone else. Please choose another.');
      ELSIF EXISTS (SELECT 1 FROM public.waitlist_reservations WHERE lower(email) = v_email AND status IN ('reserved', 'claimed')) THEN
        RETURN jsonb_build_object('ok', false, 'reason', 'email_exists', 'error', 'This email address has already reserved a username on the waitlist.');
      ELSE
        RETURN jsonb_build_object('ok', false, 'reason', 'phone_exists', 'error', 'This phone number has already reserved a username on the waitlist.');
      END IF;
    END;
  END LOOP;

  SELECT count(*) INTO v_total_reserved FROM public.waitlist_reservations WHERE status = 'reserved';

  RETURN jsonb_build_object(
    'ok', true,
    'id', v_row.id,
    'position', v_row.position,
    'handle', v_row.handle,
    'campus', v_row.campus,
    'full_name', v_row.full_name,
    'referral_code', v_row.referral_code,
    'referred_by', v_row.referred_by,
    'pass_finish', v_row.pass_finish,
    'status', v_row.status,
    'created_at', v_row.created_at,
    'total_reserved', v_total_reserved,
    'invite_summary', private.build_waitlist_invite_summary(v_row.referral_code)
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.admin_upsert_reserved_username(
  p_handle text,
  p_category text DEFAULT 'public_figure'::text,
  p_entity_name text DEFAULT ''::text,
  p_status text DEFAULT 'active'::text,
  p_assigned_email text DEFAULT NULL::text,
  p_assigned_phone_e164 text DEFAULT NULL::text,
  p_notes text DEFAULT ''::text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_check jsonb := private.validate_kruz_handle(p_handle);
  v_clean text := coalesce(v_check ->> 'handle', '');
  v_cat text := CASE WHEN p_category IN ('public_figure', 'brand', 'official', 'policy') THEN p_category ELSE 'public_figure' END;
  v_status text := CASE WHEN p_status IN ('active', 'allowed_override', 'claimed_verified') THEN p_status ELSE 'active' END;
  v_email text := nullif(lower(btrim(coalesce(p_assigned_email, ''))), '');
  v_phone text := nullif(btrim(coalesce(p_assigned_phone_e164, '')), '');
  v_row public.reserved_usernames%ROWTYPE;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  IF NOT coalesce((v_check ->> 'valid')::boolean, false) THEN
    RETURN jsonb_build_object('ok', false, 'error', coalesce(v_check ->> 'error', 'Handle must be 4 to 15 letters, numbers, or single underscores.'));
  END IF;

  INSERT INTO public.reserved_usernames (handle, category, entity_name, entity_source, status, assigned_email, assigned_phone_e164, notes, confidence, match_reason)
  VALUES (v_clean, v_cat, left(btrim(coalesce(p_entity_name, '')), 120), 'admin', v_status, v_email, v_phone, left(btrim(coalesce(p_notes, '')), 300), 1.000, 'admin_manual')
  ON CONFLICT (handle) DO UPDATE
    SET category = EXCLUDED.category,
        entity_name = CASE WHEN EXCLUDED.entity_name <> '' THEN EXCLUDED.entity_name ELSE public.reserved_usernames.entity_name END,
        status = EXCLUDED.status, assigned_email = EXCLUDED.assigned_email, assigned_phone_e164 = EXCLUDED.assigned_phone_e164,
        notes = EXCLUDED.notes, updated_at = now()
  RETURNING * INTO v_row;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES ((SELECT auth.uid()), coalesce((SELECT email FROM auth.users WHERE id = (SELECT auth.uid())), 'admin'), 'reserved_handle_upserted', 'reserved_username', v_clean, jsonb_build_object('category', v_row.category, 'status', v_row.status, 'entity_name', v_row.entity_name));

  RETURN jsonb_build_object('ok', true, 'row', to_jsonb(v_row));
END;
$function$;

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
    NEW.username_changes_count := coalesce(OLD.username_changes_count, 0) + 1;
  END IF;

  NEW.updated_at := now();
  RETURN NEW;
END;
$function$;

CREATE OR REPLACE FUNCTION public.handle_new_auth_user()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_meta jsonb := coalesce(new.raw_user_meta_data, '{}'::jsonb);
  v_meta_check jsonb;
  v_meta_handle text := '';
  v_raw_handle text;
  v_handle text;
  v_meta_name text;
  v_name text;
  v_campus text;
  v_hub text;
  v_avatar text;
  v_dob date := NULL;
  v_gender text := NULL;
  v_interests text[] := '{}'::text[];
  v_pub record;
  v_res record;
  v_email text := lower(btrim(coalesce(new.email, v_meta->>'contact_email', '')));
  v_phone text := nullif(btrim(coalesce(v_meta->>'phone_e164', '')), '');
  v_can_use_handle boolean := false;
BEGIN
  v_meta_check := private.validate_kruz_handle(coalesce(v_meta->>'handle', ''));
  IF coalesce((v_meta_check ->> 'valid')::boolean, false) THEN
    v_meta_handle := v_meta_check ->> 'handle';
  END IF;
  v_meta_name := nullif(btrim(coalesce(v_meta->>'display_name', v_meta->>'full_name', v_meta->>'name', '')), '');
  v_campus := coalesce(nullif(btrim(v_meta->>'campus'), ''), nullif(btrim(v_meta->>'home_hub'), ''), 'ALL');
  v_hub := coalesce(nullif(btrim(v_meta->>'home_hub'), ''), nullif(v_campus, 'ALL'), 'Lagos');
  v_avatar := nullif(btrim(coalesce(v_meta->>'avatar_url', v_meta->>'picture', '')), '');
  v_gender := lower(nullif(btrim(coalesce(v_meta->>'gender', '')), ''));
  IF v_gender NOT IN ('female', 'male', 'non_binary', 'prefer_not_to_say') THEN v_gender := NULL; END IF;
  BEGIN
    IF nullif(btrim(coalesce(v_meta->>'dob', '')), '') IS NOT NULL THEN v_dob := (btrim(v_meta->>'dob'))::date; END IF;
  EXCEPTION WHEN OTHERS THEN v_dob := NULL; END;
  BEGIN
    IF jsonb_typeof(v_meta->'interests') = 'array' THEN
      SELECT coalesce(array_agg(elem), '{}'::text[]) INTO v_interests FROM (
        SELECT left(btrim(value), 40) AS elem FROM jsonb_array_elements_text(v_meta->'interests') WHERE btrim(value) <> '' LIMIT 20
      ) s;
    END IF;
  EXCEPTION WHEN OTHERS THEN v_interests := '{}'::text[]; END;

  IF v_meta_handle <> ''
     AND NOT private.is_official_kruz_pattern(v_meta_handle)
     AND NOT EXISTS (SELECT 1 FROM public.profiles WHERE lower(handle) = v_meta_handle) THEN
    v_can_use_handle := true;
    SELECT status, assigned_email, assigned_phone_e164 INTO v_pub FROM public.reserved_usernames WHERE lower(handle) = v_meta_handle LIMIT 1;
    IF FOUND AND v_pub.status = 'active' THEN
      IF NOT (v_email <> '' AND v_pub.assigned_email IS NOT NULL AND v_email = lower(btrim(v_pub.assigned_email))
        AND (v_pub.assigned_phone_e164 IS NULL OR btrim(v_pub.assigned_phone_e164) = '' OR v_phone IS NULL OR v_phone = btrim(v_pub.assigned_phone_e164))) THEN
        v_can_use_handle := false;
      END IF;
    END IF;
    IF v_can_use_handle THEN
      SELECT id, email, phone_e164 INTO v_res FROM public.waitlist_reservations WHERE lower(handle) = v_meta_handle AND status = 'reserved' LIMIT 1;
      IF FOUND THEN
        IF NOT (v_email <> '' AND v_email = lower(v_res.email) AND (v_phone IS NULL OR v_phone = v_res.phone_e164)) THEN
          v_can_use_handle := false;
        END IF;
      END IF;
    END IF;
  END IF;

  IF v_can_use_handle THEN
    v_handle := v_meta_handle;
  ELSE
    v_raw_handle := trim(both '_' from regexp_replace(
      CASE
        WHEN v_meta_handle <> '' THEN v_meta_handle
        ELSE lower(regexp_replace(split_part(coalesce(new.email, 'user'), '@', 1), '[^a-z0-9_]', '', 'g'))
      END,
      '_+', '_', 'g'
    ));
    v_raw_handle := trim(both '_' from left(v_raw_handle, 8));
    IF char_length(v_raw_handle) < 2 OR v_raw_handle !~ '[a-z]' THEN
      v_raw_handle := 'kruz';
    END IF;
    v_handle := v_raw_handle || '_' || substr(replace(new.id::text, '-', ''), 1, 6);
  END IF;

  v_name := left(coalesce(v_meta_name, nullif(btrim(split_part(coalesce(new.email, 'Kruz'), '@', 1)), ''), 'Kruz User'), 16);

  INSERT INTO public.profiles (id, handle, display_name, campus, home_hub, avatar_url, dob, gender, interests, account_tier, kz_balance, lifetime_earned_kz)
  VALUES (new.id, v_handle, v_name, v_campus, v_hub, v_avatar, v_dob, v_gender, v_interests, 'free', 0.00, 0.00)
  ON CONFLICT (id) DO NOTHING;

  RETURN new;
END;
$function$;

CREATE OR REPLACE FUNCTION public.suggest_available_handles(
  p_base text,
  p_exclude text DEFAULT NULL::text,
  p_limit integer DEFAULT 5
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_raw text := regexp_replace(lower(coalesce(p_base, '')), '[^a-z0-9_]+', '_', 'g');
  v_base text := trim(both '_' from regexp_replace(v_raw, '_+', '_', 'g'));
  v_exclude text := lower(btrim(regexp_replace(coalesce(p_exclude, ''), '^@+', '')));
  v_limit int := least(greatest(coalesce(p_limit, 5), 1), 8);
  v_reserved text[] := ARRAY[
    'admin','administrator','kruz','kruzapp','kruzsocial','support','help','official',
    'mod','moderator','staff','system','root','api','security','privacy',
    'terms','about','pulse','squads','reels','vibematch','vibe','chat',
    'messages','wallet','market','verified','null','undefined','me',
    'settings','profile','explore','search','notifications','login',
    'signup','auth','home','studio','creator','sug','campus','news','waitlist','blog','download'
  ];
  v_result jsonb;
BEGIN
  IF v_base = '' OR v_base !~ '[a-z]' THEN v_base := 'kruz'; END IF;
  v_base := trim(both '_' from left(v_base, 15));
  IF char_length(v_base) < 4 THEN v_base := left(v_base || 'kruz', 8); END IF;

  WITH raw_candidates(ord, cand) AS (
    VALUES
      (1, v_base),
      (2, trim(both '_' from left(v_base, 12)) || '_ng'),
      (3, trim(both '_' from left(v_base, 10)) || '_live'),
      (4, trim(both '_' from left(v_base, 12)) || '_hq'),
      (5, 'its' || trim(both '_' from left(v_base, 12))),
      (6, 'real_' || trim(both '_' from left(v_base, 10))),
      (7, 'hey_' || trim(both '_' from left(v_base, 11))),
      (8, trim(both '_' from left(v_base, 13)) || '_x'),
      (9, trim(both '_' from left(v_base, 12)) || '_01'),
      (10, trim(both '_' from left(v_base, 12)) || '_26'),
      (11, trim(both '_' from left(v_base, 13)) || '24'),
      (12, trim(both '_' from left(v_base, 13)) || '99'),
      (13, trim(both '_' from left(v_base, 11)) || '_app')
    UNION ALL
    SELECT 100 + g, trim(both '_' from left(v_base, 12)) || '_' || g::text FROM generate_series(10, 99) AS g
  ),
  deduped AS (
    SELECT cand, min(ord) AS ord FROM raw_candidates
    WHERE cand ~ '^[a-z0-9_]{4,15}$'
      AND cand ~ '[a-z]'
      AND left(cand, 1) <> '_'
      AND right(cand, 1) <> '_'
      AND position('__' in cand) = 0
      AND cand <> v_exclude
      AND NOT (cand = ANY(v_reserved))
      AND NOT private.is_official_kruz_pattern(cand)
    GROUP BY cand
  ),
  available AS (
    SELECT d.cand, d.ord FROM deduped d
    WHERE NOT EXISTS (SELECT 1 FROM public.profiles p WHERE lower(p.handle) = d.cand)
      AND NOT EXISTS (SELECT 1 FROM public.waitlist_reservations w WHERE lower(w.handle) = d.cand AND w.status = 'reserved')
      AND NOT EXISTS (SELECT 1 FROM public.reserved_usernames r WHERE lower(r.handle) = d.cand AND r.status = 'active')
    ORDER BY d.ord LIMIT v_limit
  )
  SELECT coalesce(jsonb_agg(cand ORDER BY ord), '[]'::jsonb) INTO v_result FROM available;
  RETURN v_result;
END;
$function$;
