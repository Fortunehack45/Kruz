-- v31: Enforce 14-day school change cooldown (1x/14d), username change limit (2x/14d), and private Likes RLS

ALTER TABLE public.profiles
  ADD COLUMN IF NOT EXISTS campus_changed_at timestamptz,
  ADD COLUMN IF NOT EXISTS handle_change_timestamps timestamptz[] NOT NULL DEFAULT '{}';

CREATE OR REPLACE FUNCTION private.enforce_profile_change_limits()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, private
AS $$
DECLARE
  v_days_left integer;
  v_recent timestamptz[];
  v_oldest timestamptz;
BEGIN
  IF private.is_kruz_admin() THEN
    RETURN NEW;
  END IF;

  IF COALESCE(OLD.onboarding_completed, false) = false THEN
    IF NEW.campus IS DISTINCT FROM OLD.campus AND NEW.campus IS NOT NULL AND NEW.campus <> '' THEN
      NEW.campus_changed_at := now();
    END IF;
    RETURN NEW;
  END IF;

  -- School / Campus: at most 1 change every 14 days
  IF NEW.campus IS DISTINCT FROM OLD.campus AND OLD.campus IS NOT NULL AND OLD.campus <> '' THEN
    IF OLD.campus_changed_at IS NOT NULL AND (now() - OLD.campus_changed_at) < interval '14 days' THEN
      v_days_left := GREATEST(1, CEIL(EXTRACT(EPOCH FROM ((OLD.campus_changed_at + interval '14 days') - now())) / 86400.0)::integer);
      RAISE EXCEPTION 'You can only change your school once every 14 days (try again in % %)', v_days_left, CASE WHEN v_days_left = 1 THEN 'day' ELSE 'days' END
        USING ERRCODE = 'P0001';
    END IF;
    NEW.campus_changed_at := now();
  END IF;

  -- Username (handle): at most 2 changes every 14 days
  IF NEW.handle IS DISTINCT FROM OLD.handle AND OLD.handle IS NOT NULL AND OLD.handle <> '' THEN
    SELECT COALESCE(array_agg(ts ORDER BY ts ASC), '{}')
      INTO v_recent
    FROM unnest(COALESCE(OLD.handle_change_timestamps, '{}')) AS ts
    WHERE ts >= now() - interval '14 days';

    IF COALESCE(array_length(v_recent, 1), 0) >= 2 THEN
      v_oldest := v_recent[1];
      v_days_left := GREATEST(1, CEIL(EXTRACT(EPOCH FROM ((v_oldest + interval '14 days') - now())) / 86400.0)::integer);
      RAISE EXCEPTION 'You can only change your username twice every 14 days (try again in % %)', v_days_left, CASE WHEN v_days_left = 1 THEN 'day' ELSE 'days' END
        USING ERRCODE = 'P0001';
    END IF;

    NEW.handle_change_timestamps := array_append(v_recent, now());
  END IF;

  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_profiles_enforce_change_limits ON public.profiles;
CREATE TRIGGER trg_profiles_enforce_change_limits
  BEFORE UPDATE ON public.profiles
  FOR EACH ROW
  EXECUTE FUNCTION private.enforce_profile_change_limits();

-- Enforce private Likes & Bookmarks in RLS while allowing public Reposts
DROP POLICY IF EXISTS "engagements_select_all" ON public.post_engagements;
DROP POLICY IF EXISTS "engagements_select_scoped" ON public.post_engagements;
CREATE POLICY "engagements_select_scoped"
  ON public.post_engagements
  FOR SELECT
  TO authenticated, anon
  USING (
    kind = 'repost'
    OR (select auth.uid()) = user_id
  );
