-- v38: Rich chat attachments (photo, video, real voice notes, location, shared posts) + notification previews

ALTER TABLE public.messages
  ADD COLUMN IF NOT EXISTS media_type text;

ALTER TABLE public.messages
  ADD COLUMN IF NOT EXISTS attachment jsonb;

CREATE OR REPLACE FUNCTION private.trg_notify_message()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_sender_name text;
  v_body text;
  v_is_story boolean := NEW.story_reply IS NOT NULL;
  v_att_kind text := coalesce(NEW.attachment ->> 'kind', '');
  v_member record;
BEGIN
  SELECT COALESCE(NULLIF(display_name, ''), handle, 'Someone') INTO v_sender_name
  FROM public.profiles WHERE id = NEW.sender_id;

  v_body := CASE
    WHEN v_is_story THEN 'Replied to your story: ' || left(COALESCE(NULLIF(btrim(NEW.body), ''), '🔥'), 90)
    WHEN coalesce(NEW.is_voice_note, false) THEN 'Sent a voice note (' || COALESCE(NULLIF(NEW.voice_duration, ''), '0:05') || ')'
    WHEN NEW.media_type = 'image' THEN
      CASE WHEN btrim(COALESCE(NEW.body, '')) <> '' THEN 'Photo: ' || left(btrim(NEW.body), 90) ELSE 'Sent a photo' END
    WHEN NEW.media_type = 'video' THEN
      CASE WHEN btrim(COALESCE(NEW.body, '')) <> '' THEN 'Video: ' || left(btrim(NEW.body), 90) ELSE 'Sent a video' END
    WHEN v_att_kind = 'location' THEN 'Shared a location: ' || left(COALESCE(NULLIF(NEW.attachment ->> 'label', ''), 'Pin'), 80)
    WHEN v_att_kind = 'post' THEN 'Shared a post'
    ELSE left(COALESCE(NEW.body, 'Sent a message'), 110)
  END;

  FOR v_member IN
    SELECT user_id FROM public.conversation_members
    WHERE conversation_id = NEW.conversation_id AND user_id <> NEW.sender_id
  LOOP
    PERFORM private.enqueue_kruz_notification(
      v_member.user_id,
      NEW.sender_id,
      'message',
      v_sender_name,
      v_body,
      'chat',
      NULL,
      'kruz_messages',
      jsonb_build_object(
        'conversation_id', NEW.conversation_id,
        'message_id', NEW.id,
        'is_story_reply', v_is_story
      )
    );
  END LOOP;

  RETURN NEW;
END;
$function$;
