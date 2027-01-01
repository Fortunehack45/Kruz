-- ============================================================================
-- v104: Stories+ (Interactive Stickers, AR Filter Tag, Draw Layer, Highlights,
--       and Close Friends)
-- ============================================================================

ALTER TABLE public.stories
  ADD COLUMN IF NOT EXISTS stickers_json jsonb NOT NULL DEFAULT '[]'::jsonb,
  ADD COLUMN IF NOT EXISTS filter_id text,
  ADD COLUMN IF NOT EXISTS draw_overlay_url text;

-- Preserve all existing v_active_stories columns in exact order, appending the 3 new ones
CREATE OR REPLACE VIEW public.v_active_stories AS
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
  s.shared_post,
  s.stickers_json,
  s.filter_id,
  s.draw_overlay_url
FROM public.stories s
JOIN public.profiles p ON p.id = s.author_id
WHERE s.expires_at > now();

ALTER VIEW public.v_active_stories SET (security_invoker = true);
GRANT SELECT ON public.v_active_stories TO anon, authenticated;

CREATE TABLE IF NOT EXISTS public.story_sticker_responses (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  story_id uuid NOT NULL REFERENCES public.stories(id) ON DELETE CASCADE,
  sticker_id text NOT NULL,
  responder_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  response_json jsonb NOT NULL DEFAULT '{}'::jsonb,
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (story_id, sticker_id, responder_id)
);

