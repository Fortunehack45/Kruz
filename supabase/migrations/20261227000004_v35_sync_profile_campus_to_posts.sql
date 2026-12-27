-- v35: When a user updates their campus on public.profiles, automatically sync
-- public.posts.campus across all of their Pulse posts, Squad threads, and Reels
-- so campus pills update everywhere across the app immediately.

CREATE OR REPLACE FUNCTION private.sync_profile_campus_to_posts()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF NEW.campus IS DISTINCT FROM OLD.campus AND NEW.campus IS NOT NULL AND btrim(NEW.campus) <> '' THEN
    UPDATE public.posts
       SET campus = NEW.campus
     WHERE author_id = NEW.id
       AND campus IS DISTINCT FROM NEW.campus;
  END IF;
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_profiles_sync_campus_to_posts ON public.profiles;
CREATE TRIGGER trg_profiles_sync_campus_to_posts
  AFTER UPDATE OF campus ON public.profiles
  FOR EACH ROW
  WHEN (NEW.campus IS DISTINCT FROM OLD.campus)
  EXECUTE FUNCTION private.sync_profile_campus_to_posts();

-- Backfill any existing posts whose campus drifted from their author's current profile campus
UPDATE public.posts p
   SET campus = pr.campus
  FROM public.profiles pr
 WHERE p.author_id = pr.id
   AND pr.campus IS NOT NULL
   AND btrim(pr.campus) <> ''
   AND p.campus IS DISTINCT FROM pr.campus;
