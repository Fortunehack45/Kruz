-- v43: Real Space audio replay storage + instant-read performance indexes

ALTER TABLE public.audio_spaces
  ADD COLUMN IF NOT EXISTS audio_url text,
  ADD COLUMN IF NOT EXISTS duration_sec integer;

-- Save real uploaded host recording for an ended Space (host only)
CREATE OR REPLACE FUNCTION public.save_space_recording(
  p_space_id uuid,
  p_audio_url text,
  p_duration_sec integer DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_space public.audio_spaces%rowtype;
  v_clean_url text := btrim(coalesce(p_audio_url, ''));
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  IF p_space_id IS NULL THEN
    RAISE EXCEPTION 'Space id required';
  END IF;

  SELECT * INTO v_space FROM public.audio_spaces WHERE id = p_space_id;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Space not found';
  END IF;

  IF v_space.host_id <> v_uid THEN
    RAISE EXCEPTION 'Only the host can attach a replay recording';
  END IF;

  IF v_clean_url = '' OR NOT (v_clean_url ~* '^https://') THEN
    RAISE EXCEPTION 'Valid HTTPS audio URL required';
  END IF;

  UPDATE public.audio_spaces
  SET audio_url = v_clean_url,
      duration_sec = CASE WHEN p_duration_sec IS NOT NULL AND p_duration_sec >= 0 THEN p_duration_sec ELSE duration_sec END,
      record_space = true
  WHERE id = p_space_id
  RETURNING * INTO v_space;

  RETURN jsonb_build_object(
    'ok', true,
    'space_id', p_space_id,
    'audio_url', v_space.audio_url,
    'duration_sec', v_space.duration_sec
  );
END;
$$;

REVOKE ALL ON FUNCTION public.save_space_recording(uuid, text, integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.save_space_recording(uuid, text, integer) TO authenticated;

-- Composite indexes for fast feed, story, squad vote, and space reads
CREATE INDEX IF NOT EXISTS idx_posts_kind_created_desc
  ON public.posts (kind, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_squad_votes_user_post
  ON public.squad_votes (user_id, post_id);

CREATE INDEX IF NOT EXISTS idx_stories_expires_created
  ON public.stories (expires_at DESC, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_audio_spaces_live_started
  ON public.audio_spaces (is_live, started_at DESC);