CREATE TABLE IF NOT EXISTS public.story_highlights (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  title text NOT NULL CHECK (length(btrim(title)) BETWEEN 1 AND 32),
  cover_url text,
  sort_order integer NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.story_highlight_items (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  highlight_id uuid NOT NULL REFERENCES public.story_highlights(id) ON DELETE CASCADE,
  story_id uuid REFERENCES public.stories(id) ON DELETE SET NULL,
  slide_type text NOT NULL DEFAULT 'photo',
  media_url text,
  caption text,
  text_overlay text,
  bg_hex_start text,
  bg_hex_end text,
  stickers_json jsonb NOT NULL DEFAULT '[]'::jsonb,
  filter_id text,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.close_friends (
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  friend_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, friend_id),
  CHECK (user_id <> friend_id)
);

CREATE INDEX IF NOT EXISTS idx_story_sticker_resp_story ON public.story_sticker_responses (story_id, sticker_id);
CREATE INDEX IF NOT EXISTS idx_story_highlights_user ON public.story_highlights (user_id, sort_order, created_at);
CREATE INDEX IF NOT EXISTS idx_story_highlight_items_hl ON public.story_highlight_items (highlight_id, created_at);

ALTER TABLE public.story_sticker_responses ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.story_highlights ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.story_highlight_items ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.close_friends ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "story_sticker_responses_select" ON public.story_sticker_responses;
CREATE POLICY "story_sticker_responses_select" ON public.story_sticker_responses
  FOR SELECT TO authenticated
  USING (
    responder_id = (SELECT auth.uid())
    OR EXISTS (
      SELECT 1 FROM public.stories s
      WHERE s.id = story_sticker_responses.story_id
        AND s.author_id = (SELECT auth.uid())
    )
  );

DROP POLICY IF EXISTS "story_sticker_responses_write" ON public.story_sticker_responses;
CREATE POLICY "story_sticker_responses_write" ON public.story_sticker_responses
  FOR INSERT TO authenticated WITH CHECK (responder_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "story_sticker_responses_update" ON public.story_sticker_responses;
CREATE POLICY "story_sticker_responses_update" ON public.story_sticker_responses
  FOR UPDATE TO authenticated
  USING (responder_id = (SELECT auth.uid()))
  WITH CHECK (responder_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "story_highlights_select_all" ON public.story_highlights;
CREATE POLICY "story_highlights_select_all" ON public.story_highlights
  FOR SELECT TO anon, authenticated USING (true);

DROP POLICY IF EXISTS "story_highlights_own_write" ON public.story_highlights;
CREATE POLICY "story_highlights_own_write" ON public.story_highlights
  FOR ALL TO authenticated
  USING (user_id = (SELECT auth.uid()))
  WITH CHECK (user_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "story_highlight_items_select_all" ON public.story_highlight_items;
CREATE POLICY "story_highlight_items_select_all" ON public.story_highlight_items
  FOR SELECT TO anon, authenticated USING (true);

DROP POLICY IF EXISTS "story_highlight_items_own_write" ON public.story_highlight_items;
CREATE POLICY "story_highlight_items_own_write" ON public.story_highlight_items
  FOR ALL TO authenticated
  USING (
    EXISTS (
      SELECT 1 FROM public.story_highlights h
      WHERE h.id = story_highlight_items.highlight_id
        AND h.user_id = (SELECT auth.uid())
    )
  )
  WITH CHECK (
    EXISTS (
      SELECT 1 FROM public.story_highlights h
      WHERE h.id = story_highlight_items.highlight_id
        AND h.user_id = (SELECT auth.uid())
    )
  );

DROP POLICY IF EXISTS "close_friends_own_all" ON public.close_friends;
CREATE POLICY "close_friends_own_all" ON public.close_friends
  FOR ALL TO authenticated
  USING (user_id = (SELECT auth.uid()))
  WITH CHECK (user_id = (SELECT auth.uid()));

-- RPCs
CREATE OR REPLACE FUNCTION public.submit_story_sticker_response(
  p_story_id uuid,
  p_sticker_id text,
  p_response_json jsonb
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required.');
  END IF;
  IF NOT EXISTS (SELECT 1 FROM public.stories WHERE id = p_story_id) THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Story not found.');
  END IF;

  INSERT INTO public.story_sticker_responses (story_id, sticker_id, responder_id, response_json)
  VALUES (p_story_id, left(btrim(coalesce(p_sticker_id, '')), 80), v_uid, coalesce(p_response_json, '{}'::jsonb))
  ON CONFLICT (story_id, sticker_id, responder_id) DO UPDATE
    SET response_json = EXCLUDED.response_json,
        created_at = now();

  RETURN public.get_story_sticker_summary(p_story_id, p_sticker_id);
END;
$$;

REVOKE ALL ON FUNCTION public.submit_story_sticker_response(uuid, text, jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.submit_story_sticker_response(uuid, text, jsonb) TO authenticated;

CREATE OR REPLACE FUNCTION public.get_story_sticker_summary(p_story_id uuid, p_sticker_id text)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $$
  WITH rows AS (
    SELECT r.responder_id, r.response_json, r.created_at
    FROM public.story_sticker_responses r
    WHERE r.story_id = p_story_id AND r.sticker_id = p_sticker_id
  ),
  is_author AS (
    SELECT EXISTS (
      SELECT 1 FROM public.stories s
      WHERE s.id = p_story_id AND s.author_id = (SELECT auth.uid())
    ) AS yes
  )
  SELECT jsonb_build_object(
    'ok', true,
    'total', (SELECT count(*)::integer FROM rows),
    'my_response', (SELECT response_json FROM rows WHERE responder_id = (SELECT auth.uid()) LIMIT 1),
    'poll_counts', coalesce((
      SELECT jsonb_object_agg(opt, cnt)
      FROM (
        SELECT coalesce(response_json ->> 'option', '') AS opt, count(*)::integer AS cnt
        FROM rows
        WHERE response_json ? 'option'
        GROUP BY 1
      ) pc
    ), '{}'::jsonb),
    'slider_avg', (
      SELECT round(avg((response_json ->> 'value')::numeric), 2)
      FROM rows
      WHERE response_json ? 'value' AND (response_json ->> 'value') ~ '^[0-9]+(\.[0-9]+)?$'
    ),
    'answers', CASE WHEN (SELECT yes FROM is_author) THEN coalesce((
      SELECT jsonb_agg(
        jsonb_build_object(
          'text', r.response_json ->> 'text',
          'created_at', r.created_at,
          'handle', p.handle,
          'display_name', p.display_name,
          'avatar_url', p.avatar_url
        )
        ORDER BY r.created_at DESC
      )
      FROM rows r
      JOIN public.profiles p ON p.id = r.responder_id
      WHERE r.response_json ? 'text'
    ), '[]'::jsonb) ELSE '[]'::jsonb END
  );
$$;

REVOKE ALL ON FUNCTION public.get_story_sticker_summary(uuid, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.get_story_sticker_summary(uuid, text) TO anon, authenticated;

CREATE OR REPLACE FUNCTION public.create_or_add_story_highlight(
  p_title text,
  p_story_id uuid DEFAULT NULL,
  p_highlight_id uuid DEFAULT NULL,
  p_cover_url text DEFAULT NULL,
  p_slide_type text DEFAULT 'photo',
  p_media_url text DEFAULT NULL,
  p_caption text DEFAULT NULL,
  p_text_overlay text DEFAULT NULL,
  p_bg_hex_start text DEFAULT NULL,
  p_bg_hex_end text DEFAULT NULL,
  p_stickers_json jsonb DEFAULT '[]'::jsonb,
  p_filter_id text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_hl_id uuid := p_highlight_id;
  v_cover text := p_cover_url;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required.');
  END IF;

  IF v_cover IS NULL AND p_media_url IS NOT NULL THEN
    v_cover := p_media_url;
  END IF;

  IF v_hl_id IS NULL THEN
    INSERT INTO public.story_highlights (user_id, title, cover_url)
    VALUES (v_uid, left(btrim(coalesce(NULLIF(p_title, ''), 'Highlight')), 32), v_cover)
    RETURNING id INTO v_hl_id;
  ELSIF NOT EXISTS (SELECT 1 FROM public.story_highlights WHERE id = v_hl_id AND user_id = v_uid) THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Highlight not found.');
  END IF;

  INSERT INTO public.story_highlight_items (
    highlight_id, story_id, slide_type, media_url, caption,
    text_overlay, bg_hex_start, bg_hex_end, stickers_json, filter_id
  )
  VALUES (
    v_hl_id, p_story_id, coalesce(p_slide_type, 'photo'), p_media_url, p_caption,
    p_text_overlay, p_bg_hex_start, p_bg_hex_end,
    CASE WHEN jsonb_typeof(p_stickers_json) = 'array' THEN p_stickers_json ELSE '[]'::jsonb END,
    p_filter_id
  );

  RETURN jsonb_build_object('ok', true, 'highlight_id', v_hl_id);
END;
$$;

REVOKE ALL ON FUNCTION public.create_or_add_story_highlight(text, uuid, uuid, text, text, text, text, text, text, text, jsonb, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.create_or_add_story_highlight(text, uuid, uuid, text, text, text, text, text, text, text, jsonb, text) TO authenticated;

CREATE OR REPLACE FUNCTION public.delete_story_highlight(p_highlight_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
BEGIN
  DELETE FROM public.story_highlights
  WHERE id = p_highlight_id AND user_id = (SELECT auth.uid());
  RETURN jsonb_build_object('ok', FOUND);
END;
$$;

REVOKE ALL ON FUNCTION public.delete_story_highlight(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.delete_story_highlight(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.list_profile_highlights(p_user_id uuid)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path TO ''
AS $$
  SELECT coalesce(
    jsonb_agg(
      jsonb_build_object(
        'id', h.id,
        'title', h.title,
        'cover_url', h.cover_url,
        'sort_order', h.sort_order,
        'items', coalesce((
          SELECT jsonb_agg(to_jsonb(i) ORDER BY i.created_at ASC)
          FROM public.story_highlight_items i
          WHERE i.highlight_id = h.id
        ), '[]'::jsonb)
      )
      ORDER BY h.sort_order ASC, h.created_at ASC
    ),
    '[]'::jsonb
  )
  FROM public.story_highlights h
  WHERE h.user_id = p_user_id;
$$;

REVOKE ALL ON FUNCTION public.list_profile_highlights(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_profile_highlights(uuid) TO anon, authenticated;

CREATE OR REPLACE FUNCTION public.toggle_close_friend(p_friend_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
BEGIN
  IF v_uid IS NULL OR p_friend_id IS NULL OR p_friend_id = v_uid THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Invalid user.');
  END IF;

  IF EXISTS (SELECT 1 FROM public.close_friends WHERE user_id = v_uid AND friend_id = p_friend_id) THEN
    DELETE FROM public.close_friends WHERE user_id = v_uid AND friend_id = p_friend_id;
    RETURN jsonb_build_object('ok', true, 'is_close_friend', false);
  ELSE
    INSERT INTO public.close_friends (user_id, friend_id) VALUES (v_uid, p_friend_id);
    RETURN jsonb_build_object('ok', true, 'is_close_friend', true);
  END IF;
END;
$$;

REVOKE ALL ON FUNCTION public.toggle_close_friend(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.toggle_close_friend(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.list_close_friends()
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $$
  SELECT coalesce(
    jsonb_agg(
      jsonb_build_object(
        'user_id', p.id,
        'handle', p.handle,
        'display_name', p.display_name,
        'avatar_url', p.avatar_url,
        'campus', coalesce(p.campus, 'ALL'),
        'account_tier', p.account_tier
      )
      ORDER BY p.display_name ASC
    ),
    '[]'::jsonb
  )
  FROM public.close_friends cf
  JOIN public.profiles p ON p.id = cf.friend_id
  WHERE cf.user_id = (SELECT auth.uid());
$$;

REVOKE ALL ON FUNCTION public.list_close_friends() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.list_close_friends() TO authenticated;
