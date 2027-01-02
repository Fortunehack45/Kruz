-- v115: Custom emojis — Premium+ gating, creator-owned private by default,
-- unconditional ID resolution (zero raw tokens), copy/save for any existing emoji,
-- rename RPC, and mutual 1:1 DM peer sharing for Premium+ participants.

CREATE OR REPLACE FUNCTION public.is_kruz_premium_user(p_user_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM public.profiles
    WHERE id = p_user_id
      AND lower(coalesce(btrim(account_tier), 'free')) NOT IN ('', 'free')
  );
$$;

GRANT EXECUTE ON FUNCTION public.is_kruz_premium_user(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.create_custom_emoji(
  p_id uuid,
  p_shortcode text,
  p_image_url text,
  p_format text DEFAULT 'png'::text,
  p_is_animated boolean DEFAULT false,
  p_visibility text DEFAULT 'private'::text,
  p_community_slug text DEFAULT NULL::text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_code text := lower(regexp_replace(COALESCE(p_shortcode, ''), '[^a-zA-Z0-9_]', '', 'g'));
  v_fmt text := lower(btrim(COALESCE(p_format, 'png')));
  v_url text := btrim(COALESCE(p_image_url, ''));
  v_count int;
  v_row public.custom_emojis%ROWTYPE;
  v_handle text;
  v_name text;
  v_avatar text;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  IF NOT public.is_kruz_premium_user(v_uid) THEN
    RAISE EXCEPTION 'Custom emojis are only available for Kruz Premium members and above.' USING ERRCODE = '42501';
  END IF;
  IF length(v_code) < 2 OR length(v_code) > 32 THEN
    RAISE EXCEPTION 'Emoji name must be 2 to 32 letters, numbers, or underscores';
  END IF;
  IF v_fmt NOT IN ('png', 'webp', 'gif') THEN
    RAISE EXCEPTION 'Invalid emoji format';
  END IF;
  IF v_url = '' OR v_url NOT LIKE 'https://%' THEN
    RAISE EXCEPTION 'Invalid emoji image URL';
  END IF;

  SELECT COUNT(*)::int INTO v_count
  FROM public.custom_emojis
  WHERE creator_id = v_uid;

  IF v_count >= 100 THEN
    RAISE EXCEPTION 'You have reached the limit of 100 custom emojis';
  END IF;
  IF EXISTS (
    SELECT 1 FROM public.custom_emojis
    WHERE creator_id = v_uid AND shortcode = v_code
  ) THEN
    RAISE EXCEPTION 'You already have an emoji named :%:', v_code;
  END IF;

  -- Creator-owned private by default; Premium+ users can copy/save any seen emoji,
  -- and DM peers who are Premium+ get it opened in their shared 1:1 DM.
  INSERT INTO public.custom_emojis (
    id, creator_id, shortcode, image_url, format, is_animated, visibility, community_slug
  )
  VALUES (
    COALESCE(p_id, gen_random_uuid()),
    v_uid,
    v_code,
    v_url,
    v_fmt,
    COALESCE(p_is_animated, false),
    'private',
    NULLIF(btrim(COALESCE(p_community_slug, '')), '')
  )
  RETURNING * INTO v_row;

  SELECT COALESCE(handle, 'user'), COALESCE(nullif(btrim(display_name), ''), handle, 'Creator'), avatar_url
    INTO v_handle, v_name, v_avatar
  FROM public.profiles
  WHERE id = v_uid;

  RETURN jsonb_build_object(
    'id', v_row.id,
    'creator_id', v_row.creator_id,
    'creator_handle', v_handle,
    'creator_name', v_name,
    'creator_avatar_url', v_avatar,
    'shortcode', v_row.shortcode,
    'image_url', v_row.image_url,
    'format', v_row.format,
    'is_animated', v_row.is_animated,
    'visibility', v_row.visibility,
    'community_slug', v_row.community_slug,
    'usage_count', v_row.usage_count,
    'created_at', v_row.created_at,
    'is_mine', true,
    'is_saved', false
  );
END;
$$;

GRANT EXECUTE ON FUNCTION public.create_custom_emoji(uuid, text, text, text, boolean, text, text) TO authenticated;

CREATE OR REPLACE FUNCTION public.rename_custom_emoji(
  p_emoji_id uuid,
  p_shortcode text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_code text := lower(regexp_replace(COALESCE(p_shortcode, ''), '[^a-zA-Z0-9_]', '', 'g'));
  v_row public.custom_emojis%ROWTYPE;
  v_handle text;
  v_name text;
  v_avatar text;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  IF NOT public.is_kruz_premium_user(v_uid) THEN
    RAISE EXCEPTION 'Custom emojis are only available for Kruz Premium members and above.' USING ERRCODE = '42501';
  END IF;
  IF length(v_code) < 2 OR length(v_code) > 32 THEN
    RAISE EXCEPTION 'Emoji name must be 2 to 32 letters, numbers, or underscores';
  END IF;

  SELECT * INTO v_row
  FROM public.custom_emojis
  WHERE id = p_emoji_id AND creator_id = v_uid;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Emoji not found or not owned by you';
  END IF;

  IF EXISTS (
    SELECT 1 FROM public.custom_emojis
    WHERE creator_id = v_uid AND shortcode = v_code AND id <> p_emoji_id
  ) THEN
    RAISE EXCEPTION 'You already have an emoji named :%:', v_code;
  END IF;

  UPDATE public.custom_emojis
  SET shortcode = v_code
  WHERE id = p_emoji_id AND creator_id = v_uid
  RETURNING * INTO v_row;

  SELECT COALESCE(handle, 'user'), COALESCE(nullif(btrim(display_name), ''), handle, 'Creator'), avatar_url
    INTO v_handle, v_name, v_avatar
  FROM public.profiles
  WHERE id = v_uid;

  RETURN jsonb_build_object(
    'id', v_row.id,
    'creator_id', v_row.creator_id,
    'creator_handle', v_handle,
    'creator_name', v_name,
    'creator_avatar_url', v_avatar,
    'shortcode', v_row.shortcode,
    'image_url', v_row.image_url,
    'format', v_row.format,
    'is_animated', v_row.is_animated,
    'visibility', v_row.visibility,
    'community_slug', v_row.community_slug,
    'usage_count', v_row.usage_count,
    'created_at', v_row.created_at,
    'is_mine', true,
    'is_saved', EXISTS (SELECT 1 FROM public.user_saved_emojis s WHERE s.user_id = v_uid AND s.emoji_id = v_row.id)
  );
END;
$$;

GRANT EXECUTE ON FUNCTION public.rename_custom_emoji(uuid, text) TO authenticated;

CREATE OR REPLACE FUNCTION public.toggle_save_custom_emoji(p_emoji_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_exists boolean := false;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  IF NOT public.is_kruz_premium_user(v_uid) THEN
    RAISE EXCEPTION 'Kruz Premium or above is required to copy and use custom emojis.' USING ERRCODE = '42501';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM public.custom_emojis WHERE id = p_emoji_id) THEN
    RAISE EXCEPTION 'Emoji not found';
  END IF;

  SELECT EXISTS (
    SELECT 1 FROM public.user_saved_emojis
    WHERE user_id = v_uid AND emoji_id = p_emoji_id
  ) INTO v_exists;

  IF v_exists THEN
    DELETE FROM public.user_saved_emojis
    WHERE user_id = v_uid AND emoji_id = p_emoji_id;
    RETURN jsonb_build_object('saved', false, 'emoji_id', p_emoji_id);
  ELSE
    INSERT INTO public.user_saved_emojis (user_id, emoji_id)
    VALUES (v_uid, p_emoji_id)
    ON CONFLICT DO NOTHING;
    RETURN jsonb_build_object('saved', true, 'emoji_id', p_emoji_id);
  END IF;
END;
$$;

GRANT EXECUTE ON FUNCTION public.toggle_save_custom_emoji(uuid) TO authenticated;

-- Unconditional ID resolution so custom emojis ALWAYS render as images straight up
-- for every viewer (including Free users) and NEVER fall back to raw tokens.
CREATE OR REPLACE FUNCTION public.get_custom_emojis_by_ids(p_ids uuid[])
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_items jsonb := '[]'::jsonb;
BEGIN
  IF p_ids IS NULL OR array_length(p_ids, 1) IS NULL THEN
    RETURN '[]'::jsonb;
  END IF;

  SELECT COALESCE(jsonb_agg(
    jsonb_build_object(
      'id', e.id,
      'creator_id', e.creator_id,
      'creator_handle', COALESCE(pr.handle, 'user'),
      'creator_name', COALESCE(nullif(btrim(pr.display_name), ''), pr.handle, 'Creator'),
      'creator_avatar_url', pr.avatar_url,
      'shortcode', e.shortcode,
      'image_url', e.image_url,
      'format', e.format,
      'is_animated', e.is_animated,
      'visibility', e.visibility,
      'community_slug', e.community_slug,
      'usage_count', e.usage_count,
      'created_at', e.created_at,
      'is_mine', (v_uid IS NOT NULL AND e.creator_id = v_uid),
      'is_saved', (v_uid IS NOT NULL AND EXISTS (
        SELECT 1 FROM public.user_saved_emojis s
        WHERE s.user_id = v_uid AND s.emoji_id = e.id
      ))
    )
  ), '[]'::jsonb)
  INTO v_items
  FROM public.custom_emojis e
  JOIN public.profiles pr ON pr.id = e.creator_id
  WHERE e.id = ANY(p_ids[1:60]);

  RETURN v_items;
END;
$$;

GRANT EXECUTE ON FUNCTION public.get_custom_emojis_by_ids(uuid[]) TO authenticated, anon;

CREATE OR REPLACE FUNCTION public.increment_custom_emoji_usage(p_emoji_ids uuid[])
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_cnt int := 0;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  IF p_emoji_ids IS NULL OR array_length(p_emoji_ids, 1) IS NULL THEN
    RETURN jsonb_build_object('ok', true, 'updated', 0);
  END IF;

  UPDATE public.custom_emojis
  SET usage_count = usage_count + 1
  WHERE id = ANY(p_emoji_ids[1:20]);

  GET DIAGNOSTICS v_cnt = ROW_COUNT;
  RETURN jsonb_build_object('ok', true, 'updated', v_cnt);
END;
$$;

GRANT EXECUTE ON FUNCTION public.increment_custom_emoji_usage(uuid[]) TO authenticated;

DROP FUNCTION IF EXISTS public.list_custom_emojis(text, integer);

CREATE OR REPLACE FUNCTION public.list_custom_emojis(
  p_query text DEFAULT NULL::text,
  p_limit integer DEFAULT 120,
  p_dm_peer_id uuid DEFAULT NULL::uuid
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_is_premium boolean := false;
  v_q text := lower(btrim(COALESCE(p_query, '')));
  v_lim int := LEAST(200, GREATEST(10, COALESCE(p_limit, 120)));
  v_mine jsonb := '[]'::jsonb;
  v_saved jsonb := '[]'::jsonb;
  v_dm_peer jsonb := '[]'::jsonb;
  v_has_dm boolean := false;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  v_is_premium := public.is_kruz_premium_user(v_uid);
  IF NOT v_is_premium THEN
    RETURN jsonb_build_object(
      'is_premium', false,
      'mine', '[]'::jsonb,
      'saved', '[]'::jsonb,
      'dm_peer', '[]'::jsonb,
      'community', '[]'::jsonb
    );
  END IF;

  SELECT COALESCE(jsonb_agg(row_obj), '[]'::jsonb) INTO v_mine FROM (
    SELECT jsonb_build_object(
      'id', e.id,
      'creator_id', e.creator_id,
      'creator_handle', COALESCE(pr.handle, 'user'),
      'creator_name', COALESCE(nullif(btrim(pr.display_name), ''), pr.handle, 'Creator'),
      'creator_avatar_url', pr.avatar_url,
      'shortcode', e.shortcode,
      'image_url', e.image_url,
      'format', e.format,
      'is_animated', e.is_animated,
      'visibility', e.visibility,
      'community_slug', e.community_slug,
      'usage_count', e.usage_count,
      'created_at', e.created_at,
      'is_mine', true,
      'is_saved', EXISTS (
        SELECT 1 FROM public.user_saved_emojis s
        WHERE s.user_id = v_uid AND s.emoji_id = e.id
      )
    ) AS row_obj
    FROM public.custom_emojis e
    JOIN public.profiles pr ON pr.id = e.creator_id
    WHERE e.creator_id = v_uid
      AND (v_q = '' OR e.shortcode LIKE '%' || v_q || '%')
    ORDER BY e.created_at DESC
    LIMIT v_lim
  ) m;

  SELECT COALESCE(jsonb_agg(row_obj), '[]'::jsonb) INTO v_saved FROM (
    SELECT jsonb_build_object(
      'id', e.id,
      'creator_id', e.creator_id,
      'creator_handle', COALESCE(pr.handle, 'user'),
      'creator_name', COALESCE(nullif(btrim(pr.display_name), ''), pr.handle, 'Creator'),
      'creator_avatar_url', pr.avatar_url,
      'shortcode', e.shortcode,
      'image_url', e.image_url,
      'format', e.format,
      'is_animated', e.is_animated,
      'visibility', e.visibility,
      'community_slug', e.community_slug,
      'usage_count', e.usage_count,
      'created_at', e.created_at,
      'is_mine', false,
      'is_saved', true
    ) AS row_obj
    FROM public.user_saved_emojis s
    JOIN public.custom_emojis e ON e.id = s.emoji_id
    JOIN public.profiles pr ON pr.id = e.creator_id
    WHERE s.user_id = v_uid
      AND e.creator_id <> v_uid
      AND (v_q = '' OR e.shortcode LIKE '%' || v_q || '%')
    ORDER BY s.created_at DESC
    LIMIT v_lim
  ) sv;

  IF p_dm_peer_id IS NOT NULL AND p_dm_peer_id <> v_uid THEN
    SELECT EXISTS (
      SELECT 1
      FROM public.conversations c
      JOIN public.conversation_members cm1 ON cm1.conversation_id = c.id AND cm1.user_id = v_uid
      JOIN public.conversation_members cm2 ON cm2.conversation_id = c.id AND cm2.user_id = p_dm_peer_id
      WHERE c.kind = 'dm'
    ) INTO v_has_dm;

    IF v_has_dm THEN
      SELECT COALESCE(jsonb_agg(row_obj), '[]'::jsonb) INTO v_dm_peer FROM (
        SELECT jsonb_build_object(
          'id', e.id,
          'creator_id', e.creator_id,
          'creator_handle', COALESCE(pr.handle, 'user'),
          'creator_name', COALESCE(nullif(btrim(pr.display_name), ''), pr.handle, 'Creator'),
          'creator_avatar_url', pr.avatar_url,
          'shortcode', e.shortcode,
          'image_url', e.image_url,
          'format', e.format,
          'is_animated', e.is_animated,
          'visibility', e.visibility,
          'community_slug', e.community_slug,
          'usage_count', e.usage_count,
          'created_at', e.created_at,
          'is_mine', false,
          'is_saved', EXISTS (
            SELECT 1 FROM public.user_saved_emojis s
            WHERE s.user_id = v_uid AND s.emoji_id = e.id
          )
        ) AS row_obj
        FROM public.custom_emojis e
        JOIN public.profiles pr ON pr.id = e.creator_id
        WHERE e.creator_id = p_dm_peer_id
          AND (v_q = '' OR e.shortcode LIKE '%' || v_q || '%')
        ORDER BY e.usage_count DESC, e.created_at DESC
        LIMIT v_lim
      ) dp;
    END IF;
  END IF;

  RETURN jsonb_build_object(
    'is_premium', true,
    'mine', v_mine,
    'saved', v_saved,
    'dm_peer', v_dm_peer,
    'community', '[]'::jsonb
  );
END;
$$;

GRANT EXECUTE ON FUNCTION public.list_custom_emojis(text, integer, uuid) TO authenticated;
