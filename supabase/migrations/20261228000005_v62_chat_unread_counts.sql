-- v62: WhatsApp-style server-backed chat unread counts + mark-as-unread RPC + backfill

CREATE OR REPLACE FUNCTION private.trg_messages_increment_unread()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
BEGIN
  IF NEW.unsent_at IS NOT NULL THEN
    RETURN NEW;
  END IF;

  UPDATE public.conversation_members
  SET unread_count = COALESCE(unread_count, 0) + 1
  WHERE conversation_id = NEW.conversation_id
    AND user_id <> NEW.sender_id;

  UPDATE public.conversations
  SET updated_at = now()
  WHERE id = NEW.conversation_id;

  RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION private.trg_messages_increment_unread() FROM PUBLIC, anon, authenticated;

DROP TRIGGER IF EXISTS trg_messages_increment_unread ON public.messages;
CREATE TRIGGER trg_messages_increment_unread
  AFTER INSERT ON public.messages
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_messages_increment_unread();

CREATE OR REPLACE FUNCTION public.mark_conversation_unread(p_conversation_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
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
  SET unread_count = GREATEST(COALESCE(unread_count, 0), 1)
  WHERE conversation_id = p_conversation_id AND user_id = v_uid;

  RETURN jsonb_build_object('ok', true);
END;
$$;

REVOKE ALL ON FUNCTION public.mark_conversation_unread(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.mark_conversation_unread(uuid) TO authenticated, service_role;

-- Backfill unread_count for existing member rows currently at 0
UPDATE public.conversation_members cm
SET unread_count = sub.cnt
FROM (
  SELECT
    cm2.conversation_id,
    cm2.user_id,
    COUNT(m.id)::int AS cnt
  FROM public.conversation_members cm2
  JOIN public.messages m
    ON m.conversation_id = cm2.conversation_id
   AND m.sender_id <> cm2.user_id
   AND m.unsent_at IS NULL
   AND m.created_at > COALESCE(cm2.last_read_at, cm2.joined_at, '-infinity'::timestamptz)
   AND NOT EXISTS (
     SELECT 1 FROM public.message_reads mr
     WHERE mr.message_id = m.id AND mr.user_id = cm2.user_id
   )
  WHERE COALESCE(cm2.unread_count, 0) = 0
  GROUP BY cm2.conversation_id, cm2.user_id
) sub
WHERE cm.conversation_id = sub.conversation_id
  AND cm.user_id = sub.user_id
  AND sub.cnt > 0;

NOTIFY pgrst, 'reload schema';
