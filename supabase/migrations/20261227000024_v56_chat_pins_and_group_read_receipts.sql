-- v56: Chat pinned messages (tiered 5/8/12), pinned chats (tiered 3/5/10),
-- and group message read receipts ("Seen by") with strict RLS & server-side enforcement.

-- 1. Pinned messages per conversation
CREATE TABLE IF NOT EXISTS public.pinned_messages (
  conversation_id uuid NOT NULL REFERENCES public.conversations(id) ON DELETE CASCADE,
  message_id uuid NOT NULL REFERENCES public.messages(id) ON DELETE CASCADE,
  pinned_by uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  pinned_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (conversation_id, message_id)
);

CREATE INDEX IF NOT EXISTS idx_pinned_messages_conv_at
  ON public.pinned_messages (conversation_id, pinned_at DESC);

ALTER TABLE public.pinned_messages ENABLE ROW LEVEL SECURITY;

GRANT SELECT, INSERT, DELETE ON public.pinned_messages TO authenticated;

DROP POLICY IF EXISTS "pinned_messages_select_member" ON public.pinned_messages;
CREATE POLICY "pinned_messages_select_member"
  ON public.pinned_messages FOR SELECT
  TO authenticated
  USING (
    EXISTS (
      SELECT 1 FROM public.conversation_members cm
      WHERE cm.conversation_id = pinned_messages.conversation_id
        AND cm.user_id = (select auth.uid())
    )
  );

DROP POLICY IF EXISTS "pinned_messages_insert_member" ON public.pinned_messages;
CREATE POLICY "pinned_messages_insert_member"
  ON public.pinned_messages FOR INSERT
  TO authenticated
  WITH CHECK (
    pinned_by = (select auth.uid())
    AND EXISTS (
      SELECT 1 FROM public.conversation_members cm
      WHERE cm.conversation_id = pinned_messages.conversation_id
        AND cm.user_id = (select auth.uid())
    )
  );

DROP POLICY IF EXISTS "pinned_messages_delete_member" ON public.pinned_messages;
CREATE POLICY "pinned_messages_delete_member"
  ON public.pinned_messages FOR DELETE
  TO authenticated
  USING (
    EXISTS (
      SELECT 1 FROM public.conversation_members cm
      WHERE cm.conversation_id = pinned_messages.conversation_id
        AND cm.user_id = (select auth.uid())
    )
  );

