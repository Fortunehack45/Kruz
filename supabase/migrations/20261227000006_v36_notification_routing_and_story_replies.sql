-- v36: exact notification deep-link targets, follow notification dedupe & clean copy, and rich story reply attachments on messages

ALTER TABLE public.notifications
  ADD COLUMN IF NOT EXISTS target_conversation_id uuid REFERENCES public.conversations(id) ON DELETE SET NULL;

ALTER TABLE public.notifications
  ADD COLUMN IF NOT EXISTS target_community_slug text;

ALTER TABLE public.notifications
  ADD COLUMN IF NOT EXISTS metadata jsonb NOT NULL DEFAULT '{}'::jsonb;

CREATE INDEX IF NOT EXISTS idx_notifications_target_conv
  ON public.notifications (target_conversation_id)
  WHERE target_conversation_id IS NOT NULL;

ALTER TABLE public.messages
  ADD COLUMN IF NOT EXISTS story_reply jsonb;

-- Backfill target_conversation_id on historical DM message notifications
UPDATE public.notifications n
SET target_conversation_id = sub.conversation_id
FROM (
  SELECT n2.id AS notif_id, cm1.conversation_id
  FROM public.notifications n2
  JOIN public.conversation_members cm1 ON cm1.user_id = n2.user_id
  JOIN public.conversation_members cm2 ON cm2.conversation_id = cm1.conversation_id AND cm2.user_id = n2.actor_id
  JOIN public.conversations c ON c.id = cm1.conversation_id AND c.kind = 'dm'
  WHERE n2.kind = 'message'
    AND n2.target_conversation_id IS NULL
    AND n2.actor_id IS NOT NULL
) sub
WHERE n.id = sub.notif_id
  AND n.target_conversation_id IS NULL;

-- Update enqueue_kruz_notification to persist target_conversation_id, target_community_slug, and metadata
CREATE OR REPLACE FUNCTION private.enqueue_kruz_notification(
  p_user_id uuid,
  p_actor_id uuid,
  p_kind text,
  p_title text,
  p_body text,
  p_target_tab text DEFAULT 'pulse'::text,
  p_target_post_id uuid DEFAULT NULL::uuid,
  p_channel text DEFAULT 'kruz_social'::text,
  p_extra jsonb DEFAULT '{}'::jsonb
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_prefs jsonb;
  v_pref_key text;
  v_push_enabled boolean;
  v_conv_id uuid;
  v_comm_slug text;
BEGIN
  IF p_user_id IS NULL THEN RETURN; END IF;
  IF p_actor_id IS NOT NULL AND p_actor_id = p_user_id THEN RETURN; END IF;

  SELECT coalesce(notification_preferences, '{}'::jsonb)
    INTO v_prefs
    FROM public.profiles
   WHERE id = p_user_id;

  v_prefs := coalesce(v_prefs, '{}'::jsonb);

  v_pref_key := CASE lower(coalesce(p_kind, ''))
    WHEN 'mention' THEN 'mentions_replies'
    WHEN 'reply' THEN 'mentions_replies'
    WHEN 'comment' THEN 'mentions_replies'
    WHEN 'like' THEN 'likes_reposts'
    WHEN 'repost' THEN 'likes_reposts'
    WHEN 'quote' THEN 'likes_reposts'
    WHEN 'follow' THEN 'new_followers'
    WHEN 'message' THEN 'direct_messages'
    WHEN 'vibe' THEN 'vibe_calls'
    WHEN 'call' THEN 'vibe_calls'
    WHEN 'live' THEN 'live_spaces'
    WHEN 'space' THEN 'live_spaces'
    WHEN 'post' THEN 'campus_highlights'
    WHEN 'campus' THEN 'campus_highlights'
    WHEN 'verification' THEN 'account_alerts'
    WHEN 'affiliate' THEN 'account_alerts'
    WHEN 'account' THEN 'account_alerts'
    ELSE NULL
  END;

  IF v_pref_key IS NOT NULL AND coalesce((v_prefs ->> v_pref_key)::boolean, true) = false THEN
    RETURN;
  END IF;

  v_conv_id := CASE
    WHEN (p_extra ->> 'conversation_id') ~ '^[0-9a-fA-F-]{36}$'
      THEN (p_extra ->> 'conversation_id')::uuid
    ELSE NULL
  END;
  v_comm_slug := NULLIF(p_extra ->> 'community_slug', '');

  INSERT INTO public.notifications (
    user_id, actor_id, kind, title, body, target_tab, target_post_id,
    target_conversation_id, target_community_slug, metadata
  )
  VALUES (
    p_user_id, p_actor_id, p_kind, p_title, p_body, p_target_tab, p_target_post_id,
    v_conv_id, v_comm_slug, COALESCE(p_extra, '{}'::jsonb)
  );

  v_push_enabled := coalesce((v_prefs ->> 'push_enabled')::boolean, true);
  IF v_push_enabled THEN
    INSERT INTO public.push_outbox (user_id, kind, title, body, channel, data_json)
    VALUES (
      p_user_id,
      p_kind,
      p_title,
      p_body,
      p_channel,
      jsonb_build_object(
        'kind', p_kind,
        'target_tab', p_target_tab,
        'target_post_id', p_target_post_id,
        'target_conversation_id', v_conv_id,
        'target_community_slug', v_comm_slug
      ) || COALESCE(p_extra, '{}'::jsonb)
    );
  END IF;
END;
$function$;

-- Update trg_notify_message to format story replies cleanly & include conversation_id + is_story_reply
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
  v_member record;
BEGIN
  SELECT COALESCE(NULLIF(display_name, ''), handle, 'Someone') INTO v_sender_name
  FROM public.profiles WHERE id = NEW.sender_id;

  v_body := CASE
    WHEN v_is_story THEN 'Replied to your story: ' || left(COALESCE(NULLIF(btrim(NEW.body), ''), '🔥'), 90)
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
        'is_story_reply', v_is_story
      )
    );
  END LOOP;
  RETURN NEW;
