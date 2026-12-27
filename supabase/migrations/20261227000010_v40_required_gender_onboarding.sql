-- v40: Required Gender field during signup onboarding
-- Adds validated gender column to public.profiles and stores metadata gender on auth signup.

ALTER TABLE public.profiles
  ADD COLUMN IF NOT EXISTS gender text;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conname = 'profiles_gender_check'
      AND conrelid = 'public.profiles'::regclass
  ) THEN
    ALTER TABLE public.profiles
      ADD CONSTRAINT profiles_gender_check
      CHECK (gender IS NULL OR gender IN ('female', 'male', 'non_binary', 'prefer_not_to_say'));
  END IF;
END
$$;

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
$$;
