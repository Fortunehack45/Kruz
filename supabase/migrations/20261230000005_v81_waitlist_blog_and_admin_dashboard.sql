-- ============================================================================
-- v81: Waitlist Username Preservation, Website Blog CMS & Admin Dashboard Fix
-- ============================================================================

-- 1. WAITLIST RESERVATIONS (1 username per email + phone)
CREATE TABLE IF NOT EXISTS public.waitlist_reservations (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  position bigint GENERATED ALWAYS AS IDENTITY,
  handle text NOT NULL,
  email text NOT NULL,
  phone_e164 text NOT NULL,
  full_name text NOT NULL DEFAULT '',
  campus text NOT NULL DEFAULT 'ALL',
  referral_code text NOT NULL UNIQUE,
  referred_by text NULL,
  status text NOT NULL DEFAULT 'reserved' CHECK (status IN ('reserved', 'claimed', 'released')),
  claimed_by_user_id uuid NULL REFERENCES auth.users(id) ON DELETE SET NULL,
  claimed_at timestamptz NULL,
  source text NOT NULL DEFAULT 'website',
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

-- Strict 1-username-per-(email + phone) partial unique indexes
CREATE UNIQUE INDEX IF NOT EXISTS idx_waitlist_active_handle
  ON public.waitlist_reservations (lower(handle))
  WHERE status IN ('reserved', 'claimed');

CREATE UNIQUE INDEX IF NOT EXISTS idx_waitlist_active_email
  ON public.waitlist_reservations (lower(email))
  WHERE status IN ('reserved', 'claimed');

CREATE UNIQUE INDEX IF NOT EXISTS idx_waitlist_active_phone
  ON public.waitlist_reservations (phone_e164)
  WHERE status IN ('reserved', 'claimed');

CREATE INDEX IF NOT EXISTS idx_waitlist_status_created
  ON public.waitlist_reservations (status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_waitlist_claimed_by_user_id
  ON public.waitlist_reservations (claimed_by_user_id)
  WHERE claimed_by_user_id IS NOT NULL;

ALTER TABLE public.waitlist_reservations ENABLE ROW LEVEL SECURITY;

-- Private PII (email/phone): no public direct SELECT/INSERT/UPDATE/DELETE policies.
-- Only Kruz admins can read/manage rows directly; public interacts strictly via SECURITY DEFINER RPCs.
DROP POLICY IF EXISTS waitlist_admin_select ON public.waitlist_reservations;
CREATE POLICY waitlist_admin_select
  ON public.waitlist_reservations
  FOR SELECT
  TO authenticated
  USING (private.is_kruz_admin());

DROP POLICY IF EXISTS waitlist_admin_update ON public.waitlist_reservations;
CREATE POLICY waitlist_admin_update
  ON public.waitlist_reservations
  FOR UPDATE
  TO authenticated
  USING (private.is_kruz_admin())
  WITH CHECK (private.is_kruz_admin());

DROP POLICY IF EXISTS waitlist_admin_delete ON public.waitlist_reservations;
CREATE POLICY waitlist_admin_delete
  ON public.waitlist_reservations
  FOR DELETE
  TO authenticated
  USING (private.is_kruz_admin());

-- 2. HANDLE AVAILABILITY (drop 1-arg overload so PostgREST /rpc/check_handle_availability is unambiguous)
DROP FUNCTION IF EXISTS public.check_handle_availability(text);
DROP FUNCTION IF EXISTS public.check_handle_availability(text, text, text);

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
  v_res record;
  v_caller_email text := nullif(lower(btrim(coalesce(p_email, ''))), '');
  v_caller_phone text := nullif(btrim(coalesce(p_phone_e164, '')), '');
  v_auth_email text;
  v_auth_phone text;
BEGIN
  IF length(v_clean) < 4 OR length(v_clean) > 15 THEN
    RETURN jsonb_build_object(
      'handle', v_clean,
      'valid', false,
      'available', false,
      'reason', 'invalid',
      'reserved_for_you', false,
      'message', 'Use 4 to 15 letters, numbers, or underscores.'
    );
  END IF;

  IF v_clean = ANY(v_reserved) THEN
    RETURN jsonb_build_object(
      'handle', v_clean,
      'valid', true,
      'available', false,
      'reason', 'reserved',
      'reserved_for_you', false,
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
      'message', 'This username has already been used. Please choose another.'
    );
  END IF;

  -- Check waitlist reservations
  SELECT w.id, w.email, w.phone_e164, w.status
    INTO v_res
    FROM public.waitlist_reservations w
   WHERE lower(w.handle) = v_clean
     AND w.status = 'reserved'
   LIMIT 1;

  IF FOUND THEN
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
        'message', 'This username is reserved for you on the waitlist!'
      );
    END IF;

    RETURN jsonb_build_object(
      'handle', v_clean,
      'valid', true,
      'available', false,
      'reason', 'waitlist_reserved',
      'reserved_for_you', false,
      'message', 'This username has been reserved on the waitlist. Please choose another.'
    );
  END IF;

  RETURN jsonb_build_object(
    'handle', v_clean,
    'valid', true,
    'available', true,
    'reason', 'available',
    'reserved_for_you', false,
    'message', 'Available'
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.check_handle_availability(text, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.check_handle_availability(text, text, text) TO anon, authenticated;

-- 3. PUBLIC WAITLIST RPCs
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

  IF v_clean = ANY(v_sys_reserved) THEN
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

CREATE OR REPLACE FUNCTION public.lookup_waitlist_reservation(
  p_email text,
  p_phone_e164 text
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_email text := lower(btrim(coalesce(p_email, '')));
  v_phone text := btrim(coalesce(p_phone_e164, ''));
  v_row record;
BEGIN
  IF v_email = '' OR v_phone = '' THEN
    RETURN jsonb_build_object('ok', true, 'found', false, 'error', 'Enter both your email and phone number.');
  END IF;

  SELECT handle, position, status, referral_code, campus, full_name, created_at, claimed_at
    INTO v_row
    FROM public.waitlist_reservations
   WHERE lower(email) = v_email
     AND phone_e164 = v_phone
   ORDER BY created_at DESC
   LIMIT 1;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', true, 'found', false);
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'found', true,
    'handle', v_row.handle,
    'position', v_row.position,
    'status', v_row.status,
    'referral_code', v_row.referral_code,
    'campus', v_row.campus,
    'full_name', v_row.full_name,
    'created_at', v_row.created_at,
    'claimed_at', v_row.claimed_at
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.lookup_waitlist_reservation(text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.lookup_waitlist_reservation(text, text) TO anon, authenticated;

CREATE OR REPLACE FUNCTION public.get_waitlist_public_stats()
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
  SELECT jsonb_build_object(
    'total_reserved', count(*) FILTER (WHERE status = 'reserved'),
    'total_claimed', count(*) FILTER (WHERE status = 'claimed'),
    'total_count', count(*) FILTER (WHERE status IN ('reserved', 'claimed'))
  )
  FROM public.waitlist_reservations;
$function$;

REVOKE ALL ON FUNCTION public.get_waitlist_public_stats() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.get_waitlist_public_stats() TO anon, authenticated;

-- 4. UPDATE suggest_available_handles TO EXCLUDE WAITLIST-RESERVED HANDLES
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

-- 5. WAITLIST HANDLE GUARD TRIGGER ON public.profiles + UPDATE handle_new_auth_user()
CREATE OR REPLACE FUNCTION private.trg_profiles_guard_waitlist_handle()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_clean text := lower(btrim(coalesce(NEW.handle, '')));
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

  SELECT id, email, phone_e164
    INTO v_res
    FROM public.waitlist_reservations
   WHERE lower(handle) = v_clean
     AND status = 'reserved'
   LIMIT 1;

  IF NOT FOUND THEN
    RETURN NEW;
  END IF;

  SELECT
    nullif(lower(btrim(coalesce(u.email, u.raw_user_meta_data->>'contact_email', ''))), ''),
    nullif(btrim(coalesce(u.raw_user_meta_data->>'phone_e164', '')), '')
    INTO v_user_email, v_user_phone
    FROM auth.users u
   WHERE u.id = NEW.id;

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

DROP TRIGGER IF EXISTS trg_profiles_guard_waitlist_handle ON public.profiles;
CREATE TRIGGER trg_profiles_guard_waitlist_handle
  BEFORE INSERT OR UPDATE OF handle
  ON public.profiles
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_profiles_guard_waitlist_handle();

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
     AND NOT EXISTS (SELECT 1 FROM public.profiles WHERE lower(handle) = v_meta_handle) THEN
    SELECT id, email, phone_e164
      INTO v_res
      FROM public.waitlist_reservations
     WHERE lower(handle) = v_meta_handle
       AND status = 'reserved'
     LIMIT 1;
    IF NOT FOUND THEN
      v_can_use_handle := true;
    ELSIF v_email <> ''
      AND v_email = lower(v_res.email)
      AND (v_phone IS NULL OR v_phone = v_res.phone_e164) THEN
      v_can_use_handle := true;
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

-- 6. WEBSITE BLOG POSTS CMS TABLE
CREATE TABLE IF NOT EXISTS public.website_blog_posts (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  slug text NOT NULL UNIQUE,
  title text NOT NULL,
  short_card_title text NOT NULL,
  category text NOT NULL DEFAULT 'Product',
  category_pill_class text NOT NULL DEFAULT 'bg-[#22C55E] text-[#0C0C0E]',
  author_name text NOT NULL DEFAULT 'Kruz Product Team',
  author_role text NOT NULL DEFAULT 'Editorial',
  read_time text NOT NULL DEFAULT '4 min read',
  visual_type text NOT NULL DEFAULT 'photo' CHECK (visual_type IN ('photo', 'age-verification', 'safeblur', 'moderation')),
  cover_image_url text NULL,
  excerpt text NOT NULL DEFAULT '',
  content_markdown text NOT NULL DEFAULT '',
  lead_paragraphs jsonb NOT NULL DEFAULT '[]'::jsonb,
  sections jsonb NOT NULL DEFAULT '[]'::jsonb,
  tags text[] NOT NULL DEFAULT '{}'::text[],
  meta_description text NOT NULL DEFAULT '',
  featured boolean NOT NULL DEFAULT false,
  status text NOT NULL DEFAULT 'draft' CHECK (status IN ('draft', 'published', 'archived')),
  published_at timestamptz NULL,
  views_count integer NOT NULL DEFAULT 0,
  created_by uuid NULL REFERENCES auth.users(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_website_blog_status_pub
  ON public.website_blog_posts (status, featured DESC, published_at DESC NULLS LAST);

CREATE INDEX IF NOT EXISTS idx_website_blog_created_by
  ON public.website_blog_posts (created_by)
  WHERE created_by IS NOT NULL;

ALTER TABLE public.website_blog_posts ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS website_blog_public_select ON public.website_blog_posts;
CREATE POLICY website_blog_public_select
  ON public.website_blog_posts
  FOR SELECT
  TO anon, authenticated
  USING (status = 'published' OR private.is_kruz_admin());

DROP POLICY IF EXISTS website_blog_admin_insert ON public.website_blog_posts;
CREATE POLICY website_blog_admin_insert
  ON public.website_blog_posts
  FOR INSERT
  TO authenticated
  WITH CHECK (private.is_kruz_admin());

DROP POLICY IF EXISTS website_blog_admin_update ON public.website_blog_posts;
CREATE POLICY website_blog_admin_update
  ON public.website_blog_posts
  FOR UPDATE
  TO authenticated
  USING (private.is_kruz_admin())
  WITH CHECK (private.is_kruz_admin());

DROP POLICY IF EXISTS website_blog_admin_delete ON public.website_blog_posts;
CREATE POLICY website_blog_admin_delete
  ON public.website_blog_posts
  FOR DELETE
  TO authenticated
  USING (private.is_kruz_admin());

-- Seed the 4 existing Kruz website articles
INSERT INTO public.website_blog_posts (
  slug, title, short_card_title, category, category_pill_class,
  author_name, read_time, visual_type, cover_image_url, excerpt,
  lead_paragraphs, sections, tags, featured, status, published_at
) VALUES
(
  'inside-the-kruz-post-market',
  'How the Kruz Post Market Helps Creators Earn From Day One',
  'How the Kruz Post Market Helps Creators Earn From Day One',
  'Economy',
  'bg-[#FF9F0A] text-[#0C0C0E]',
  'Kruz Product Team',
  '4 min read',
  'photo',
  '/src/assets/images/yubo_blog_genz_obsession_1797844994626.jpg',
  'A closer look at how Kruz combines a Naira wallet, Kruz Points, and transparent post pricing so creators do not have to wait for ad revenue.',
  '["Most social platforms ask creators to build an audience for years before seeing a meaningful payout. Even then, ad revenue is unpredictable and heavily weighted toward a small fraction of accounts.","We built the Kruz Post Market and Dual Wallet to give creators a simpler path. Supporters can back standout posts directly, unlock paid Squads, or send instant tips in Naira through Paystack without leaving the app."]'::jsonb,
  '[{"heading":"Clear pricing and transparent records","paragraphs":["Every transaction on Kruz is designed to be straightforward to understand and verify. Cash balances stay separate from non-cash Kruz Points (KZ), and every tip, subscription, or withdrawal generates a downloadable receipt.","Behind the scenes, our pricing engine runs the same exact integer calculations across Android, iOS, and Web so balances and fees always stay consistent across devices."],"widget":"obsession-tags"},{"heading":"Privacy controls built into your wallet","paragraphs":["Checking your balance in public should feel comfortable. Your Kruz Wallet includes one-tap Hide Balance mode, PIN protection for withdrawals, and fast local bank payouts."]}]'::jsonb,
  ARRAY['economy', 'creators', 'wallet'],
  true,
  'published',
  now() - interval '2 days'
),
(
  'kruz-spaces-vibematch-dynamic-island',
  'Introducing Kruz Spaces: Live Audio Rooms and Instant Replays',
  'Introducing Kruz Spaces: Live Audio Rooms and Instant Replays',
  'Product',
  'bg-[#22C55E] text-[#0C0C0E]',
  'Kruz Product Team',
  '3 min read',
  'age-verification',
  NULL,
  'Host live audio conversations with your Squad, invite co-hosts on stage, keep listening in the background, and share recordings afterward.',
  '["Some of the best conversations on campus happen late at night or right after an event. Kruz Spaces lets anyone start a live audio room in seconds or schedule a session ahead of time for their Squad.","Hosts have straightforward controls to invite co-hosts, manage speaker requests, and mute disruptions. When a room wraps up, recorded Space Replays let members catch up on what they missed."]'::jsonb,
  '[{"heading":"Listen smoothly while multitasking","paragraphs":["You should not have to keep one screen open just to stay in a conversation. Kruz Spaces continues playing cleanly in the background on both iOS and Android, with lock-screen controls and Dynamic Island support on compatible iPhones.","When you want to meet someone new from another campus, VibeMatch connects you with people who share your interests for quick voice or video conversations."],"widget":"age-verification-demo"},{"heading":"Manage multiple accounts with ease","paragraphs":["Many students and creators run a personal profile alongside a club, media page, or business account. Kruz lets you stay signed into up to 10 accounts on one device and automatically switches to the right profile when you tap a notification."]}]'::jsonb,
  ARRAY['spaces', 'audio', 'vibematch'],
  false,
  'published',
  now() - interval '6 days'
),
(
  'mask-mode-and-dm-privacy',
  'Mask Mode and Message Requests: How We Keep Campus Squads Safe',
  'Mask Mode and Message Requests: Keeping Campus Squads Safe',
  'Safety',
  'bg-[#818CF8] text-[#0C0C0E]',
  'Kruz Trust & Safety',
  '3 min read',
  'safeblur',
  NULL,
  'Open conversation only works when people feel protected. Here is how our privacy controls, Message Requests, and moderation tools work together.',
  '["Campus Squads are meant for honest conversation, whether you are asking for advice, sharing campus news, or posting anonymously through Mask Mode. At the same time, privacy should never come at the expense of personal safety.","That is why every Kruz account includes built-in Message Requests and customizable DM settings. Messages from people you do not follow are filtered out of your primary inbox until you choose to accept them."]'::jsonb,
  '[{"heading":"You decide who can reach you","paragraphs":["In your privacy settings, you can allow direct messages from everyone, restrict them to mutual connections, or route unfamiliar senders to Message Requests. From there, you can preview, accept, mute, or report with a single tap."],"widget":"safeblur-demo"},{"heading":"Clear accountability behind Mask Mode","paragraphs":["Mask Mode hides your display name from other members inside participating Squads, not from our safety systems. If someone violates our Community Guidelines while masked, moderators can still investigate and take action on the underlying account."]}]'::jsonb,
  ARRAY['safety', 'privacy', 'squads'],
  false,
  'published',
  now() - interval '12 days'
),
(
  'engineering-kruz-for-2gb-ram',
  'Why We Built Kruz Natively for Every Phone',
  'Why We Built Kruz Natively for Every Phone',
  'Engineering',
  'bg-[#FF5A36] text-[#0C0C0E]',
  'Kruz Engineering',
  '4 min read',
  'moderation',
  NULL,
  'A look at how our mobile and systems team keeps scrolling, video playback, and live audio responsive on entry-level Android and iOS devices.',
  '["Too many modern social apps feel fast only on brand-new flagship phones. On devices with 2 GB of RAM or variable mobile connections, heavy cross-platform wrappers stutter, drain battery, and crash mid-call.","From the start, we chose to build Kruz natively in Kotlin for Android and SwiftUI for iOS, paired with a shared Rust core for consistent ranking and pricing logic across platforms."]'::jsonb,
  '[{"heading":"Designed for low memory and real-world networks","paragraphs":["Strict image memory budgets, adaptive media sizing, and careful app-size optimization keep Kruz light on storage and memory. Combined with customizable feed filters and muted keywords, the experience stays calm, fast, and dependable every day."],"widget":"muted-words-demo"}]'::jsonb,
  ARRAY['engineering', 'performance', 'rust'],
  false,
  'published',
  now() - interval '20 days'
)
ON CONFLICT (slug) DO NOTHING;

-- Public blog RPCs
CREATE OR REPLACE FUNCTION public.list_published_blog_posts(
  p_category text DEFAULT NULL,
  p_query text DEFAULT NULL,
  p_limit integer DEFAULT 50
)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
  SELECT coalesce(jsonb_agg(row_to_json(t)::jsonb), '[]'::jsonb)
  FROM (
    SELECT
      id, slug, title, short_card_title, category, category_pill_class,
      author_name, author_role, read_time, visual_type, cover_image_url,
      excerpt, content_markdown, lead_paragraphs, sections, tags,
      meta_description, featured, status, published_at, views_count, created_at, updated_at
    FROM public.website_blog_posts
    WHERE status = 'published'
      AND (nullif(btrim(coalesce(p_category, '')), '') IS NULL OR lower(p_category) = 'all' OR lower(category) = lower(btrim(p_category)))
      AND (
        nullif(btrim(coalesce(p_query, '')), '') IS NULL
        OR title ILIKE '%' || btrim(p_query) || '%'
        OR excerpt ILIKE '%' || btrim(p_query) || '%'
        OR content_markdown ILIKE '%' || btrim(p_query) || '%'
      )
    ORDER BY featured DESC, coalesce(published_at, created_at) DESC
    LIMIT least(greatest(coalesce(p_limit, 50), 1), 100)
  ) t;
$function$;

REVOKE ALL ON FUNCTION public.list_published_blog_posts(text, text, integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_published_blog_posts(text, text, integer) TO anon, authenticated;

CREATE OR REPLACE FUNCTION public.get_published_blog_post(p_slug text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_row public.website_blog_posts%ROWTYPE;
BEGIN
  UPDATE public.website_blog_posts
     SET views_count = views_count + 1
   WHERE lower(slug) = lower(btrim(coalesce(p_slug, '')))
     AND status = 'published'
  RETURNING * INTO v_row;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Article not found.');
  END IF;

  RETURN jsonb_build_object('ok', true, 'post', to_jsonb(v_row));
END;
$function$;

REVOKE ALL ON FUNCTION public.get_published_blog_post(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.get_published_blog_post(text) TO anon, authenticated;

-- 7. UPGRADE public.admin_overview() — FIXES USERS COUNT + ADDS 30-DAY SERIES, WAITLIST & BLOG STATS
CREATE OR REPLACE FUNCTION public.admin_overview()
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_total_users bigint;
  v_verified_users bigint;
  v_org_accounts bigint;
  v_gov_accounts bigint;
  v_banned_users bigint;
  v_restricted_users bigint;
  v_pulse_posts bigint;
  v_squad_threads bigint;
  v_reels bigint;
  v_total_posts bigint;
  v_communities bigint;
  v_groups bigint;
  v_pending_req bigint;
  v_open_reports bigint;
  v_open_appeals bigint;
  v_kz_supply numeric;
  v_market_vol numeric;
  v_waitlist_total bigint;
  v_waitlist_reserved bigint;
  v_waitlist_claimed bigint;
  v_waitlist_released bigint;
  v_pub_blogs bigint;
  v_draft_blogs bigint;
  v_users_7d bigint;
  v_users_prev_7d bigint;
  v_waitlist_7d bigint;
  v_waitlist_prev_7d bigint;
  v_posts_7d bigint;
  v_posts_prev_7d bigint;
  v_daily_series jsonb;
  v_tier_breakdown jsonb;
  v_campus_breakdown jsonb;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;

  SELECT
    count(*),
    count(*) FILTER (WHERE account_tier <> 'free'),
    count(*) FILTER (WHERE account_tier IN ('org_starter', 'org_growth', 'org_scale', 'org_custom')),
    count(*) FILTER (WHERE account_tier = 'gov_school'),
    count(*) FILTER (WHERE coalesce(is_banned, false) OR account_status = 'suspended'),
    count(*) FILTER (WHERE account_status = 'restricted'),
    coalesce(sum(kz_balance), 0),
    count(*) FILTER (WHERE created_at >= now() - interval '7 days'),
    count(*) FILTER (WHERE created_at >= now() - interval '14 days' AND created_at < now() - interval '7 days')
    INTO v_total_users, v_verified_users, v_org_accounts, v_gov_accounts, v_banned_users, v_restricted_users, v_kz_supply, v_users_7d, v_users_prev_7d
    FROM public.profiles;

  SELECT
    count(*) FILTER (WHERE kind = 'pulse' AND deleted_at IS NULL AND coalesce(status, 'published') = 'published'),
    count(*) FILTER (WHERE kind = 'squad' AND deleted_at IS NULL AND coalesce(status, 'published') = 'published'),
    count(*) FILTER (WHERE kind = 'reel' AND deleted_at IS NULL AND coalesce(status, 'published') = 'published'),
    count(*) FILTER (WHERE deleted_at IS NULL AND coalesce(status, 'published') = 'published'),
    count(*) FILTER (WHERE deleted_at IS NULL AND coalesce(status, 'published') = 'published' AND created_at >= now() - interval '7 days'),
    count(*) FILTER (WHERE deleted_at IS NULL AND coalesce(status, 'published') = 'published' AND created_at >= now() - interval '14 days' AND created_at < now() - interval '7 days')
    INTO v_pulse_posts, v_squad_threads, v_reels, v_total_posts, v_posts_7d, v_posts_prev_7d
    FROM public.posts;

  SELECT count(*) INTO v_communities FROM public.communities;
  SELECT count(*) INTO v_groups FROM public.conversations WHERE kind = 'group';
  SELECT count(*) INTO v_pending_req FROM public.verification_requests WHERE status = 'pending';
  SELECT count(*) INTO v_open_reports FROM public.user_reports WHERE status = 'open';
  SELECT count(*) INTO v_open_appeals FROM public.account_appeals WHERE status IN ('pending', 'under_review');
  SELECT coalesce(sum(kz_amount), 0) INTO v_market_vol FROM public.market_trades;

  SELECT
    count(*),
    count(*) FILTER (WHERE status = 'reserved'),
    count(*) FILTER (WHERE status = 'claimed'),
    count(*) FILTER (WHERE status = 'released'),
    count(*) FILTER (WHERE created_at >= now() - interval '7 days'),
    count(*) FILTER (WHERE created_at >= now() - interval '14 days' AND created_at < now() - interval '7 days')
    INTO v_waitlist_total, v_waitlist_reserved, v_waitlist_claimed, v_waitlist_released, v_waitlist_7d, v_waitlist_prev_7d
    FROM public.waitlist_reservations;

  SELECT
    count(*) FILTER (WHERE status = 'published'),
    count(*) FILTER (WHERE status = 'draft')
    INTO v_pub_blogs, v_draft_blogs
    FROM public.website_blog_posts;

  SELECT coalesce(jsonb_agg(
    jsonb_build_object(
      'date', to_char(d.day, 'YYYY-MM-DD'),
      'label', to_char(d.day, 'Mon DD'),
      'users', coalesce(u.cnt, 0),
      'waitlist', coalesce(w.cnt, 0),
      'posts', coalesce(p.cnt, 0)
    )
    ORDER BY d.day
  ), '[]'::jsonb)
  INTO v_daily_series
  FROM (
    SELECT generate_series(current_date - 29, current_date, interval '1 day')::date AS day
  ) d
  LEFT JOIN (
    SELECT created_at::date AS day, count(*)::int AS cnt FROM public.profiles WHERE created_at >= current_date - 29 GROUP BY 1
  ) u ON u.day = d.day
  LEFT JOIN (
    SELECT created_at::date AS day, count(*)::int AS cnt FROM public.waitlist_reservations WHERE created_at >= current_date - 29 GROUP BY 1
  ) w ON w.day = d.day
  LEFT JOIN (
    SELECT created_at::date AS day, count(*)::int AS cnt FROM public.posts WHERE deleted_at IS NULL AND coalesce(status, 'published') = 'published' AND created_at >= current_date - 29 GROUP BY 1
  ) p ON p.day = d.day;

  SELECT coalesce(jsonb_agg(jsonb_build_object('tier', account_tier, 'count', cnt) ORDER BY cnt DESC), '[]'::jsonb)
    INTO v_tier_breakdown
    FROM (SELECT coalesce(account_tier, 'free') AS account_tier, count(*)::int AS cnt FROM public.profiles GROUP BY 1) t;

  SELECT coalesce(jsonb_agg(jsonb_build_object('campus', campus, 'count', cnt) ORDER BY cnt DESC), '[]'::jsonb)
    INTO v_campus_breakdown
    FROM (SELECT coalesce(nullif(btrim(campus), ''), 'ALL') AS campus, count(*)::int AS cnt FROM public.profiles GROUP BY 1 ORDER BY 2 DESC LIMIT 8) c;

  RETURN jsonb_build_object(
    -- Both canonical and legacy keys so every admin client version reads live counts accurately
    'users', v_total_users,
    'total_users', v_total_users,
    'verified_users', v_verified_users,
    'org_accounts', v_org_accounts,
    'gov_accounts', v_gov_accounts,
    'banned_users', v_banned_users,
    'restricted_users', v_restricted_users,
    'posts', v_total_posts,
    'total_posts', v_total_posts,
    'total_pulse_posts', v_pulse_posts,
    'total_squad_threads', v_squad_threads,
    'total_reels', v_reels,
    'communities', v_communities,
    'total_communities', v_communities,
    'groups', v_groups,
    'total_groups', v_groups,
    'pending_requests', v_pending_req,
    'pending_verifications', v_pending_req,
    'open_reports', v_open_reports,
    'open_appeals', v_open_appeals,
    'total_kz_supply', v_kz_supply,
    'market_volume_kz', v_market_vol,
    'waitlist_total', v_waitlist_total,
    'waitlist_reserved', v_waitlist_reserved,
    'waitlist_claimed', v_waitlist_claimed,
    'waitlist_released', v_waitlist_released,
    'published_blogs', v_pub_blogs,
    'draft_blogs', v_draft_blogs,
    'users_last_7d', v_users_7d,
    'users_prev_7d', v_users_prev_7d,
    'waitlist_last_7d', v_waitlist_7d,
    'waitlist_prev_7d', v_waitlist_prev_7d,
    'posts_last_7d', v_posts_7d,
    'posts_prev_7d', v_posts_prev_7d,
    'daily_series', v_daily_series,
    'tier_breakdown', v_tier_breakdown,
    'campus_breakdown', v_campus_breakdown,
    'settings', (SELECT to_jsonb(s) FROM public.app_settings s WHERE s.id = 1)
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.admin_overview() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_overview() TO authenticated;

-- 8. ADMIN WAITLIST & BLOG MANAGEMENT RPCs
CREATE OR REPLACE FUNCTION public.admin_list_waitlist(
  p_status text DEFAULT NULL,
  p_query text DEFAULT '',
  p_limit integer DEFAULT 100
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
    SELECT jsonb_agg(row_to_json(w)::jsonb ORDER BY w.position DESC)
    FROM (
      SELECT id, position, handle, email, phone_e164, full_name, campus,
             referral_code, referred_by, status, claimed_by_user_id, claimed_at,
             source, created_at, updated_at
      FROM public.waitlist_reservations
      WHERE (p_status IS NULL OR p_status = '' OR p_status = 'all' OR status = p_status)
        AND (
          v_q = ''
          OR lower(handle) LIKE '%' || v_q || '%'
          OR lower(email) LIKE '%' || v_q || '%'
          OR lower(phone_e164) LIKE '%' || v_q || '%'
          OR lower(campus) LIKE '%' || v_q || '%'
          OR lower(full_name) LIKE '%' || v_q || '%'
        )
      ORDER BY position DESC
      LIMIT least(greatest(coalesce(p_limit, 100), 1), 500)
    ) w
  ), '[]'::jsonb);
END;
$function$;

REVOKE ALL ON FUNCTION public.admin_list_waitlist(text, text, integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_list_waitlist(text, text, integer) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_update_waitlist_status(
  p_id uuid,
  p_status text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_row public.waitlist_reservations%ROWTYPE;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  IF p_status NOT IN ('reserved', 'claimed', 'released') THEN
    RAISE EXCEPTION 'Invalid status: %', p_status;
  END IF;

  UPDATE public.waitlist_reservations
     SET status = p_status,
         updated_at = now()
   WHERE id = p_id
  RETURNING * INTO v_row;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Reservation not found.');
  END IF;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    (SELECT auth.uid()),
    coalesce((SELECT email FROM auth.users WHERE id = (SELECT auth.uid())), 'admin'),
    'waitlist_status_updated',
    'waitlist',
    p_id::text,
    jsonb_build_object('handle', v_row.handle, 'status', p_status)
  );

  RETURN jsonb_build_object('ok', true, 'row', to_jsonb(v_row));
END;
$function$;

REVOKE ALL ON FUNCTION public.admin_update_waitlist_status(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_update_waitlist_status(uuid, text) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_delete_waitlist(p_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_handle text;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;

  DELETE FROM public.waitlist_reservations
   WHERE id = p_id
  RETURNING handle INTO v_handle;

  IF v_handle IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Reservation not found.');
  END IF;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    (SELECT auth.uid()),
    coalesce((SELECT email FROM auth.users WHERE id = (SELECT auth.uid())), 'admin'),
    'waitlist_deleted',
    'waitlist',
    p_id::text,
    jsonb_build_object('handle', v_handle)
  );

  RETURN jsonb_build_object('ok', true, 'id', p_id, 'handle', v_handle);
END;
$function$;

REVOKE ALL ON FUNCTION public.admin_delete_waitlist(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_delete_waitlist(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_list_blog_posts(
  p_status text DEFAULT NULL,
  p_query text DEFAULT '',
  p_limit integer DEFAULT 100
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
    SELECT jsonb_agg(row_to_json(b)::jsonb ORDER BY b.featured DESC, b.updated_at DESC)
    FROM (
      SELECT *
      FROM public.website_blog_posts
      WHERE (p_status IS NULL OR p_status = '' OR p_status = 'all' OR status = p_status)
        AND (
          v_q = ''
          OR lower(title) LIKE '%' || v_q || '%'
          OR lower(slug) LIKE '%' || v_q || '%'
          OR lower(category) LIKE '%' || v_q || '%'
          OR lower(author_name) LIKE '%' || v_q || '%'
        )
      ORDER BY featured DESC, updated_at DESC
      LIMIT least(greatest(coalesce(p_limit, 100), 1), 200)
    ) b
  ), '[]'::jsonb);
END;
$function$;

REVOKE ALL ON FUNCTION public.admin_list_blog_posts(text, text, integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_list_blog_posts(text, text, integer) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_upsert_blog_post(
  p_id uuid DEFAULT NULL,
  p_slug text DEFAULT NULL,
  p_title text DEFAULT '',
  p_short_card_title text DEFAULT '',
  p_category text DEFAULT 'Product',
  p_category_pill_class text DEFAULT 'bg-[#22C55E] text-[#0C0C0E]',
  p_author_name text DEFAULT 'Kruz Product Team',
  p_author_role text DEFAULT 'Editorial',
  p_read_time text DEFAULT '4 min read',
  p_visual_type text DEFAULT 'photo',
  p_cover_image_url text DEFAULT NULL,
  p_excerpt text DEFAULT '',
  p_content_markdown text DEFAULT '',
  p_lead_paragraphs jsonb DEFAULT '[]'::jsonb,
  p_sections jsonb DEFAULT '[]'::jsonb,
  p_tags text[] DEFAULT '{}'::text[],
  p_meta_description text DEFAULT '',
  p_featured boolean DEFAULT false,
  p_status text DEFAULT 'draft'
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_slug text;
  v_title text := btrim(coalesce(p_title, ''));
  v_short text;
  v_status text := CASE WHEN p_status IN ('draft', 'published', 'archived') THEN p_status ELSE 'draft' END;
  v_visual text := CASE WHEN p_visual_type IN ('photo', 'age-verification', 'safeblur', 'moderation') THEN p_visual_type ELSE 'photo' END;
  v_row public.website_blog_posts%ROWTYPE;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  IF v_title = '' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Article title is required.');
  END IF;

  v_slug := lower(trim(both '-' from regexp_replace(coalesce(nullif(btrim(p_slug), ''), v_title), '[^a-zA-Z0-9]+', '-', 'g')));
  IF v_slug = '' THEN v_slug := 'article-' || substr(md5(gen_random_uuid()::text), 1, 6); END IF;
  v_short := coalesce(nullif(btrim(p_short_card_title), ''), left(v_title, 72));

  IF p_id IS NOT NULL THEN
    UPDATE public.website_blog_posts
       SET slug = v_slug,
           title = v_title,
           short_card_title = v_short,
           category = coalesce(nullif(btrim(p_category), ''), 'Product'),
           category_pill_class = coalesce(nullif(btrim(p_category_pill_class), ''), 'bg-[#22C55E] text-[#0C0C0E]'),
           author_name = coalesce(nullif(btrim(p_author_name), ''), 'Kruz Product Team'),
           author_role = coalesce(nullif(btrim(p_author_role), ''), 'Editorial'),
           read_time = coalesce(nullif(btrim(p_read_time), ''), '4 min read'),
           visual_type = v_visual,
           cover_image_url = nullif(btrim(coalesce(p_cover_image_url, '')), ''),
           excerpt = coalesce(p_excerpt, ''),
           content_markdown = coalesce(p_content_markdown, ''),
           lead_paragraphs = coalesce(p_lead_paragraphs, '[]'::jsonb),
           sections = coalesce(p_sections, '[]'::jsonb),
           tags = coalesce(p_tags, '{}'::text[]),
           meta_description = coalesce(p_meta_description, ''),
           featured = coalesce(p_featured, false),
           status = v_status,
           published_at = CASE
             WHEN v_status = 'published' AND published_at IS NULL THEN now()
             ELSE published_at
           END,
           updated_at = now()
     WHERE id = p_id
    RETURNING * INTO v_row;

    IF NOT FOUND THEN
      RETURN jsonb_build_object('ok', false, 'error', 'Article not found.');
    END IF;
  ELSE
    INSERT INTO public.website_blog_posts (
      slug, title, short_card_title, category, category_pill_class,
      author_name, author_role, read_time, visual_type, cover_image_url,
      excerpt, content_markdown, lead_paragraphs, sections, tags,
      meta_description, featured, status, published_at, created_by
    )
    VALUES (
      v_slug, v_title, v_short,
      coalesce(nullif(btrim(p_category), ''), 'Product'),
      coalesce(nullif(btrim(p_category_pill_class), ''), 'bg-[#22C55E] text-[#0C0C0E]'),
      coalesce(nullif(btrim(p_author_name), ''), 'Kruz Product Team'),
      coalesce(nullif(btrim(p_author_role), ''), 'Editorial'),
      coalesce(nullif(btrim(p_read_time), ''), '4 min read'),
      v_visual,
      nullif(btrim(coalesce(p_cover_image_url, '')), ''),
      coalesce(p_excerpt, ''),
      coalesce(p_content_markdown, ''),
      coalesce(p_lead_paragraphs, '[]'::jsonb),
      coalesce(p_sections, '[]'::jsonb),
      coalesce(p_tags, '{}'::text[]),
      coalesce(p_meta_description, ''),
      coalesce(p_featured, false),
      v_status,
      CASE WHEN v_status = 'published' THEN now() ELSE NULL END,
      (SELECT auth.uid())
    )
    RETURNING * INTO v_row;
  END IF;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    (SELECT auth.uid()),
    coalesce((SELECT email FROM auth.users WHERE id = (SELECT auth.uid())), 'admin'),
    CASE WHEN p_id IS NULL THEN 'blog_created' ELSE 'blog_updated' END,
    'blog_post',
    v_row.id::text,
    jsonb_build_object('slug', v_row.slug, 'status', v_row.status)
  );

  RETURN jsonb_build_object('ok', true, 'post', to_jsonb(v_row));
EXCEPTION WHEN unique_violation THEN
  RETURN jsonb_build_object('ok', false, 'error', 'An article with that slug already exists.');
END;
$function$;

REVOKE ALL ON FUNCTION public.admin_upsert_blog_post(uuid, text, text, text, text, text, text, text, text, text, text, text, text, jsonb, jsonb, text[], text, boolean, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_upsert_blog_post(uuid, text, text, text, text, text, text, text, text, text, text, text, text, jsonb, jsonb, text[], text, boolean, text) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_delete_blog_post(p_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_slug text;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;

  DELETE FROM public.website_blog_posts
   WHERE id = p_id
  RETURNING slug INTO v_slug;

  IF v_slug IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Article not found.');
  END IF;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    (SELECT auth.uid()),
    coalesce((SELECT email FROM auth.users WHERE id = (SELECT auth.uid())), 'admin'),
    'blog_deleted',
    'blog_post',
    p_id::text,
    jsonb_build_object('slug', v_slug)
  );

  RETURN jsonb_build_object('ok', true, 'id', p_id, 'slug', v_slug);
END;
$function$;

REVOKE ALL ON FUNCTION public.admin_delete_blog_post(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_delete_blog_post(uuid) TO authenticated;