END;
$function$;

-- Update trg_notify_engagement to route to the post's real tab (pulse | squads | reels)
CREATE OR REPLACE FUNCTION private.trg_notify_engagement()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_author_id uuid;
  v_kind text;
  v_tab text;
  v_actor_name text;
  v_snippet text;
BEGIN
  IF NEW.kind NOT IN ('like', 'repost') THEN RETURN NEW; END IF;
  SELECT author_id, kind, left(COALESCE(body, title, ''), 90)
    INTO v_author_id, v_kind, v_snippet
  FROM public.posts WHERE id = NEW.post_id;
  IF v_author_id IS NULL OR v_author_id = NEW.user_id THEN RETURN NEW; END IF;

  v_tab := CASE
    WHEN v_kind = 'squad' THEN 'squads'
    WHEN v_kind = 'reel' THEN 'reels'
    ELSE 'pulse'
  END;

  SELECT COALESCE(NULLIF(display_name, ''), handle, 'Someone') INTO v_actor_name
  FROM public.profiles WHERE id = NEW.user_id;

  PERFORM private.enqueue_kruz_notification(
    v_author_id,
    NEW.user_id,
    NEW.kind,
    CASE WHEN NEW.kind = 'like' THEN v_actor_name || ' liked your post' ELSE v_actor_name || ' reposted your post' END,
    COALESCE(v_snippet, ''),
    v_tab,
    NEW.post_id,
    'kruz_social'
  );
  RETURN NEW;
END;
$function$;

-- Update sync_follow_counts to dedupe rapid follow notifications (10 min window) and use clean title/body
CREATE OR REPLACE FUNCTION public.sync_follow_counts()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_actor_name text;
BEGIN
  IF TG_OP = 'INSERT' THEN
    UPDATE public.profiles SET following_count = following_count + 1 WHERE id = NEW.follower_id;
    UPDATE public.profiles SET followers_count = followers_count + 1 WHERE id = NEW.followee_id;

    IF EXISTS (
      SELECT 1 FROM public.notifications
      WHERE user_id = NEW.followee_id
        AND actor_id = NEW.follower_id
        AND kind = 'follow'
        AND created_at > now() - interval '10 minutes'
    ) THEN
      RETURN NULL;
    END IF;

    SELECT coalesce(NULLIF(display_name, ''), handle, 'Someone') INTO v_actor_name
      FROM public.profiles WHERE id = NEW.follower_id;
    PERFORM private.enqueue_kruz_notification(
      NEW.followee_id,
      NEW.follower_id,
      'follow',
      v_actor_name,
      'started following you',
      'profile',
      NULL,
      'kruz_social'
    );
  ELSIF TG_OP = 'DELETE' THEN
    UPDATE public.profiles SET following_count = greatest(0, following_count - 1) WHERE id = OLD.follower_id;
    UPDATE public.profiles SET followers_count = greatest(0, followers_count - 1) WHERE id = OLD.followee_id;
  END IF;
  RETURN NULL;
END;
$function$;

NOTIFY pgrst, 'reload schema';