-- 2. Per-message read receipts for group "Seen by"
CREATE TABLE IF NOT EXISTS public.message_reads (
  message_id uuid NOT NULL REFERENCES public.messages(id) ON DELETE CASCADE,
  conversation_id uuid NOT NULL REFERENCES public.conversations(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  read_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (message_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_message_reads_conv_user
  ON public.message_reads (conversation_id, user_id);

CREATE INDEX IF NOT EXISTS idx_message_reads_msg_read
  ON public.message_reads (message_id, read_at DESC);

ALTER TABLE public.message_reads ENABLE ROW LEVEL SECURITY;

GRANT SELECT, INSERT, UPDATE ON public.message_reads TO authenticated;

DROP POLICY IF EXISTS "message_reads_select_member" ON public.message_reads;
CREATE POLICY "message_reads_select_member"
  ON public.message_reads FOR SELECT
  TO authenticated
  USING (
    EXISTS (
      SELECT 1 FROM public.conversation_members cm
      WHERE cm.conversation_id = message_reads.conversation_id
        AND cm.user_id = (select auth.uid())
    )
  );

DROP POLICY IF EXISTS "message_reads_insert_self" ON public.message_reads;
CREATE POLICY "message_reads_insert_self"
  ON public.message_reads FOR INSERT
  TO authenticated
  WITH CHECK (
    user_id = (select auth.uid())
    AND EXISTS (
      SELECT 1 FROM public.conversation_members cm
      WHERE cm.conversation_id = message_reads.conversation_id
        AND cm.user_id = (select auth.uid())
    )
  );

DROP POLICY IF EXISTS "message_reads_update_self" ON public.message_reads;
CREATE POLICY "message_reads_update_self"
  ON public.message_reads FOR UPDATE
  TO authenticated
  USING (user_id = (select auth.uid()))
  WITH CHECK (
    user_id = (select auth.uid())
    AND EXISTS (
      SELECT 1 FROM public.conversation_members cm
      WHERE cm.conversation_id = message_reads.conversation_id
        AND cm.user_id = (select auth.uid())
    )
  );

-- 3. Supporting indexes
CREATE INDEX IF NOT EXISTS idx_conversation_members_user_pinned
  ON public.conversation_members (user_id, pinned)
  WHERE pinned = true;

CREATE INDEX IF NOT EXISTS idx_messages_reply_to_id
  ON public.messages (reply_to_id)
  WHERE reply_to_id IS NOT NULL;

-- 4. Tier limit helpers (Free: 5 msgs / 3 chats; Premium: 8 msgs / 5 chats; Premium Pro / Org / Gov: 12 msgs / 10 chats)
CREATE OR REPLACE FUNCTION public.kruz_pin_message_limit(p_tier text)
RETURNS int
LANGUAGE sql
IMMUTABLE
SET search_path = public
AS $$
  SELECT CASE lower(coalesce(p_tier, 'free'))
    WHEN 'premium' THEN 8
    WHEN 'premium_pro' THEN 12
    WHEN 'gov' THEN 12
    WHEN 'gov_school' THEN 12
    WHEN 'org_starter' THEN 12
    WHEN 'org_growth' THEN 12
    WHEN 'org_scale' THEN 12
    WHEN 'org_custom' THEN 12
    ELSE 5
  END;
$$;

CREATE OR REPLACE FUNCTION public.kruz_pin_chat_limit(p_tier text)
RETURNS int
LANGUAGE sql
IMMUTABLE
SET search_path = public
AS $$
  SELECT CASE lower(coalesce(p_tier, 'free'))
    WHEN 'premium' THEN 5
    WHEN 'premium_pro' THEN 10
    WHEN 'gov' THEN 10
    WHEN 'gov_school' THEN 10
    WHEN 'org_starter' THEN 10
    WHEN 'org_growth' THEN 10
    WHEN 'org_scale' THEN 10
    WHEN 'org_custom' THEN 10
    ELSE 3
  END;
$$;

-- 5. Toggle pin message RPC (server-side tiered limit enforcement)
CREATE OR REPLACE FUNCTION public.toggle_pin_message(p_conversation_id uuid, p_message_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_tier text;
  v_limit int;
  v_count int;
  v_exists boolean;
  v_msg_ok boolean;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_authenticated');
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM public.conversation_members cm
    WHERE cm.conversation_id = p_conversation_id AND cm.user_id = v_uid
  ) THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_a_member');
  END IF;

  SELECT EXISTS (
    SELECT 1 FROM public.messages m
    WHERE m.id = p_message_id
      AND m.conversation_id = p_conversation_id
      AND m.unsent_at IS NULL
  ) INTO v_msg_ok;

  IF NOT v_msg_ok THEN
    RETURN jsonb_build_object('ok', false, 'error', 'message_not_found');
  END IF;

  SELECT coalesce(p.account_tier, 'free') INTO v_tier
  FROM public.profiles p
  WHERE p.id = v_uid;

  v_limit := public.kruz_pin_message_limit(v_tier);

  SELECT EXISTS (
    SELECT 1 FROM public.pinned_messages pm
    WHERE pm.conversation_id = p_conversation_id AND pm.message_id = p_message_id
  ) INTO v_exists;

  IF v_exists THEN
    DELETE FROM public.pinned_messages
    WHERE conversation_id = p_conversation_id AND message_id = p_message_id;

    SELECT count(*)::int INTO v_count
    FROM public.pinned_messages
    WHERE conversation_id = p_conversation_id;

    RETURN jsonb_build_object('ok', true, 'pinned', false, 'count', v_count, 'limit', v_limit, 'tier', coalesce(v_tier, 'free'));
  END IF;

  SELECT count(*)::int INTO v_count
  FROM public.pinned_messages
  WHERE conversation_id = p_conversation_id;

  IF v_count >= v_limit THEN
    RETURN jsonb_build_object('ok', false, 'error', 'limit_reached', 'count', v_count, 'limit', v_limit, 'tier', coalesce(v_tier, 'free'));
  END IF;

  INSERT INTO public.pinned_messages (conversation_id, message_id, pinned_by)
  VALUES (p_conversation_id, p_message_id, v_uid)
  ON CONFLICT (conversation_id, message_id) DO NOTHING;

  SELECT count(*)::int INTO v_count
  FROM public.pinned_messages
  WHERE conversation_id = p_conversation_id;

  RETURN jsonb_build_object('ok', true, 'pinned', true, 'count', v_count, 'limit', v_limit, 'tier', coalesce(v_tier, 'free'));
END;
$$;

-- 6. Toggle pin conversation RPC (server-side tiered limit enforcement)
CREATE OR REPLACE FUNCTION public.toggle_pin_conversation(p_conversation_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_tier text;
  v_limit int;
  v_count int;
  v_cur_pinned boolean;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_authenticated');
  END IF;

  SELECT cm.pinned INTO v_cur_pinned
  FROM public.conversation_members cm
  WHERE cm.conversation_id = p_conversation_id AND cm.user_id = v_uid;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_a_member');
  END IF;

  SELECT coalesce(p.account_tier, 'free') INTO v_tier
  FROM public.profiles p
  WHERE p.id = v_uid;

  v_limit := public.kruz_pin_chat_limit(v_tier);

  IF coalesce(v_cur_pinned, false) THEN
    UPDATE public.conversation_members
    SET pinned = false
    WHERE conversation_id = p_conversation_id AND user_id = v_uid;

    SELECT count(*)::int INTO v_count
    FROM public.conversation_members
    WHERE user_id = v_uid AND pinned = true;

    RETURN jsonb_build_object('ok', true, 'pinned', false, 'count', v_count, 'limit', v_limit, 'tier', coalesce(v_tier, 'free'));
  END IF;

  SELECT count(*)::int INTO v_count
  FROM public.conversation_members
  WHERE user_id = v_uid AND pinned = true;

  IF v_count >= v_limit THEN
    RETURN jsonb_build_object('ok', false, 'error', 'limit_reached', 'count', v_count, 'limit', v_limit, 'tier', coalesce(v_tier, 'free'));
  END IF;

  UPDATE public.conversation_members
  SET pinned = true
  WHERE conversation_id = p_conversation_id AND user_id = v_uid;

  SELECT count(*)::int INTO v_count
  FROM public.conversation_members
  WHERE user_id = v_uid AND pinned = true;

  RETURN jsonb_build_object('ok', true, 'pinned', true, 'count', v_count, 'limit', v_limit, 'tier', coalesce(v_tier, 'free'));
END;
$$;

-- 7. Mark conversation messages read + record per-message read receipts
CREATE OR REPLACE FUNCTION public.mark_conversation_messages_read(p_conversation_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := auth.uid();
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_authenticated');
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM public.conversation_members cm
    WHERE cm.conversation_id = p_conversation_id AND cm.user_id = v_uid
  ) THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_a_member');
  END IF;

  UPDATE public.conversation_members
  SET unread_count = 0, last_read_at = now()
  WHERE conversation_id = p_conversation_id AND user_id = v_uid;

  INSERT INTO public.message_reads (message_id, conversation_id, user_id, read_at)
  SELECT m.id, m.conversation_id, v_uid, now()
  FROM (
    SELECT id, conversation_id
    FROM public.messages
    WHERE conversation_id = p_conversation_id
      AND sender_id <> v_uid
      AND unsent_at IS NULL
    ORDER BY created_at DESC
    LIMIT 120
  ) m
  ON CONFLICT (message_id, user_id) DO NOTHING;

  UPDATE public.messages
  SET status = 'seen'
  WHERE conversation_id = p_conversation_id
    AND sender_id <> v_uid
    AND coalesce(status, 'sent') <> 'seen'
    AND unsent_at IS NULL;

  RETURN jsonb_build_object('ok', true);
END;
$$;

-- 8. List readers of the caller's own message ("Seen by" in group chats)
CREATE OR REPLACE FUNCTION public.list_message_readers(p_message_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_conv_id uuid;
  v_sender_id uuid;
  v_created_at timestamptz;
  v_total_members int := 0;
  v_readers jsonb := '[]'::jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_authenticated');
  END IF;

  SELECT m.conversation_id, m.sender_id, m.created_at
  INTO v_conv_id, v_sender_id, v_created_at
  FROM public.messages m
  WHERE m.id = p_message_id;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'message_not_found');
  END IF;

  IF v_sender_id <> v_uid THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_sender');
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM public.conversation_members cm
    WHERE cm.conversation_id = v_conv_id AND cm.user_id = v_uid
  ) THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_a_member');
  END IF;

  SELECT count(*)::int INTO v_total_members
  FROM public.conversation_members cm
  WHERE cm.conversation_id = v_conv_id AND cm.user_id <> v_uid;

  SELECT coalesce(jsonb_agg(row_obj ORDER BY read_ts DESC), '[]'::jsonb)
  INTO v_readers
  FROM (
    SELECT
      r.read_ts,
      jsonb_build_object(
        'user_id', p.id,
        'handle', p.handle,
        'display_name', coalesce(nullif(p.display_name, ''), p.handle),
        'avatar_url', p.avatar_url,
        'avatar_shape', p.avatar_shape,
        'account_tier', coalesce(p.account_tier, 'free'),
        'affiliated_org', p.affiliated_org,
        'affiliated_org_avatar_url', p.affiliated_org_avatar_url,
        'read_at', r.read_ts
      ) AS row_obj
    FROM (
      SELECT
        cm.user_id,
        coalesce(mr.read_at, cm.last_read_at) AS read_ts
      FROM public.conversation_members cm
      LEFT JOIN public.message_reads mr
        ON mr.message_id = p_message_id AND mr.user_id = cm.user_id
      WHERE cm.conversation_id = v_conv_id
        AND cm.user_id <> v_uid
        AND (mr.read_at IS NOT NULL OR (cm.last_read_at IS NOT NULL AND cm.last_read_at >= v_created_at))
    ) r
    JOIN public.profiles p ON p.id = r.user_id
  ) sub;

  RETURN jsonb_build_object(
    'ok', true,
    'total_members', v_total_members,
    'readers', v_readers
  );
END;
$$;

REVOKE ALL ON FUNCTION public.kruz_pin_message_limit(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.kruz_pin_chat_limit(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.toggle_pin_message(uuid, uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.toggle_pin_conversation(uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.mark_conversation_messages_read(uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.list_message_readers(uuid) FROM PUBLIC;

GRANT EXECUTE ON FUNCTION public.kruz_pin_message_limit(text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.kruz_pin_chat_limit(text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.toggle_pin_message(uuid, uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.toggle_pin_conversation(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.mark_conversation_messages_read(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.list_message_readers(uuid) TO authenticated;
