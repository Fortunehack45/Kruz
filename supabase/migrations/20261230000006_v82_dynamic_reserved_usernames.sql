-- ============================================================================
-- v82: Dynamic Reserved Usernames & Notability Cache (Zero-Hardcoded)
-- ============================================================================

-- 1. RESERVED USERNAMES (auto-detected public figures/brands + admin overrides/assignments)
CREATE TABLE IF NOT EXISTS public.reserved_usernames (
  handle text PRIMARY KEY,
  category text NOT NULL DEFAULT 'public_figure'
    CHECK (category IN ('public_figure', 'brand', 'official', 'policy')),
  entity_name text NOT NULL DEFAULT '',
  entity_source text NOT NULL DEFAULT 'wikidata'
    CHECK (entity_source IN ('wikidata', 'admin', 'system')),
  entity_id text NULL,
  confidence numeric(4,3) NOT NULL DEFAULT 0.900,
  sitelinks_count integer NOT NULL DEFAULT 0,
  match_reason text NOT NULL DEFAULT '',
  status text NOT NULL DEFAULT 'active'
    CHECK (status IN ('active', 'allowed_override', 'claimed_verified')),
  assigned_email text NULL,
  assigned_phone_e164 text NULL,
  notes text NOT NULL DEFAULT '',
  metadata jsonb NOT NULL DEFAULT '{}'::jsonb,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_reserved_usernames_status_updated
  ON public.reserved_usernames (status, updated_at DESC);

ALTER TABLE public.reserved_usernames ENABLE ROW LEVEL SECURITY;

-- Private assignment PII (assigned_email / assigned_phone_e164): admin-only direct RLS.
DROP POLICY IF EXISTS reserved_usernames_admin_select ON public.reserved_usernames;
CREATE POLICY reserved_usernames_admin_select
  ON public.reserved_usernames
  FOR SELECT
  TO authenticated
  USING (private.is_kruz_admin());

DROP POLICY IF EXISTS reserved_usernames_admin_insert ON public.reserved_usernames;
CREATE POLICY reserved_usernames_admin_insert
  ON public.reserved_usernames
  FOR INSERT
  TO authenticated
  WITH CHECK (private.is_kruz_admin());

DROP POLICY IF EXISTS reserved_usernames_admin_update ON public.reserved_usernames;
CREATE POLICY reserved_usernames_admin_update
  ON public.reserved_usernames
  FOR UPDATE
  TO authenticated
  USING (private.is_kruz_admin())
  WITH CHECK (private.is_kruz_admin());

DROP POLICY IF EXISTS reserved_usernames_admin_delete ON public.reserved_usernames;
CREATE POLICY reserved_usernames_admin_delete
  ON public.reserved_usernames
  FOR DELETE
  TO authenticated
  USING (private.is_kruz_admin());

-- 2. HANDLE NOTABILITY CACHE (caches negative & positive lookup outcomes to avoid hammering upstream APIs)
CREATE TABLE IF NOT EXISTS public.handle_notability_cache (
  handle text PRIMARY KEY,
  is_notable boolean NOT NULL DEFAULT false,
  result jsonb NOT NULL DEFAULT '{}'::jsonb,
  checked_at timestamptz NOT NULL DEFAULT now(),
  expires_at timestamptz NOT NULL DEFAULT (now() + interval '14 days')
);

CREATE INDEX IF NOT EXISTS idx_notability_cache_expires
  ON public.handle_notability_cache (expires_at);

ALTER TABLE public.handle_notability_cache ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS notability_cache_admin_select ON public.handle_notability_cache;
CREATE POLICY notability_cache_admin_select
  ON public.handle_notability_cache
  FOR SELECT
  TO authenticated
  USING (private.is_kruz_admin());

-- 3. HELPER: structural official Kruz impersonation check (policy pattern, not celebrity list)
CREATE OR REPLACE FUNCTION private.is_official_kruz_pattern(p_clean text)
RETURNS boolean
LANGUAGE sql
IMMUTABLE
SET search_path TO ''
AS $function$
  SELECT p_clean ~ '^kruz_?(official|hq|admin|support|team|help|verify|verified|staff|mod|pay|wallet|bot|app|news|press|security)$'
      OR p_clean ~ '^(official|real|the)_?kruz$';
$function$;

-- 4. UPGRADE check_handle_availability TO CHECK reserved_usernames & notability cache
CREATE OR REPLACE FUNCTION public.check_handle_availability(
  p_handle text,
  p_email text DEFAULT NULL,
  p_phone_e164 text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_clean text := lower(regexp_replace(trim(leading '@' FROM coalesce(p_handle, '')), '[^a-zA-Z0-9_]', '', 'g'));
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
  IF length(v_clean) < 4 OR length(v_clean) > 15 THEN
    RETURN jsonb_build_object(
      'handle', v_clean,
      'valid', false,
      'available', false,
      'reason', 'invalid',
      'reserved_for_you', false,
      'override_allowed', false,
      'cached_notability_clear', true,
      'message', 'Use 4 to 15 letters, numbers, or underscores.'
    );
  END IF;

  IF v_clean = ANY(v_reserved) OR private.is_official_kruz_pattern(v_clean) THEN
    RETURN jsonb_build_object(
      'handle', v_clean,
      'valid', true,
      'available', false,
      'reason', 'reserved',
      'reserved_for_you', false,
      'override_allowed', false,
      'cached_notability_clear', true,
      'message', 'This username is reserved by Kruz. Please choose another.'
    );
  END IF;

  -- Check active profiles FIRST (used usernames)
  SELECT EXISTS (
    SELECT 1
    FROM public.profiles p
    WHERE lower(p.handle) = v_clean
      AND (v_uid IS NULL OR p.id <> v_uid)
  ) INTO v_taken;

  IF v_taken THEN
    RETURN jsonb_build_object(
      'handle', v_clean,
      'valid', true,
      'available', false,
      'reason', 'taken',
      'reserved_for_you', false,
      'override_allowed', false,
      'cached_notability_clear', true,
      'message', 'This username has already been used. Please choose another.'
    );
  END IF;

  -- Resolve caller identity once if authenticated
  IF v_uid IS NOT NULL THEN
    SELECT
      nullif(lower(btrim(coalesce(u.email, u.raw_user_meta_data->>'contact_email', ''))), ''),
      nullif(btrim(coalesce(u.raw_user_meta_data->>'phone_e164', '')), '')
      INTO v_auth_email, v_auth_phone
      FROM auth.users u
     WHERE u.id = v_uid;

    IF v_caller_email IS NULL THEN v_caller_email := v_auth_email; END IF;
    IF v_caller_phone IS NULL THEN v_caller_phone := v_auth_phone; END IF;
  END IF;

  -- Check dynamic reserved_usernames (public figures / brands / admin assignments)
  SELECT handle, category, entity_name, status, assigned_email, assigned_phone_e164
    INTO v_pub
    FROM public.reserved_usernames
   WHERE lower(handle) = v_clean
   LIMIT 1;

  IF FOUND THEN
    IF v_pub.status = 'allowed_override' THEN
      v_override_allowed := true;
    ELSIF v_pub.status = 'active' THEN
      IF v_caller_email IS NOT NULL
         AND v_pub.assigned_email IS NOT NULL
         AND v_caller_email = lower(btrim(v_pub.assigned_email))
         AND (
           v_pub.assigned_phone_e164 IS NULL
           OR btrim(v_pub.assigned_phone_e164) = ''
           OR (v_caller_phone IS NOT NULL AND v_caller_phone = btrim(v_pub.assigned_phone_e164))
         ) THEN
        RETURN jsonb_build_object(
          'handle', v_clean,
          'valid', true,
          'available', true,
          'reason', 'reserved_for_you',
          'reserved_for_you', true,
          'override_allowed', true,
          'cached_notability_clear', true,
          'message', 'This verified username is reserved for you!'
        );
      END IF;

      RETURN jsonb_build_object(
        'handle', v_clean,
        'valid', true,
        'available', false,
        'reason', 'public_figure_reserved',
        'reserved_category', v_pub.category,
        'reserved_for_you', false,
        'override_allowed', false,
        'cached_notability_clear', false,
        'message', '@' || v_clean || ' is reserved for a notable public figure or brand. If this is you, contact verification to claim it.'
      );
    END IF;
  END IF;

  -- Check waitlist reservations
  SELECT w.id, w.email, w.phone_e164, w.status
    INTO v_res
    FROM public.waitlist_reservations w
   WHERE lower(w.handle) = v_clean
     AND w.status = 'reserved'
   LIMIT 1;

  IF FOUND THEN
    IF v_caller_email IS NOT NULL
       AND v_caller_email = lower(v_res.email)
       AND (
         (v_caller_phone IS NOT NULL AND v_caller_phone = v_res.phone_e164)
         OR (v_caller_phone IS NULL AND v_uid IS NOT NULL)
       ) THEN
      RETURN jsonb_build_object(
        'handle', v_clean,
        'valid', true,
        'available', true,
        'reason', 'reserved_for_you',
        'reserved_for_you', true,
        'override_allowed', true,
        'cached_notability_clear', true,
        'message', 'This username is reserved for you on the waitlist!'
      );
    END IF;

    RETURN jsonb_build_object(
      'handle', v_clean,
      'valid', true,
      'available', false,
      'reason', 'waitlist_reserved',
      'reserved_for_you', false,
      'override_allowed', false,
      'cached_notability_clear', true,
      'message', 'This username has been reserved on the waitlist. Please choose another.'
    );
  END IF;

  -- Check negative notability cache so repeat checks are instant
  IF NOT v_override_allowed THEN
    SELECT EXISTS (
      SELECT 1
        FROM public.handle_notability_cache c
       WHERE lower(c.handle) = v_clean
         AND c.is_notable = false
         AND c.expires_at > now()
    ) INTO v_cache_clear;
  ELSE
    v_cache_clear := true;
  END IF;

  RETURN jsonb_build_object(
    'handle', v_clean,
    'valid', true,
    'available', true,
    'reason', 'available',
    'reserved_for_you', false,
    'override_allowed', v_override_allowed,
    'cached_notability_clear', v_cache_clear,
    'message', 'Available'
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.check_handle_availability(text, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.check_handle_availability(text, text, text) TO anon, authenticated;

-- 5. UPDATE reserve_waitlist_username TO RESPECT reserved_usernames & official impersonation patterns
CREATE OR REPLACE FUNCTION public.reserve_waitlist_username(
  p_handle text,
  p_email text,
  p_phone_e164 text,
  p_full_name text DEFAULT '',
  p_campus text DEFAULT 'ALL',
  p_referred_by text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_clean text := lower(regexp_replace(trim(leading '@' FROM coalesce(p_handle, '')), '[^a-zA-Z0-9_]', '', 'g'));
  v_email text := lower(btrim(coalesce(p_email, '')));
  v_phone text := btrim(coalesce(p_phone_e164, ''));
  v_name text := left(btrim(coalesce(p_full_name, '')), 60);
  v_campus text := coalesce(nullif(upper(btrim(coalesce(p_campus, 'ALL'))), ''), 'ALL');
  v_ref_by text := nullif(upper(btrim(coalesce(p_referred_by, ''))), '');
  v_sys_reserved text[] := ARRAY[
    'admin', 'administrator', 'root', 'support', 'help', 'system', 'official',
    'security', 'staff', 'mod', 'moderator', 'api', 'www', 'login', 'signup',
    'settings', 'explore', 'search', 'notifications', 'messages', 'null',
    'undefined', 'kruzapp', 'kruzsocial', 'waitlist', 'blog', 'download'
  ];
  v_pub record;
  v_existing record;
  v_ref_code text;
  v_row public.waitlist_reservations%ROWTYPE;
  v_total_reserved bigint := 0;
  v_attempt int := 0;
BEGIN
  IF length(v_clean) < 4 OR length(v_clean) > 15 OR v_clean !~ '^[a-z0-9_]{4,15}$' THEN
    RETURN jsonb_build_object(
      'ok', false,
      'reason', 'invalid',
      'error', 'Username must be 4–15 characters using letters, numbers, or underscores.'
    );
  END IF;

  IF v_clean = ANY(v_sys_reserved) OR private.is_official_kruz_pattern(v_clean) THEN
    RETURN jsonb_build_object(
      'ok', false,
      'reason', 'reserved',
      'error', 'This username is reserved by Kruz. Please choose another.'
    );
  END IF;

  IF v_email = '' OR v_email !~* '^[^\s@]+@[^\s@]+\.[^\s@]{2,}$' THEN
    RETURN jsonb_build_object(
      'ok', false,
      'reason', 'invalid_email',
      'error', 'Please enter a valid email address.'
    );
  END IF;

  IF v_phone !~ '^\+[1-9][0-9]{6,14}$' THEN
    RETURN jsonb_build_object(
      'ok', false,
      'reason', 'invalid_phone',
      'error', 'Please enter a valid phone number with country code.'
    );
  END IF;

  IF EXISTS (SELECT 1 FROM public.profiles WHERE lower(handle) = v_clean) THEN
    RETURN jsonb_build_object(
      'ok', false,
      'reason', 'taken',
      'error', '@' || v_clean || ' has already been used. Please choose another username.'
    );
  END IF;

  -- Check dynamic reserved_usernames (block non-assigned users)
  SELECT handle, category, status, assigned_email, assigned_phone_e164
    INTO v_pub
    FROM public.reserved_usernames
   WHERE lower(handle) = v_clean
   LIMIT 1;

  IF FOUND AND v_pub.status = 'active' THEN
    IF NOT (
      v_pub.assigned_email IS NOT NULL
      AND v_email = lower(btrim(v_pub.assigned_email))
      AND (
        v_pub.assigned_phone_e164 IS NULL
        OR btrim(v_pub.assigned_phone_e164) = ''
        OR v_phone = btrim(v_pub.assigned_phone_e164)
      )
    ) THEN
      RETURN jsonb_build_object(
        'ok', false,
        'reason', 'public_figure_reserved',
        'error', '@' || v_clean || ' is reserved for a notable public figure or brand. If this is you, contact verification to claim it.'
      );
    END IF;
  END IF;

  SELECT id, handle, status, position, referral_code
    INTO v_existing
    FROM public.waitlist_reservations
   WHERE lower(email) = v_email
     AND status IN ('reserved', 'claimed')
   LIMIT 1;
  IF FOUND THEN
    RETURN jsonb_build_object(
      'ok', false,
      'reason', 'email_exists',
      'existing_handle', v_existing.handle,
      'existing_status', v_existing.status,
      'error', 'This email address has already reserved a username on the waitlist.'
    );
  END IF;

  SELECT id, handle, status
    INTO v_existing
    FROM public.waitlist_reservations
   WHERE phone_e164 = v_phone
     AND status IN ('reserved', 'claimed')
   LIMIT 1;
  IF FOUND THEN
    RETURN jsonb_build_object(
      'ok', false,
      'reason', 'phone_exists',
      'error', 'This phone number has already reserved a username on the waitlist.'
    );
  END IF;

  IF EXISTS (
    SELECT 1 FROM public.waitlist_reservations
     WHERE lower(handle) = v_clean
       AND status IN ('reserved', 'claimed')
  ) THEN
    RETURN jsonb_build_object(
      'ok', false,
      'reason', 'waitlist_reserved',
      'error', '@' || v_clean || ' has already been reserved on the waitlist. Please choose another username.'
    );
  END IF;

  LOOP
    v_attempt := v_attempt + 1;
    v_ref_code := 'KRUZ-' || upper(substr(md5(gen_random_uuid()::text), 1, 6));
    BEGIN
      INSERT INTO public.waitlist_reservations (
        handle, email, phone_e164, full_name, campus, referral_code, referred_by, status, source
      )
      VALUES (
        v_clean, v_email, v_phone, v_name, v_campus, v_ref_code, v_ref_by, 'reserved', 'website'
      )
      RETURNING * INTO v_row;
      EXIT;
    EXCEPTION WHEN unique_violation THEN
      IF v_attempt < 3 AND NOT EXISTS (
        SELECT 1 FROM public.waitlist_reservations
         WHERE status IN ('reserved', 'claimed')
           AND (lower(handle) = v_clean OR lower(email) = v_email OR phone_e164 = v_phone)
      ) THEN
        CONTINUE;
      END IF;
      IF EXISTS (SELECT 1 FROM public.waitlist_reservations WHERE lower(handle) = v_clean AND status IN ('reserved', 'claimed')) THEN
        RETURN jsonb_build_object('ok', false, 'reason', 'waitlist_reserved', 'error', '@' || v_clean || ' was just reserved by someone else. Please choose another.');
      ELSIF EXISTS (SELECT 1 FROM public.waitlist_reservations WHERE lower(email) = v_email AND status IN ('reserved', 'claimed')) THEN
        RETURN jsonb_build_object('ok', false, 'reason', 'email_exists', 'error', 'This email address has already reserved a username on the waitlist.');
      ELSE
        RETURN jsonb_build_object('ok', false, 'reason', 'phone_exists', 'error', 'This phone number has already reserved a username on the waitlist.');
      END IF;
    END;
  END LOOP;

  SELECT count(*) INTO v_total_reserved
    FROM public.waitlist_reservations
   WHERE status = 'reserved';

  RETURN jsonb_build_object(
    'ok', true,
    'id', v_row.id,
    'position', v_row.position,
    'handle', v_row.handle,
    'campus', v_row.campus,
    'referral_code', v_row.referral_code,
    'status', v_row.status,
    'created_at', v_row.created_at,
    'total_reserved', v_total_reserved
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.reserve_waitlist_username(text, text, text, text, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.reserve_waitlist_username(text, text, text, text, text, text) TO anon, authenticated;

-- 6. UPDATE suggest_available_handles TO EXCLUDE ACTIVE reserved_usernames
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
  IF v_base = '' THEN
    v_base := 'kruz';
  END IF;
  v_base := trim(both '_' from left(v_base, 15));
  IF char_length(v_base) < 4 THEN
    v_base := left(v_base || 'kruz', 8);
  END IF;

  WITH raw_candidates(ord, cand) AS (
    VALUES
      (1,  v_base),
      (2,  trim(both '_' from left(v_base, 12)) || '_ng'),
      (3,  trim(both '_' from left(v_base, 10)) || '_live'),
      (4,  trim(both '_' from left(v_base, 12)) || '_hq'),
      (5,  'its' || trim(both '_' from left(v_base, 12))),
      (6,  'real_' || trim(both '_' from left(v_base, 10))),
      (7,  'hey_' || trim(both '_' from left(v_base, 11))),
      (8,  trim(both '_' from left(v_base, 13)) || '_x'),
      (9,  trim(both '_' from left(v_base, 12)) || '_01'),
      (10, trim(both '_' from left(v_base, 12)) || '_26'),
      (11, trim(both '_' from left(v_base, 13)) || '24'),
      (12, trim(both '_' from left(v_base, 13)) || '99'),
      (13, trim(both '_' from left(v_base, 11)) || '_app')
    UNION ALL
    SELECT 100 + g, trim(both '_' from left(v_base, 12)) || '_' || g::text
    FROM generate_series(10, 99) AS g
  ),
  deduped AS (
    SELECT cand, min(ord) AS ord
    FROM raw_candidates
    WHERE cand ~ '^[a-z0-9_]{4,15}$'
      AND cand <> v_exclude
      AND NOT (cand = ANY(v_reserved))
      AND NOT private.is_official_kruz_pattern(cand)
    GROUP BY cand
  ),
  available AS (
    SELECT d.cand, d.ord
    FROM deduped d
    WHERE NOT EXISTS (
      SELECT 1 FROM public.profiles p WHERE lower(p.handle) = d.cand
    )
      AND NOT EXISTS (
        SELECT 1 FROM public.waitlist_reservations w
         WHERE lower(w.handle) = d.cand AND w.status = 'reserved'
      )
      AND NOT EXISTS (
        SELECT 1 FROM public.reserved_usernames r
         WHERE lower(r.handle) = d.cand AND r.status = 'active'
      )
    ORDER BY d.ord
    LIMIT v_limit
  )
  SELECT coalesce(jsonb_agg(cand ORDER BY ord), '[]'::jsonb)
    INTO v_result
    FROM available;

  RETURN v_result;
END;
$function$;

REVOKE ALL ON FUNCTION public.suggest_available_handles(text, text, integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.suggest_available_handles(text, text, integer) TO anon, authenticated;

-- 7. UPDATE PROFILE GUARD TRIGGER & handle_new_auth_user() TO PROTECT reserved_usernames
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
  IF v_clean = '' THEN
    RETURN NEW;
  END IF;

  IF TG_OP = 'UPDATE' AND lower(coalesce(OLD.handle, '')) = v_clean THEN
    RETURN NEW;
  END IF;

  SELECT
    nullif(lower(btrim(coalesce(u.email, u.raw_user_meta_data->>'contact_email', ''))), ''),
    nullif(btrim(coalesce(u.raw_user_meta_data->>'phone_e164', '')), '')
    INTO v_user_email, v_user_phone
    FROM auth.users u
   WHERE u.id = NEW.id;

  -- Check public-figure / brand / admin reserved_usernames
  SELECT handle, status, assigned_email, assigned_phone_e164
    INTO v_pub
    FROM public.reserved_usernames
   WHERE lower(handle) = v_clean
   LIMIT 1;

  IF FOUND AND v_pub.status = 'active' THEN
    IF v_user_email IS NOT NULL
       AND v_pub.assigned_email IS NOT NULL
       AND v_user_email = lower(btrim(v_pub.assigned_email))
       AND (
         v_pub.assigned_phone_e164 IS NULL
         OR btrim(v_pub.assigned_phone_e164) = ''
         OR (v_user_phone IS NOT NULL AND v_user_phone = btrim(v_pub.assigned_phone_e164))
       ) THEN
      UPDATE public.reserved_usernames
         SET status = 'claimed_verified',
             updated_at = now()
       WHERE lower(handle) = v_clean;
    ELSE
      RAISE EXCEPTION 'This username is reserved for a notable public figure or brand. Please choose another.'
        USING ERRCODE = '23505';
    END IF;
  END IF;

  -- Check waitlist reservations
  SELECT id, email, phone_e164
    INTO v_res
    FROM public.waitlist_reservations
   WHERE lower(handle) = v_clean
     AND status = 'reserved'
   LIMIT 1;

  IF NOT FOUND THEN
    RETURN NEW;
  END IF;

  IF v_user_email IS NOT NULL
     AND v_user_email = lower(v_res.email)
     AND (v_user_phone IS NULL OR v_user_phone = v_res.phone_e164) THEN
    UPDATE public.waitlist_reservations
       SET status = 'claimed',
           claimed_by_user_id = NEW.id,
           claimed_at = now(),
           updated_at = now()
     WHERE id = v_res.id;
    RETURN NEW;
  END IF;

  RAISE EXCEPTION 'This username has been reserved on the waitlist. Please choose another.'
    USING ERRCODE = '23505';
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
  v_meta_handle text;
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
  v_meta_handle := lower(regexp_replace(coalesce(v_meta->>'handle', ''), '[^a-z0-9_]', '', 'g'));
  v_meta_name := nullif(btrim(coalesce(v_meta->>'display_name', v_meta->>'full_name', v_meta->>'name', '')), '');
  v_campus := coalesce(nullif(btrim(v_meta->>'campus'), ''), nullif(btrim(v_meta->>'home_hub'), ''), 'ALL');
  v_hub := coalesce(nullif(btrim(v_meta->>'home_hub'), ''), nullif(v_campus, 'ALL'), 'Lagos');
  v_avatar := nullif(btrim(coalesce(v_meta->>'avatar_url', v_meta->>'picture', '')), '');

  v_gender := lower(nullif(btrim(coalesce(v_meta->>'gender', '')), ''));
  IF v_gender NOT IN ('female', 'male', 'non_binary', 'prefer_not_to_say') THEN
    v_gender := NULL;
  END IF;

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

  IF char_length(v_meta_handle) BETWEEN 4 AND 15
     AND NOT private.is_official_kruz_pattern(v_meta_handle)
     AND NOT EXISTS (SELECT 1 FROM public.profiles WHERE lower(handle) = v_meta_handle) THEN
    v_can_use_handle := true;

    SELECT status, assigned_email, assigned_phone_e164
      INTO v_pub
      FROM public.reserved_usernames
     WHERE lower(handle) = v_meta_handle
     LIMIT 1;
    IF FOUND AND v_pub.status = 'active' THEN
      IF NOT (
        v_email <> ''
        AND v_pub.assigned_email IS NOT NULL
        AND v_email = lower(btrim(v_pub.assigned_email))
        AND (
          v_pub.assigned_phone_e164 IS NULL
          OR btrim(v_pub.assigned_phone_e164) = ''
          OR v_phone IS NULL
          OR v_phone = btrim(v_pub.assigned_phone_e164)
        )
      ) THEN
        v_can_use_handle := false;
      END IF;
    END IF;

    IF v_can_use_handle THEN
      SELECT id, email, phone_e164
        INTO v_res
        FROM public.waitlist_reservations
       WHERE lower(handle) = v_meta_handle
         AND status = 'reserved'
       LIMIT 1;
      IF FOUND THEN
        IF NOT (
          v_email <> ''
          AND v_email = lower(v_res.email)
          AND (v_phone IS NULL OR v_phone = v_res.phone_e164)
        ) THEN
          v_can_use_handle := false;
        END IF;
      END IF;
    END IF;
  END IF;

  IF v_can_use_handle THEN
    v_handle := v_meta_handle;
  ELSE
    v_raw_handle := CASE
      WHEN char_length(v_meta_handle) >= 4 THEN v_meta_handle
      ELSE lower(regexp_replace(split_part(coalesce(new.email, 'user'), '@', 1), '[^a-z0-9_]', '', 'g'))
    END;
    IF char_length(v_raw_handle) < 4 THEN
      v_raw_handle := 'kruz';
    END IF;
    v_handle := left(v_raw_handle, 8) || '_' || substr(replace(new.id::text, '-', ''), 1, 6);
  END IF;

  v_name := left(
    coalesce(
      v_meta_name,
      nullif(btrim(split_part(coalesce(new.email, 'Kruz'), '@', 1)), ''),
      'Kruz User'
    ),
    50
  );

  INSERT INTO public.profiles (
    id, handle, display_name, campus, home_hub, avatar_url, dob, gender, interests,
    account_tier, kz_balance, lifetime_earned_kz
  )
  VALUES (
    new.id, v_handle, v_name, v_campus, v_hub, v_avatar, v_dob, v_gender, v_interests,
    'free', 0.00, 0.00
  )
  ON CONFLICT (id) DO NOTHING;

  RETURN new;
END;
$function$;

-- 8. SERVICE-ONLY RPC TO PERSIST AUTOMATIC NOTABILITY DETECTIONS (never overwrites admin overrides)
CREATE OR REPLACE FUNCTION public.service_upsert_notability_result(
  p_handle text,
  p_is_notable boolean,
  p_category text DEFAULT 'public_figure',
  p_entity_name text DEFAULT '',
  p_entity_id text DEFAULT NULL,
  p_confidence numeric DEFAULT 0.900,
  p_sitelinks_count integer DEFAULT 0,
  p_match_reason text DEFAULT '',
  p_metadata jsonb DEFAULT '{}'::jsonb
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_clean text := lower(regexp_replace(trim(leading '@' FROM coalesce(p_handle, '')), '[^a-zA-Z0-9_]', '', 'g'));
  v_cat text := CASE WHEN p_category IN ('public_figure', 'brand', 'official', 'policy') THEN p_category ELSE 'public_figure' END;
  v_existing_status text;
BEGIN
  IF length(v_clean) < 4 OR length(v_clean) > 15 THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Invalid handle');
  END IF;

  INSERT INTO public.handle_notability_cache (handle, is_notable, result, checked_at, expires_at)
  VALUES (
    v_clean,
    coalesce(p_is_notable, false),
    jsonb_build_object(
      'category', v_cat,
      'entity_name', coalesce(p_entity_name, ''),
      'entity_id', p_entity_id,
      'confidence', coalesce(p_confidence, 0),
      'sitelinks_count', coalesce(p_sitelinks_count, 0),
      'match_reason', coalesce(p_match_reason, '')
    ),
    now(),
    CASE WHEN coalesce(p_is_notable, false) THEN now() + interval '90 days' ELSE now() + interval '14 days' END
  )
  ON CONFLICT (handle) DO UPDATE
    SET is_notable = EXCLUDED.is_notable,
        result = EXCLUDED.result,
        checked_at = now(),
        expires_at = EXCLUDED.expires_at;

  IF coalesce(p_is_notable, false) THEN
    SELECT status INTO v_existing_status
      FROM public.reserved_usernames
     WHERE handle = v_clean;

    IF v_existing_status IS NULL THEN
      INSERT INTO public.reserved_usernames (
        handle, category, entity_name, entity_source, entity_id,
        confidence, sitelinks_count, match_reason, status, metadata
      )
      VALUES (
        v_clean, v_cat, left(coalesce(p_entity_name, ''), 120), 'wikidata', p_entity_id,
        least(greatest(coalesce(p_confidence, 0.900), 0), 1),
        greatest(coalesce(p_sitelinks_count, 0), 0),
        left(coalesce(p_match_reason, ''), 64),
        'active',
        coalesce(p_metadata, '{}'::jsonb)
      )
      ON CONFLICT (handle) DO NOTHING;
    ELSIF v_existing_status = 'active' THEN
      UPDATE public.reserved_usernames
         SET entity_name = CASE WHEN entity_name = '' THEN left(coalesce(p_entity_name, ''), 120) ELSE entity_name END,
             entity_id = coalesce(entity_id, p_entity_id),
             sitelinks_count = greatest(sitelinks_count, coalesce(p_sitelinks_count, 0)),
             confidence = greatest(confidence, least(greatest(coalesce(p_confidence, 0.900), 0), 1)),
             updated_at = now()
       WHERE handle = v_clean AND entity_source = 'wikidata';
    END IF;
  END IF;

  RETURN jsonb_build_object('ok', true, 'handle', v_clean, 'is_notable', coalesce(p_is_notable, false));
END;
$function$;

REVOKE ALL ON FUNCTION public.service_upsert_notability_result(text, boolean, text, text, text, numeric, integer, text, jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.service_upsert_notability_result(text, boolean, text, text, text, numeric, integer, text, jsonb) TO service_role;

-- 9. ADMIN RESERVED USERNAMES RPCs
CREATE OR REPLACE FUNCTION public.admin_list_reserved_usernames(
  p_status text DEFAULT NULL,
  p_query text DEFAULT '',
  p_limit integer DEFAULT 200
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_q text := lower(btrim(coalesce(p_query, '')));
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  RETURN coalesce((
    SELECT jsonb_agg(row_to_json(r)::jsonb ORDER BY r.updated_at DESC)
    FROM (
      SELECT handle, category, entity_name, entity_source, entity_id,
             confidence, sitelinks_count, match_reason, status,
             assigned_email, assigned_phone_e164, notes, metadata,
             created_at, updated_at
      FROM public.reserved_usernames
      WHERE (p_status IS NULL OR p_status = '' OR p_status = 'all' OR status = p_status)
        AND (
          v_q = ''
          OR lower(handle) LIKE '%' || v_q || '%'
          OR lower(entity_name) LIKE '%' || v_q || '%'
          OR lower(category) LIKE '%' || v_q || '%'
          OR lower(coalesce(assigned_email, '')) LIKE '%' || v_q || '%'
        )
      ORDER BY updated_at DESC
      LIMIT least(greatest(coalesce(p_limit, 200), 1), 500)
    ) r
  ), '[]'::jsonb);
END;
$function$;

REVOKE ALL ON FUNCTION public.admin_list_reserved_usernames(text, text, integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_list_reserved_usernames(text, text, integer) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_upsert_reserved_username(
  p_handle text,
  p_category text DEFAULT 'public_figure',
  p_entity_name text DEFAULT '',
  p_status text DEFAULT 'active',
  p_assigned_email text DEFAULT NULL,
  p_assigned_phone_e164 text DEFAULT NULL,
  p_notes text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_clean text := lower(regexp_replace(trim(leading '@' FROM coalesce(p_handle, '')), '[^a-zA-Z0-9_]', '', 'g'));
  v_cat text := CASE WHEN p_category IN ('public_figure', 'brand', 'official', 'policy') THEN p_category ELSE 'public_figure' END;
  v_status text := CASE WHEN p_status IN ('active', 'allowed_override', 'claimed_verified') THEN p_status ELSE 'active' END;
  v_email text := nullif(lower(btrim(coalesce(p_assigned_email, ''))), '');
  v_phone text := nullif(btrim(coalesce(p_assigned_phone_e164, '')), '');
  v_row public.reserved_usernames%ROWTYPE;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  IF length(v_clean) < 4 OR length(v_clean) > 15 THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Handle must be 4–15 characters using letters, numbers, or underscores.');
  END IF;

  INSERT INTO public.reserved_usernames (
    handle, category, entity_name, entity_source, status,
    assigned_email, assigned_phone_e164, notes, confidence, match_reason
  )
  VALUES (
    v_clean, v_cat, left(btrim(coalesce(p_entity_name, '')), 120), 'admin', v_status,
    v_email, v_phone, left(btrim(coalesce(p_notes, '')), 300), 1.000, 'admin_manual'
  )
  ON CONFLICT (handle) DO UPDATE
    SET category = EXCLUDED.category,
        entity_name = CASE WHEN EXCLUDED.entity_name <> '' THEN EXCLUDED.entity_name ELSE public.reserved_usernames.entity_name END,
        status = EXCLUDED.status,
        assigned_email = EXCLUDED.assigned_email,
        assigned_phone_e164 = EXCLUDED.assigned_phone_e164,
        notes = EXCLUDED.notes,
        updated_at = now()
  RETURNING * INTO v_row;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    (SELECT auth.uid()),
    coalesce((SELECT email FROM auth.users WHERE id = (SELECT auth.uid())), 'admin'),
    'reserved_handle_upserted',
    'reserved_username',
    v_clean,
    jsonb_build_object('category', v_row.category, 'status', v_row.status, 'entity_name', v_row.entity_name)
  );

  RETURN jsonb_build_object('ok', true, 'row', to_jsonb(v_row));
END;
$function$;

REVOKE ALL ON FUNCTION public.admin_upsert_reserved_username(text, text, text, text, text, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_upsert_reserved_username(text, text, text, text, text, text, text) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_delete_reserved_username(p_handle text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_clean text := lower(regexp_replace(trim(leading '@' FROM coalesce(p_handle, '')), '[^a-zA-Z0-9_]', '', 'g'));
  v_deleted text;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;

  DELETE FROM public.reserved_usernames
   WHERE lower(handle) = v_clean
  RETURNING handle INTO v_deleted;

  IF v_deleted IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Reserved username not found.');
  END IF;

  DELETE FROM public.handle_notability_cache WHERE lower(handle) = v_clean;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    (SELECT auth.uid()),
    coalesce((SELECT email FROM auth.users WHERE id = (SELECT auth.uid())), 'admin'),
    'reserved_handle_deleted',
    'reserved_username',
    v_deleted,
    jsonb_build_object('handle', v_deleted)
  );

  RETURN jsonb_build_object('ok', true, 'handle', v_deleted);
END;
$function$;

REVOKE ALL ON FUNCTION public.admin_delete_reserved_username(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_delete_reserved_username(text) TO authenticated;
