-- v67: X (Twitter)-standard Display Name (1..50) & Username/Handle (4..15, [a-z0-9_]) rules
-- Preserves all existing real accounts (kruz=4, fortune=7, therealadeoye=13, kruz_developer=14).

CREATE OR REPLACE FUNCTION public.check_handle_availability(p_handle text)
RETURNS jsonb
LANGUAGE plpgsql
STABLE SECURITY DEFINER
SET search_path TO 'public'
AS $function$
DECLARE
  v_clean text := lower(regexp_replace(trim(leading '@' FROM COALESCE(p_handle, '')), '[^a-zA-Z0-9_]', '', 'g'));
  v_reserved text[] := ARRAY['admin', 'administrator', 'root', 'support', 'help', 'system', 'official', 'security', 'staff', 'mod', 'moderator', 'api', 'www', 'login', 'signup', 'settings', 'explore', 'search', 'notifications', 'messages', 'null', 'undefined', 'kruzapp', 'kruzsocial'];
  v_taken boolean;
BEGIN
  IF length(v_clean) < 4 OR length(v_clean) > 15 THEN
    RETURN jsonb_build_object('handle', v_clean, 'valid', false, 'available', false, 'reason', 'invalid');
  END IF;

  IF v_clean = ANY(v_reserved) THEN
    RETURN jsonb_build_object('handle', v_clean, 'valid', true, 'available', false, 'reason', 'reserved');
  END IF;

  SELECT EXISTS (
    SELECT 1 FROM public.profiles WHERE lower(handle) = v_clean
  ) INTO v_taken;

  IF v_taken THEN
    RETURN jsonb_build_object('handle', v_clean, 'valid', true, 'available', false, 'reason', 'taken');
  END IF;

  RETURN jsonb_build_object('handle', v_clean, 'valid', true, 'available', true, 'reason', 'available');
END;
$function$;

CREATE OR REPLACE FUNCTION public.suggest_available_handles(p_base text, p_exclude text DEFAULT NULL::text, p_limit integer DEFAULT 5)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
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
    'signup','auth','home','studio','creator','sug','campus','news'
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
      SELECT 1
      FROM public.profiles p
      WHERE lower(p.handle) = d.cand
    )
    ORDER BY d.ord
    LIMIT v_limit
  )
  SELECT coalesce(jsonb_agg(a.cand ORDER BY a.ord), '[]'::jsonb)
  INTO v_result
  FROM available a;

  RETURN v_result;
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

  -- X-standard display name limit: up to 50 characters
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

NOTIFY pgrst, 'reload schema';
