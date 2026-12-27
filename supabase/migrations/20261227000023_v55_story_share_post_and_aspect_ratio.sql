-- v55: Support TikTok/Kruz interactive shared-post cards in Stories,
-- gradient backdrops, and lossless aspect-ratio media fit ('fit' | 'fill').

ALTER TABLE public.stories
  ADD COLUMN IF NOT EXISTS bg_hex_start text NOT NULL DEFAULT '#141720',
  ADD COLUMN IF NOT EXISTS bg_hex_end text NOT NULL DEFAULT '#0A0B0E',
  ADD COLUMN IF NOT EXISTS media_fit text NOT NULL DEFAULT 'fit',
  ADD COLUMN IF NOT EXISTS shared_post jsonb DEFAULT NULL;

DO $$
DECLARE
  c_name text;
BEGIN
  SELECT con.conname INTO c_name
  FROM pg_constraint con
  JOIN pg_class rel ON rel.oid = con.conrelid
  JOIN pg_namespace nsp ON nsp.oid = rel.relnamespace
  WHERE nsp.nspname = 'public'
    AND rel.relname = 'stories'
    AND con.contype = 'c'
    AND pg_get_constraintdef(con.oid) ILIKE '%slide_type%';
  IF c_name IS NOT NULL THEN
    EXECUTE format('ALTER TABLE public.stories DROP CONSTRAINT %I', c_name);
  END IF;
END $$;

ALTER TABLE public.stories
  DROP CONSTRAINT IF EXISTS stories_slide_type_check,
  ADD CONSTRAINT stories_slide_type_check CHECK (slide_type IN ('photo', 'video', 'text', 'post'));

ALTER TABLE public.stories
  DROP CONSTRAINT IF EXISTS stories_media_fit_check,
  ADD CONSTRAINT stories_media_fit_check CHECK (media_fit IN ('fit', 'fill'));

CREATE OR REPLACE VIEW public.v_active_stories
WITH (security_invoker = true) AS
SELECT
  s.id,
  s.author_id,
  s.slide_type,
  s.media_url,
  s.caption,
  s.text_overlay,
  s.text_style,
  s.location_label,
  s.location_style,
  s.location_offset_x,
  s.location_offset_y,
  s.music_tag,
  s.is_close_friends,
  s.expires_at,
  s.created_at,
  p.handle,
  p.display_name,
  p.avatar_url,
  p.account_tier,
  p.affiliated_org,
  p.avatar_shape,
  p.affiliated_org_avatar_url,
  p.campus,
  (SELECT count(*)::integer FROM public.story_views sv WHERE sv.story_id = s.id AND sv.viewer_id <> s.author_id) AS views_count,
  (SELECT count(*)::integer FROM public.story_views sv WHERE sv.story_id = s.id AND sv.liked = true) AS likes_count,
  s.bg_hex_start,
  s.bg_hex_end,
  s.media_fit,
  s.shared_post
FROM public.stories s
JOIN public.profiles p ON p.id = s.author_id
WHERE s.expires_at > now();

GRANT SELECT ON public.v_active_stories TO anon, authenticated;
