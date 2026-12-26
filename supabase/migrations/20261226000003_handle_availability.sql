-- Handle availability & verified suggestions RPCs (single source of truth for Web, Android, iOS, Railway)
-- Safe SECURITY INVOKER functions: public.profiles already allows SELECT for handle lookup.

DROP INDEX IF EXISTS public.idx_profiles_handle;

CREATE OR REPLACE FUNCTION public.check_handle_availability(p_handle text)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY INVOKER
SET search_path = ''
AS $$
DECLARE
  v_handle text := lower(btrim(regexp_replace(coalesce(p_handle, ''), '^@+', '')));
  v_reserved text[] := ARRAY[
    'admin','administrator','kruz','kruzapp','support','help','official',
    'mod','moderator','staff','system','root','api','security','privacy',
    'terms','about','pulse','squads','reels','vibematch','vibe','chat',
    'messages','wallet','market','verified','null','undefined','me',
    'settings','profile','explore','search','notifications','login',
    'signup','auth','home','studio','creator','sug','campus','news'
  ];
  v_taken boolean := false;
BEGIN
  IF v_handle !~ '^[a-z0-9_]{3,24}$' THEN
    RETURN jsonb_build_object(
      'handle', v_handle,
      'valid', false,
      'available', false,
      'reason', 'invalid'
    );
  END IF;

  IF v_handle = ANY(v_reserved) THEN
    RETURN jsonb_build_object(
      'handle', v_handle,
      'valid', true,
      'available', false,
      'reason', 'reserved'
    );
  END IF;

  SELECT EXISTS (
    SELECT 1
    FROM public.profiles p
    WHERE lower(p.handle) = v_handle
  ) INTO v_taken;

  RETURN jsonb_build_object(
    'handle', v_handle,
    'valid', true,
    'available', NOT v_taken,
    'reason', CASE WHEN v_taken THEN 'taken' ELSE 'available' END
  );
END;
$$;

CREATE OR REPLACE FUNCTION public.suggest_available_handles(
  p_base text,
  p_exclude text DEFAULT NULL,
  p_limit int DEFAULT 5
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY INVOKER
SET search_path = ''
AS $$
DECLARE
  v_raw text := regexp_replace(lower(coalesce(p_base, '')), '[^a-z0-9_]+', '_', 'g');
  v_base text := trim(both '_' from regexp_replace(v_raw, '_+', '_', 'g'));
  v_exclude text := lower(btrim(regexp_replace(coalesce(p_exclude, ''), '^@+', '')));
  v_limit int := least(greatest(coalesce(p_limit, 5), 1), 8);
  v_reserved text[] := ARRAY[
    'admin','administrator','kruz','kruzapp','support','help','official',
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
  v_base := trim(both '_' from left(v_base, 18));
  IF char_length(v_base) < 3 THEN
    v_base := left(v_base || 'kruz', 10);
  END IF;

  WITH raw_candidates(ord, cand) AS (
    VALUES
      (1,  v_base),
      (2,  trim(both '_' from left(v_base, 21)) || '_ng'),
      (3,  trim(both '_' from left(v_base, 19)) || '_live'),
      (4,  trim(both '_' from left(v_base, 21)) || '_hq'),
      (5,  'its' || trim(both '_' from left(v_base, 21))),
      (6,  'real_' || trim(both '_' from left(v_base, 19))),
      (7,  'hey_' || trim(both '_' from left(v_base, 20))),
      (8,  trim(both '_' from left(v_base, 22)) || '_x'),
      (9,  trim(both '_' from left(v_base, 21)) || '_01'),
      (10, trim(both '_' from left(v_base, 21)) || '_26'),
      (11, trim(both '_' from left(v_base, 22)) || '24'),
      (12, trim(both '_' from left(v_base, 22)) || '99'),
      (13, trim(both '_' from left(v_base, 20)) || '_app'),
      (14, trim(both '_' from left(v_base, 21)) || '_02'),
      (15, trim(both '_' from left(v_base, 21)) || '_07')
    UNION ALL
    SELECT 100 + g, trim(both '_' from left(v_base, 20)) || '_' || g::text
    FROM generate_series(10, 49) AS g
  ),
  deduped AS (
    SELECT cand, min(ord) AS ord
    FROM raw_candidates
    WHERE cand ~ '^[a-z0-9_]{3,24}$'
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
$$;

REVOKE ALL ON FUNCTION public.check_handle_availability(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.check_handle_availability(text) TO anon, authenticated;

REVOKE ALL ON FUNCTION public.suggest_available_handles(text, text, int) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.suggest_available_handles(text, text, int) TO anon, authenticated;
