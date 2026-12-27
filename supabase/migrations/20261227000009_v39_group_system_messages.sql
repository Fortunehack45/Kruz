-- v39: WhatsApp-style group system event messages (create / join / leave)
-- Marks historical and newly inserted group lifecycle messages with media_type = 'system'
-- so all clients render them as centered notification pills instead of chat bubbles.

-- 1. Backfill existing legacy group lifecycle messages
UPDATE public.messages
SET media_type = 'system'
WHERE media_type IS NULL
  AND (
    body = 'Joined the group.'
    OR body = 'Left the group.'
    OR body ~ '^Created group .+\.$'
    OR body ~ '^.+ joined( the group| using an invite link)\.?$'
    OR body ~ '^.+ left\.?$'
  );

-- 2. Update create_group_chat to emit a proper system event row
CREATE OR REPLACE FUNCTION public.create_group_chat(
  p_title text,
  p_description text DEFAULT '',
  p_rules jsonb DEFAULT '[]'::jsonb,
  p_avatar_url text DEFAULT NULL,
  p_banner_url text DEFAULT NULL,
  p_accent_color text DEFAULT '#FF4F04',
  p_is_public boolean DEFAULT true
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_code text;
  v_row public.conversations%rowtype;
  v_actor text;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF char_length(btrim(coalesce(p_title, ''))) < 2 THEN RAISE EXCEPTION 'Group name must be at least 2 characters'; END IF;

  SELECT coalesce(nullif(btrim(display_name), ''), nullif(btrim(handle), ''), 'Member')
  INTO v_actor
  FROM public.profiles WHERE id = v_uid;

  v_code := 'KRUZ-' || upper(substring(md5(random()::text || clock_timestamp()::text) FROM 1 FOR 6));

  INSERT INTO public.conversations (
    kind, title, topic, description, rules, avatar_url, banner_url,
    accent_color, invite_code, is_public, members_count, created_by, updated_at
  ) VALUES (
    'group',
    left(btrim(p_title), 40),
    left(coalesce(p_description, ''), 120),
    left(coalesce(p_description, ''), 240),
    coalesce(p_rules, '[]'::jsonb),
    p_avatar_url,
    p_banner_url,
    coalesce(nullif(btrim(p_accent_color), ''), '#FF4F04'),
    v_code,
    coalesce(p_is_public, true),
    1,
    v_uid,
    now()
  ) RETURNING * INTO v_row;

  INSERT INTO public.conversation_members (conversation_id, user_id, role, unread_count)
  VALUES (v_row.id, v_uid, 'admin', 0);

  INSERT INTO public.messages (conversation_id, sender_id, body, media_type, status)
  VALUES (v_row.id, v_uid, coalesce(v_actor, 'Member') || ' created group ' || v_row.title, 'system', 'seen');

  RETURN to_jsonb(v_row) || jsonb_build_object('is_admin', true);
END;
$$;

-- 3. Update join_group_chat to emit a proper system event row
CREATE OR REPLACE FUNCTION public.join_group_chat(
  p_conversation_id uuid DEFAULT NULL,
  p_invite_code text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_row public.conversations%rowtype;
  v_inserted boolean := false;
  v_count integer;
  v_actor text;
  v_via_code boolean := nullif(btrim(coalesce(p_invite_code, '')), '') IS NOT NULL;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;

  IF v_via_code THEN
    SELECT * INTO v_row FROM public.conversations
    WHERE kind = 'group' AND upper(invite_code) = upper(btrim(p_invite_code));
    IF NOT FOUND THEN RAISE EXCEPTION 'Invalid group invite code'; END IF;
  ELSIF p_conversation_id IS NOT NULL THEN
    SELECT * INTO v_row FROM public.conversations
    WHERE id = p_conversation_id AND kind = 'group' AND is_public = true;
    IF NOT FOUND THEN RAISE EXCEPTION 'Group not found or invite required'; END IF;
  ELSE
    RAISE EXCEPTION 'Provide a group ID or invite code';
  END IF;

  INSERT INTO public.conversation_members (conversation_id, user_id, role, unread_count)
  VALUES (v_row.id, v_uid, 'member', 0)
  ON CONFLICT (conversation_id, user_id) DO NOTHING
  RETURNING true INTO v_inserted;

  SELECT count(*)::integer INTO v_count FROM public.conversation_members WHERE conversation_id = v_row.id;
  UPDATE public.conversations SET members_count = v_count, updated_at = now() WHERE id = v_row.id
  RETURNING * INTO v_row;

  IF coalesce(v_inserted, false) THEN
    SELECT coalesce(nullif(btrim(display_name), ''), nullif(btrim(handle), ''), 'Member')
    INTO v_actor
    FROM public.profiles WHERE id = v_uid;

    INSERT INTO public.messages (conversation_id, sender_id, body, media_type, status)
    VALUES (
      v_row.id,
      v_uid,
      coalesce(v_actor, 'Member') || CASE WHEN v_via_code THEN ' joined using an invite link' ELSE ' joined the group' END,
      'system',
      'seen'
    );
  END IF;

  RETURN to_jsonb(v_row) || jsonb_build_object(
    'is_admin', (v_row.created_by = v_uid) OR EXISTS (
      SELECT 1 FROM public.conversation_members WHERE conversation_id = v_row.id AND user_id = v_uid AND role = 'admin'
    )
  );
END;
$$;

-- 4. Update leave_group_chat to emit a proper system event row
CREATE OR REPLACE FUNCTION public.leave_group_chat(p_conversation_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_count integer;
  v_next_admin uuid;
  v_actor text;
  v_was_member boolean := false;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;

  DELETE FROM public.conversation_members
  WHERE conversation_id = p_conversation_id AND user_id = v_uid
  RETURNING true INTO v_was_member;

  SELECT count(*)::integer INTO v_count FROM public.conversation_members WHERE conversation_id = p_conversation_id;

  IF v_count > 0 AND NOT EXISTS (
    SELECT 1 FROM public.conversation_members WHERE conversation_id = p_conversation_id AND role = 'admin'
  ) THEN
    SELECT user_id INTO v_next_admin FROM public.conversation_members
    WHERE conversation_id = p_conversation_id ORDER BY joined_at ASC LIMIT 1;
    IF v_next_admin IS NOT NULL THEN
      UPDATE public.conversation_members SET role = 'admin'
      WHERE conversation_id = p_conversation_id AND user_id = v_next_admin;
    END IF;
  END IF;

  IF coalesce(v_was_member, false) AND v_count > 0 THEN
    SELECT coalesce(nullif(btrim(display_name), ''), nullif(btrim(handle), ''), 'Member')
    INTO v_actor
    FROM public.profiles WHERE id = v_uid;

    INSERT INTO public.messages (conversation_id, sender_id, body, media_type, status)
    VALUES (p_conversation_id, v_uid, coalesce(v_actor, 'Member') || ' left', 'system', 'seen');
  END IF;

  UPDATE public.conversations SET members_count = v_count, updated_at = now() WHERE id = p_conversation_id;
  RETURN jsonb_build_object('ok', true, 'conversation_id', p_conversation_id, 'members_count', v_count);
END;
$$;

REVOKE ALL ON FUNCTION public.create_group_chat(text, text, jsonb, text, text, text, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.create_group_chat(text, text, jsonb, text, text, text, boolean) TO authenticated;
REVOKE ALL ON FUNCTION public.join_group_chat(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.join_group_chat(uuid, text) TO authenticated;
REVOKE ALL ON FUNCTION public.leave_group_chat(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.leave_group_chat(uuid) TO authenticated;
