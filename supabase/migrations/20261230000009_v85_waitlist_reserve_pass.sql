-- ============================================================================
-- v85: Waitlist Reserve Pass persistence, finish syncing, & barcode resolver
-- ============================================================================
-- 1. Adds persistent pass_finish ('flame' | 'obsidian' | 'chalk') to
--    public.waitlist_reservations, matching public.profiles.pass_finish (v83).
-- 2. Indexes upper(referral_code) for O(log n) QR / Code 128B barcode lookup.
-- 3. Updates reserve_waitlist_username (accepts/returns p_pass_finish),
--    lookup_waitlist_reservation (returns pass_finish), and admin_list_waitlist
--    (includes pass_finish).
-- 4. Adds update_waitlist_pass_finish(email, phone, pass_finish) so users can
--    persist their chosen card finish without exposing rows publicly.
-- 5. Adds resolve_waitlist_pass(code) returning strictly non-PII public card
--    fields (NO email, NO phone, NO campus/school).
-- 6. Syncs waitlist_reservations.pass_finish -> profiles.pass_finish when the
--    owner claims their reserved handle inside the Kruz app.

-- 1. Persistent pass_finish column + CHECK constraint
ALTER TABLE public.waitlist_reservations
  ADD COLUMN IF NOT EXISTS pass_finish text NOT NULL DEFAULT 'flame';

ALTER TABLE public.waitlist_reservations
  DROP CONSTRAINT IF EXISTS waitlist_reservations_pass_finish_check;

ALTER TABLE public.waitlist_reservations
  ADD CONSTRAINT waitlist_reservations_pass_finish_check
  CHECK (pass_finish IN ('flame', 'obsidian', 'chalk'));

-- 2. Case-insensitive referral_code index for fast QR / Code 128B resolution
CREATE INDEX IF NOT EXISTS idx_waitlist_referral_code_upper
  ON public.waitlist_reservations (upper(referral_code));

-- 3. Update reserve_waitlist_username (drop 6-arg overload for unambiguous PostgREST routing)
DROP FUNCTION IF EXISTS public.reserve_waitlist_username(text, text, text, text, text, text);
DROP FUNCTION IF EXISTS public.reserve_waitlist_username(text, text, text, text, text, text, text);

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
  v_clean text := lower(regexp_replace(trim(leading '@' FROM coalesce(p_handle, '')), '[^a-zA-Z0-9_]', '', 'g'));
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
  v_ref_code text;
  v_row public.waitlist_reservations%ROWTYPE;
  v_total_reserved bigint := 0;
  v_attempt int := 0;
