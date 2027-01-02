-- v114: Add delivered read-receipt RPC, prevent pending-request last_read_at leak,
-- and filter suppressed pending-request members from list_message_readers.

CREATE OR REPLACE FUNCTION public.mark_conversation_messages_delivered(p_conversation_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_req_status text;
  v_send_receipts boolean := false;
  v_updated int := 0;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_authenticated');
  END IF;

  SELECT coalesce(cm.request_status, 'accepted')
    INTO v_req_status
    FROM public.conversation_members cm
   WHERE cm.conversation_id = p_conversation_id
     AND cm.user_id = v_uid;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_a_member');
  END IF;

  IF v_req_status = 'pending' THEN
    SELECT coalesce(dm_read_receipts_in_requests, false)
      INTO v_send_receipts
      FROM public.profiles
     WHERE id = v_uid;
    IF NOT v_send_receipts THEN
      RETURN jsonb_build_object('ok', true, 'receipts_suppressed', true, 'updated', 0);
    END IF;
  END IF;

  UPDATE public.messages
     SET status = 'delivered'
   WHERE conversation_id = p_conversation_id
     AND sender_id <> v_uid
     AND coalesce(status, 'sent') = 'sent'
     AND unsent_at IS NULL;
  GET DIAGNOSTICS v_updated = ROW_COUNT;

  RETURN jsonb_build_object('ok', true, 'updated', v_updated);
END;
$function$;

GRANT EXECUTE ON FUNCTION public.mark_conversation_messages_delivered(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.mark_conversation_messages_read(p_conversation_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_req_status text;
  v_send_receipts boolean := false;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_authenticated');
  END IF;

  SELECT coalesce(cm.request_status, 'accepted')
    INTO v_req_status
    FROM public.conversation_members cm
   WHERE cm.conversation_id = p_conversation_id AND cm.user_id = v_uid;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_a_member');
  END IF;

  IF v_req_status = 'pending' THEN
    SELECT coalesce(dm_read_receipts_in_requests, false)
      INTO v_send_receipts
      FROM public.profiles
     WHERE id = v_uid;
    IF NOT v_send_receipts THEN
      -- Clear unread badge locally without updating last_read_at or leaking read receipts.
      UPDATE public.conversation_members
         SET unread_count = 0
       WHERE conversation_id = p_conversation_id AND user_id = v_uid;
      RETURN jsonb_build_object('ok', true, 'receipts_suppressed', true);
    END IF;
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
$function$;

CREATE OR REPLACE FUNCTION public.list_message_readers(p_message_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public'
AS $function$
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
      JOIN public.profiles pr ON pr.id = cm.user_id
      LEFT JOIN public.message_reads mr
        ON mr.message_id = p_message_id AND mr.user_id = cm.user_id
      WHERE cm.conversation_id = v_conv_id
        AND cm.user_id <> v_uid
        AND NOT (
          coalesce(cm.request_status, 'accepted') = 'pending'
          AND NOT coalesce(pr.dm_read_receipts_in_requests, false)
        )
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
$function$;
