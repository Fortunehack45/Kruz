-- ============================================================================
-- v116: WhatsApp-style Stickers (Free for ALL users — zero Premium gate)
--   - public.stickers: user-created & community stickers (512x512 WebP/PNG/GIF)
--   - public.user_saved_stickers: personal "My Stickers" collection per user
--   - RPCs: list_my_stickers, create_sticker, save_sticker_to_collection,
--           remove_sticker_from_collection
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.stickers (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  creator_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  title text NOT NULL DEFAULT '',
  pack_name text NOT NULL DEFAULT 'My Stickers',
  image_url text NOT NULL,
  is_animated boolean NOT NULL DEFAULT false,
  usage_count integer NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.user_saved_stickers (
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  sticker_id uuid NOT NULL REFERENCES public.stickers(id) ON DELETE CASCADE,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, sticker_id)
);

CREATE INDEX IF NOT EXISTS idx_stickers_creator_created
  ON public.stickers (creator_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_stickers_popular
  ON public.stickers (usage_count DESC, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_user_saved_stickers_user_created
  ON public.user_saved_stickers (user_id, created_at DESC);

ALTER TABLE public.stickers ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_saved_stickers ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "stickers_select_all" ON public.stickers;
CREATE POLICY "stickers_select_all"
  ON public.stickers
  FOR SELECT
  TO anon, authenticated
  USING (true);

DROP POLICY IF EXISTS "stickers_insert_own" ON public.stickers;
CREATE POLICY "stickers_insert_own"
  ON public.stickers
  FOR INSERT
  TO authenticated
  WITH CHECK ((SELECT auth.uid()) = creator_id);

DROP POLICY IF EXISTS "stickers_update_own" ON public.stickers;
CREATE POLICY "stickers_update_own"
  ON public.stickers
  FOR UPDATE
  TO authenticated
  USING ((SELECT auth.uid()) = creator_id)
  WITH CHECK ((SELECT auth.uid()) = creator_id);

DROP POLICY IF EXISTS "stickers_delete_own" ON public.stickers;
CREATE POLICY "stickers_delete_own"
  ON public.stickers
  FOR DELETE
  TO authenticated
  USING ((SELECT auth.uid()) = creator_id);

DROP POLICY IF EXISTS "user_saved_stickers_select_own" ON public.user_saved_stickers;
CREATE POLICY "user_saved_stickers_select_own"
  ON public.user_saved_stickers
  FOR SELECT
  TO authenticated
  USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "user_saved_stickers_insert_own" ON public.user_saved_stickers;
CREATE POLICY "user_saved_stickers_insert_own"
  ON public.user_saved_stickers
  FOR INSERT
  TO authenticated
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "user_saved_stickers_delete_own" ON public.user_saved_stickers;
CREATE POLICY "user_saved_stickers_delete_own"
  ON public.user_saved_stickers
  FOR DELETE
  TO authenticated
  USING ((SELECT auth.uid()) = user_id);

GRANT SELECT ON public.stickers TO anon, authenticated;
GRANT INSERT, UPDATE, DELETE ON public.stickers TO authenticated;
GRANT SELECT, INSERT, DELETE ON public.user_saved_stickers TO authenticated;

-- 1. List user's saved/created stickers + popular community stickers (FREE for all)
CREATE OR REPLACE FUNCTION public.list_my_stickers(p_limit integer DEFAULT 120)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_lim integer := LEAST(GREATEST(COALESCE(p_limit, 120), 1), 240);
  v_my jsonb;
  v_discover jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('my_stickers', '[]'::jsonb, 'discover_stickers', '[]'::jsonb);
  END IF;

  SELECT COALESCE(jsonb_agg(row_to_json(t)), '[]'::jsonb)
  INTO v_my
  FROM (
    SELECT
      s.id,
      s.creator_id,
      s.title,
      s.pack_name,
      s.image_url,
      s.is_animated,
      s.usage_count,
      s.created_at,
      COALESCE(p.handle, '') AS creator_handle,
      COALESCE(p.display_name, p.handle, '') AS creator_name,
      true AS is_saved,
      (s.creator_id = v_uid) AS is_mine
    FROM public.stickers s
    LEFT JOIN public.user_saved_stickers us
      ON us.sticker_id = s.id AND us.user_id = v_uid
    LEFT JOIN public.profiles p ON p.id = s.creator_id
    WHERE us.user_id IS NOT NULL OR s.creator_id = v_uid
    ORDER BY COALESCE(us.created_at, s.created_at) DESC
    LIMIT v_lim
  ) t;

  SELECT COALESCE(jsonb_agg(row_to_json(t)), '[]'::jsonb)
  INTO v_discover
  FROM (
    SELECT
      s.id,
      s.creator_id,
      s.title,
      s.pack_name,
      s.image_url,
      s.is_animated,
      s.usage_count,
      s.created_at,
      COALESCE(p.handle, '') AS creator_handle,
      COALESCE(p.display_name, p.handle, '') AS creator_name,
      EXISTS (
        SELECT 1 FROM public.user_saved_stickers us
        WHERE us.sticker_id = s.id AND us.user_id = v_uid
      ) OR s.creator_id = v_uid AS is_saved,
      (s.creator_id = v_uid) AS is_mine
    FROM public.stickers s
    LEFT JOIN public.profiles p ON p.id = s.creator_id
    ORDER BY s.usage_count DESC, s.created_at DESC
    LIMIT 60
  ) t;

  RETURN jsonb_build_object(
    'my_stickers', v_my,
    'discover_stickers', v_discover
  );
END;
$$;

-- 2. Create a sticker & auto-save into creator's collection (FREE for all)
CREATE OR REPLACE FUNCTION public.create_sticker(
  p_image_url text,
  p_title text DEFAULT '',
  p_pack_name text DEFAULT 'My Stickers',
  p_is_animated boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_url text := trim(COALESCE(p_image_url, ''));
  v_title text := left(trim(COALESCE(p_title, '')), 40);
  v_pack text := COALESCE(NULLIF(left(trim(COALESCE(p_pack_name, '')), 40), ''), 'My Stickers');
  v_row public.stickers%ROWTYPE;
  v_handle text := '';
  v_name text := '';
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  IF v_url = '' OR NOT (v_url ~* '^https?://') THEN
    RAISE EXCEPTION 'A valid sticker image URL is required';
  END IF;

  INSERT INTO public.stickers (creator_id, title, pack_name, image_url, is_animated)
  VALUES (v_uid, v_title, v_pack, v_url, COALESCE(p_is_animated, false))
  RETURNING * INTO v_row;

  INSERT INTO public.user_saved_stickers (user_id, sticker_id)
  VALUES (v_uid, v_row.id)
  ON CONFLICT (user_id, sticker_id) DO NOTHING;

  SELECT COALESCE(handle, ''), COALESCE(display_name, handle, '')
  INTO v_handle, v_name
  FROM public.profiles
  WHERE id = v_uid;

  RETURN jsonb_build_object(
    'id', v_row.id,
    'creator_id', v_row.creator_id,
    'title', v_row.title,
    'pack_name', v_row.pack_name,
    'image_url', v_row.image_url,
    'is_animated', v_row.is_animated,
    'usage_count', v_row.usage_count,
    'created_at', v_row.created_at,
    'creator_handle', v_handle,
    'creator_name', v_name,
    'is_saved', true,
    'is_mine', true
  );
END;
$$;

-- 3. Tap-to-save any sticker into the user's personal collection (FREE for all)
CREATE OR REPLACE FUNCTION public.save_sticker_to_collection(
  p_sticker_id uuid DEFAULT NULL,
  p_image_url text DEFAULT NULL,
  p_title text DEFAULT '',
  p_pack_name text DEFAULT 'Saved Stickers'
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_sid uuid := p_sticker_id;
  v_url text := trim(COALESCE(p_image_url, ''));
  v_row public.stickers%ROWTYPE;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  IF v_sid IS NOT NULL THEN
    SELECT * INTO v_row FROM public.stickers WHERE id = v_sid;
  END IF;

  IF v_row.id IS NULL AND v_url <> '' AND v_url ~* '^https?://' THEN
    SELECT * INTO v_row FROM public.stickers WHERE image_url = v_url ORDER BY created_at ASC LIMIT 1;
    IF v_row.id IS NULL THEN
      INSERT INTO public.stickers (creator_id, title, pack_name, image_url, is_animated)
      VALUES (
        v_uid,
        left(trim(COALESCE(p_title, '')), 40),
        COALESCE(NULLIF(left(trim(COALESCE(p_pack_name, '')), 40), ''), 'Saved Stickers'),
        v_url,
        (v_url ~* '\.gif(\?|$)')
      )
      RETURNING * INTO v_row;
    END IF;
  END IF;

  IF v_row.id IS NULL THEN
    RAISE EXCEPTION 'Sticker not found';
  END IF;

  INSERT INTO public.user_saved_stickers (user_id, sticker_id)
  VALUES (v_uid, v_row.id)
  ON CONFLICT (user_id, sticker_id) DO NOTHING;

  UPDATE public.stickers
  SET usage_count = usage_count + 1
  WHERE id = v_row.id;

  RETURN jsonb_build_object(
    'ok', true,
    'saved', true,
    'sticker_id', v_row.id,
    'image_url', v_row.image_url,
    'title', v_row.title,
    'pack_name', v_row.pack_name,
    'is_animated', v_row.is_animated
  );
END;
$$;

-- 4. Remove a sticker from the user's collection (FREE for all)
CREATE OR REPLACE FUNCTION public.remove_sticker_from_collection(
  p_sticker_id uuid,
  p_delete_if_owner boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := auth.uid();
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  DELETE FROM public.user_saved_stickers
  WHERE user_id = v_uid AND sticker_id = p_sticker_id;

  IF COALESCE(p_delete_if_owner, false) THEN
    DELETE FROM public.stickers
    WHERE id = p_sticker_id AND creator_id = v_uid;
  END IF;

  RETURN jsonb_build_object('ok', true, 'removed', true, 'sticker_id', p_sticker_id);
END;
$$;

REVOKE ALL ON FUNCTION public.list_my_stickers(integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_my_stickers(integer) TO authenticated;

REVOKE ALL ON FUNCTION public.create_sticker(text, text, text, boolean) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.create_sticker(text, text, text, boolean) TO authenticated;

REVOKE ALL ON FUNCTION public.save_sticker_to_collection(uuid, text, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.save_sticker_to_collection(uuid, text, text, text) TO authenticated;

REVOKE ALL ON FUNCTION public.remove_sticker_from_collection(uuid, boolean) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.remove_sticker_from_collection(uuid, boolean) TO authenticated;