BEGIN
  IF v_finish NOT IN ('flame', 'obsidian', 'chalk') THEN
    v_finish := 'flame';
  END IF;

  IF length(v_clean) < 4 OR length(v_clean) > 15 OR v_clean !~ '^[a-z0-9_]{4,15}$' THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'invalid', 'error', 'Username must be 4–15 characters using letters, numbers, or underscores.');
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
    'pass_finish', v_row.pass_finish,
    'status', v_row.status,
    'created_at', v_row.created_at,
    'total_reserved', v_total_reserved
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.reserve_waitlist_username(text, text, text, text, text, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.reserve_waitlist_username(text, text, text, text, text, text, text) TO anon, authenticated;

-- 4. Update lookup_waitlist_reservation to return pass_finish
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

  SELECT handle, position, status, referral_code, campus, full_name, pass_finish, created_at, claimed_at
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
    'pass_finish', CASE WHEN v_row.pass_finish IN ('flame', 'obsidian', 'chalk') THEN v_row.pass_finish ELSE 'flame' END,
    'created_at', v_row.created_at,
    'claimed_at', v_row.claimed_at
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.lookup_waitlist_reservation(text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.lookup_waitlist_reservation(text, text) TO anon, authenticated;

-- 5. Persist Reserve Pass finish choice (authenticated strictly by email + phone_e164)
CREATE OR REPLACE FUNCTION public.update_waitlist_pass_finish(
  p_email text,
  p_phone_e164 text,
  p_pass_finish text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_email text := lower(btrim(coalesce(p_email, '')));
  v_phone text := btrim(coalesce(p_phone_e164, ''));
  v_finish text := lower(btrim(coalesce(p_pass_finish, '')));
  v_row record;
BEGIN
  IF v_email = '' OR v_phone = '' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Email and phone number are required.');
  END IF;

  IF v_finish NOT IN ('flame', 'obsidian', 'chalk') THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Pass finish must be flame, obsidian, or chalk.');
  END IF;

  UPDATE public.waitlist_reservations
     SET pass_finish = v_finish,
         updated_at = now()
   WHERE id = (
     SELECT id
       FROM public.waitlist_reservations
      WHERE lower(email) = v_email
        AND phone_e164 = v_phone
        AND status IN ('reserved', 'claimed')
      ORDER BY created_at DESC
      LIMIT 1
   )
   RETURNING handle, position, status, referral_code, pass_finish
     INTO v_row;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'No active reservation matched that email and phone number.');
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'handle', v_row.handle,
    'position', v_row.position,
    'status', v_row.status,
    'referral_code', v_row.referral_code,
    'pass_finish', v_row.pass_finish
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.update_waitlist_pass_finish(text, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.update_waitlist_pass_finish(text, text, text) TO anon, authenticated;

-- 6. Public non-PII barcode / QR code resolver for Waitlist Reserve Passes
--    Strictly excludes email, phone_e164, full_name, and campus/school.
CREATE OR REPLACE FUNCTION public.resolve_waitlist_pass(p_code text)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_raw text := btrim(coalesce(p_code, ''));
  v_clean text := regexp_replace(v_raw, '^@+', '');
  v_upper text := upper(v_clean);
  v_row record;
BEGIN
  IF v_clean = '' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Reserve Pass not found');
  END IF;

  IF v_upper ~ '^KRUZ-[0-9A-F]{6,}$' THEN
    SELECT handle, position, status, referral_code, pass_finish, created_at
      INTO v_row
      FROM public.waitlist_reservations
     WHERE upper(referral_code) = v_upper
       AND status IN ('reserved', 'claimed')
     LIMIT 1;
  ELSE
    SELECT handle, position, status, referral_code, pass_finish, created_at
      INTO v_row
      FROM public.waitlist_reservations
     WHERE lower(handle) = lower(v_clean)
       AND status IN ('reserved', 'claimed')
     LIMIT 1;
  END IF;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Reserve Pass not found');
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'pass', jsonb_build_object(
      'handle', v_row.handle,
      'position', v_row.position,
      'status', v_row.status,
      'referral_code', v_row.referral_code,
      'pass_finish', CASE WHEN v_row.pass_finish IN ('flame', 'obsidian', 'chalk') THEN v_row.pass_finish ELSE 'flame' END,
      'created_at', v_row.created_at
    )
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.resolve_waitlist_pass(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.resolve_waitlist_pass(text) TO anon, authenticated;

-- 7. Include pass_finish in admin_list_waitlist
CREATE OR REPLACE FUNCTION public.admin_list_waitlist(
  p_status text DEFAULT NULL::text,
  p_query text DEFAULT ''::text,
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
             referral_code, referred_by, pass_finish, status,
             claimed_by_user_id, claimed_at, source, created_at, updated_at
      FROM public.waitlist_reservations
      WHERE (p_status IS NULL OR p_status = '' OR p_status = 'all' OR status = p_status)
        AND (
          v_q = ''
          OR lower(handle) LIKE '%' || v_q || '%'
          OR lower(email) LIKE '%' || v_q || '%'
          OR lower(phone_e164) LIKE '%' || v_q || '%'
          OR lower(referral_code) LIKE '%' || v_q || '%'
          OR lower(full_name) LIKE '%' || v_q || '%'
        )
      ORDER BY position DESC
      LIMIT least(greatest(coalesce(p_limit, 100), 1), 500)
    ) w
  ), '[]'::jsonb);
END;
$function$;

-- 8. Sync chosen Reserve Pass finish onto profiles.pass_finish when claiming handle on signup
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
    nullif(btrim(coalesce(u.raw_user_meta_data->>'phone_e164', '')), '')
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
