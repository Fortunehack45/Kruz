-- v117: Rich notifications with post media square thumbnails, actual stickers, and exact custom emoji URLs.
-- Populates metadata for new notifications + safely backfills existing rows.

CREATE OR REPLACE FUNCTION private.extract_post_media_meta(p_media jsonb)
RETURNS jsonb
LANGUAGE plpgsql
IMMUTABLE
SET search_path TO ''
AS $function$
DECLARE
  v_first jsonb;
  v_count int;
  v_url text;
  v_is_video boolean;
BEGIN
  IF p_media IS NULL OR jsonb_typeof(p_media) <> 'array' THEN
    RETURN '{}'::jsonb;
  END IF;
  v_count := jsonb_array_length(p_media);
  IF v_count <= 0 THEN
    RETURN '{}'::jsonb;
  END IF;
  v_first := p_media -> 0;
  IF v_first IS NULL OR jsonb_typeof(v_first) <> 'object' THEN
    RETURN '{}'::jsonb;
  END IF;
  v_url := COALESCE(
    NULLIF(btrim(coalesce(v_first ->> 'thumbnail_url', '')), ''),
    NULLIF(btrim(coalesce(v_first ->> 'url', '')), '')
  );
  IF v_url IS NULL THEN
    RETURN '{}'::jsonb;
  END IF;
  v_is_video := lower(coalesce(v_first ->> 'type', '')) = 'video';
  RETURN jsonb_strip_nulls(jsonb_build_object(
    'post_media_url', v_url,
    'post_media_count', v_count,
    'post_media_is_video', v_is_video
  ));
END;
$function$;

CREATE OR REPLACE FUNCTION private.extract_first_custom_emoji_meta(p_text text)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_m text[];
  v_emoji_id uuid;
  v_url text;
  v_shortcode text;
  v_is_anim boolean;
BEGIN
  IF p_text IS NULL OR position('<' IN p_text) = 0 THEN
    RETURN '{}'::jsonb;
  END IF;
  v_m := regexp_match(p_text, '<(a?):([a-zA-Z0-9_]{2,32}):([0-9a-fA-F-]{36})>');
  IF v_m IS NULL THEN
    RETURN '{}'::jsonb;
  END IF;
  v_emoji_id := v_m[3]::uuid;
  SELECT NULLIF(btrim(ce.image_url), ''), NULLIF(btrim(ce.shortcode), ''), coalesce(ce.is_animated, false)
    INTO v_url, v_shortcode, v_is_anim
    FROM public.custom_emojis ce
   WHERE ce.id = v_emoji_id
   LIMIT 1;
  RETURN jsonb_strip_nulls(jsonb_build_object(
    'custom_emoji_id', v_m[3],
    'custom_emoji_shortcode', coalesce(v_shortcode, v_m[2]),
    'custom_emoji_url', v_url,
    'custom_emoji_animated', coalesce(v_is_anim, v_m[1] = 'a')
  ));
EXCEPTION WHEN OTHERS THEN
  RETURN '{}'::jsonb;
END;
$function$;

CREATE OR REPLACE FUNCTION private.trg_notify_message()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_conv_kind text := 'dm';
  v_is_square boolean := false;
  v_group_title text;
  v_group_avatar_url text;
  v_sender_name text;
  v_sender_handle text;
  v_sender_avatar_url text;
  v_sender_is_square boolean := false;
  v_body text;
  v_raw_trim text := btrim(coalesce(NEW.body, ''));
  v_is_story boolean := NEW.story_reply IS NOT NULL;
  v_att_kind text := lower(coalesce(NEW.attachment ->> 'kind', ''));
  v_media_type_lower text := lower(coalesce(NEW.media_type, ''));
  v_is_sticker boolean := (v_media_type_lower = 'sticker' OR v_att_kind = 'sticker');
  v_sticker_url text;
  v_msg_media_url text;
  v_msg_media_type text;
  v_emoji_meta jsonb := '{}'::jsonb;
  v_recent_messages jsonb := '[]'::jsonb;
  v_title text;
  v_notif_body text;
  v_member record;
  v_reply_owner uuid;
  v_extra jsonb;
  v_msg_count int := 0;
  v_game_type text;
BEGIN
  IF NEW.unsent_at IS NOT NULL THEN
    RETURN NEW;
  END IF;

  IF coalesce(current_setting('app.kruz_skip_msg_notify', true), '') = '1'
     OR v_att_kind = 'wallet_transfer' THEN
    RETURN NEW;
  END IF;

  SELECT coalesce(kind, 'dm'), coalesce(is_global_square, false), nullif(btrim(title), ''), nullif(avatar_url, '')
    INTO v_conv_kind, v_is_square, v_group_title, v_group_avatar_url
    FROM public.conversations
   WHERE id = NEW.conversation_id;

  SELECT
    coalesce(nullif(display_name, ''), handle, 'Someone'),
    coalesce(handle, ''),
    nullif(avatar_url, ''),
    (coalesce(account_tier, '') LIKE 'org_%' AND coalesce(avatar_shape, 'circle') = 'square')
    INTO v_sender_name, v_sender_handle, v_sender_avatar_url, v_sender_is_square
    FROM public.profiles
   WHERE id = NEW.sender_id;

  IF v_is_sticker THEN
    v_sticker_url := COALESCE(NULLIF(btrim(coalesce(NEW.media_url, '')), ''), NULLIF(btrim(coalesce(NEW.attachment ->> 'media_url', '')), ''));
  END IF;
  v_msg_media_url := COALESCE(v_sticker_url, NULLIF(btrim(coalesce(NEW.media_url, '')), ''));
  v_msg_media_type := COALESCE(NULLIF(v_media_type_lower, ''), CASE WHEN v_is_sticker THEN 'sticker' ELSE NULL END);
  v_emoji_meta := private.extract_first_custom_emoji_meta(v_raw_trim);

  IF v_raw_trim ~ '^\[KRUZ_GAME:[0-9a-fA-F-]+:[a-z0-9_]+\]$' THEN
    v_game_type := lower(split_part(btrim(v_raw_trim, '[]'), ':', 3));
    v_body := CASE v_game_type
      WHEN 'chess' THEN 'Challenged you to a 3D Chess match'
      WHEN 'checkers' THEN 'Challenged you to Checkers'
      WHEN 'connect4' THEN 'Challenged you to Connect 4'
      WHEN 'tictactoe' THEN 'Challenged you to Tic-Tac-Toe'
      ELSE 'Sent a Campus Game challenge'
    END;
  ELSE
    v_body := left(
      CASE
        WHEN v_is_story THEN 'Replied to your story: ' || left(coalesce(nullif(v_raw_trim, ''), '🔥'), 90)
        WHEN coalesce(NEW.is_voice_note, false) THEN 'Sent a voice note (' || coalesce(nullif(NEW.voice_duration, ''), '0:05') || ')'
        WHEN v_is_sticker THEN 'Sticker'
        WHEN v_media_type_lower = 'gif' THEN 'GIF'
        WHEN v_media_type_lower = 'image' THEN
          CASE WHEN v_raw_trim <> '' THEN 'Photo: ' || left(v_raw_trim, 90) ELSE 'Sent a photo' END
        WHEN v_media_type_lower = 'video' THEN
          CASE WHEN v_raw_trim <> '' THEN 'Video: ' || left(v_raw_trim, 90) ELSE 'Sent a video' END
        WHEN v_att_kind = 'location' THEN 'Shared a location: ' || left(coalesce(nullif(NEW.attachment ->> 'label', ''), 'Pin'), 80)
        WHEN v_att_kind = 'post' THEN 'Shared a post'
        ELSE coalesce(nullif(v_raw_trim, ''), 'Sent a message')
      END,
      120
    );
  END IF;

  IF v_is_square THEN
    IF NEW.reply_to_id IS NOT NULL THEN
      SELECT m.sender_id INTO v_reply_owner
        FROM public.messages m
       WHERE m.id = NEW.reply_to_id
         AND m.conversation_id = NEW.conversation_id
         AND m.unsent_at IS NULL
         AND m.sender_id <> NEW.sender_id;

      IF v_reply_owner IS NOT NULL AND EXISTS (
        SELECT 1 FROM public.conversation_members cm
         WHERE cm.conversation_id = NEW.conversation_id
           AND cm.user_id = v_reply_owner
           AND coalesce(cm.muted, false) = false
           AND (cm.snoozed_until IS NULL OR cm.snoozed_until <= now())
      ) THEN
        PERFORM private.enqueue_kruz_notification(
          v_reply_owner,
          NEW.sender_id,
          'message',
          coalesce(v_group_title, 'The Square'),
          v_sender_name || ' replied: ' || v_body,
          'chat',
          NULL,
          'kruz_messages',
          jsonb_strip_nulls(jsonb_build_object(
            'conversation_id', NEW.conversation_id,
            'conversation_kind', 'group',
            'is_global_square', true,
            'group_title', coalesce(v_group_title, 'The Square'),
            'group_avatar_url', v_group_avatar_url,
            'message_id', NEW.id,
            'sender_name', v_sender_name,
            'sender_handle', nullif(v_sender_handle, ''),
            'sender_avatar_url', v_sender_avatar_url,
            'media_type', v_msg_media_type,
            'media_url', v_msg_media_url,
            'sticker_url', v_sticker_url
          )) || v_emoji_meta
        );
      END IF;
    END IF;
    RETURN NEW;
  END IF;

  SELECT coalesce(jsonb_agg(sub.item ORDER BY sub.item_created_at ASC), '[]'::jsonb)
    INTO v_recent_messages
    FROM (
      SELECT
        m.created_at AS item_created_at,
        jsonb_strip_nulls(jsonb_build_object(
          'id', m.id,
          'sender_id', m.sender_id,
          'sender_name', coalesce(nullif(pr.display_name, ''), pr.handle, 'Someone'),
          'sender_handle', coalesce(pr.handle, ''),
          'media_type', COALESCE(NULLIF(lower(coalesce(m.media_type, '')), ''), CASE WHEN lower(coalesce(m.attachment ->> 'kind', '')) = 'sticker' THEN 'sticker' ELSE NULL END),
          'media_url', COALESCE(NULLIF(btrim(coalesce(m.media_url, '')), ''), CASE WHEN lower(coalesce(m.attachment ->> 'kind', '')) = 'sticker' THEN NULLIF(btrim(coalesce(m.attachment ->> 'media_url', '')), '') ELSE NULL END),
          'custom_emoji_url', (private.extract_first_custom_emoji_meta(m.body) ->> 'custom_emoji_url'),
          'body', left(
            CASE
              WHEN btrim(coalesce(m.body, '')) ~ '^\[KRUZ_GAME:[0-9a-fA-F-]+:[a-z0-9_]+\]$' THEN
                CASE lower(split_part(btrim(btrim(coalesce(m.body, '')), '[]'), ':', 3))
                  WHEN 'chess' THEN 'Challenged you to a 3D Chess match'
                  WHEN 'checkers' THEN 'Challenged you to Checkers'
                  WHEN 'connect4' THEN 'Challenged you to Connect 4'
                  WHEN 'tictactoe' THEN 'Challenged you to Tic-Tac-Toe'
                  ELSE 'Sent a Campus Game challenge'
                END
              WHEN m.story_reply IS NOT NULL THEN 'Replied to your story: ' || left(coalesce(nullif(btrim(m.body), ''), '🔥'), 90)
              WHEN coalesce(m.is_voice_note, false) THEN 'Sent a voice note (' || coalesce(nullif(m.voice_duration, ''), '0:05') || ')'
              WHEN lower(coalesce(m.media_type, '')) = 'sticker' OR lower(coalesce(m.attachment ->> 'kind', '')) = 'sticker' THEN 'Sticker'
              WHEN lower(coalesce(m.media_type, '')) = 'gif' THEN 'GIF'
              WHEN lower(coalesce(m.media_type, '')) = 'image' THEN
                CASE WHEN btrim(coalesce(m.body, '')) <> '' THEN 'Photo: ' || left(btrim(m.body), 90) ELSE 'Sent a photo' END
              WHEN lower(coalesce(m.media_type, '')) = 'video' THEN
                CASE WHEN btrim(coalesce(m.body, '')) <> '' THEN 'Video: ' || left(btrim(m.body), 90) ELSE 'Sent a video' END
              WHEN lower(coalesce(m.attachment ->> 'kind', '')) = 'location' THEN 'Shared a location: ' || left(coalesce(nullif(m.attachment ->> 'label', ''), 'Pin'), 80)
              WHEN lower(coalesce(m.attachment ->> 'kind', '')) = 'post' THEN 'Shared a post'
              ELSE coalesce(nullif(btrim(m.body), ''), 'Sent a message')
            END,
            120
          ),
          'created_at', m.created_at
        )) AS item
      FROM public.messages m
      LEFT JOIN public.profiles pr ON pr.id = m.sender_id
      WHERE m.conversation_id = NEW.conversation_id
        AND m.unsent_at IS NULL
      ORDER BY m.created_at DESC
      LIMIT 3
    ) sub;

  IF v_conv_kind = 'group' THEN
    v_title := coalesce(v_group_title, 'Group Chat');
    v_notif_body := v_sender_name || ': ' || v_body;
  ELSE
    v_title := v_sender_name;
    v_notif_body := v_body;
  END IF;

  v_extra := jsonb_strip_nulls(jsonb_build_object(
    'conversation_id', NEW.conversation_id,
    'conversation_kind', v_conv_kind,
    'group_title', v_group_title,
    'group_avatar_url', v_group_avatar_url,
    'message_id', NEW.id,
    'sender_name', v_sender_name,
    'sender_handle', nullif(v_sender_handle, ''),
    'sender_avatar_url', v_sender_avatar_url,
    'actor_is_square', v_sender_is_square,
    'is_story_reply', v_is_story,
    'media_type', v_msg_media_type,
    'media_url', v_msg_media_url,
    'sticker_url', v_sticker_url,
    'recent_messages', v_recent_messages
  )) || v_emoji_meta;

  FOR v_member IN
    SELECT cm.user_id, coalesce(cm.request_status, 'accepted') AS req_status
      FROM public.conversation_members cm
     WHERE cm.conversation_id = NEW.conversation_id
       AND cm.user_id <> NEW.sender_id
       AND coalesce(cm.muted, false) = false
       AND coalesce(cm.request_status, 'accepted') NOT IN ('declined', 'blocked')
       AND (cm.snoozed_until IS NULL OR cm.snoozed_until <= now())
  LOOP
    IF v_member.req_status = 'pending' THEN
      SELECT count(*)::int INTO v_msg_count
        FROM public.messages m
       WHERE m.conversation_id = NEW.conversation_id
         AND m.unsent_at IS NULL;
      IF v_msg_count <= 1 THEN
        PERFORM private.enqueue_kruz_notification(
          v_member.user_id,
          NEW.sender_id,
          'message',
          v_sender_name || ' sent a message request',
          'Review in Requests before replying.',
          'chat',
          NULL,
          'kruz_messages',
          v_extra || jsonb_build_object('is_message_request', true)
        );
      END IF;
    ELSE
      PERFORM private.enqueue_kruz_notification(
        v_member.user_id,
        NEW.sender_id,
        'message',
        v_title,
        v_notif_body,
        'chat',
        NULL,
        'kruz_messages',
        v_extra
      );
    END IF;
  END LOOP;

  RETURN NEW;
END;
$function$;

CREATE OR REPLACE FUNCTION private.trg_notify_new_post()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_is_anon boolean := coalesce(NEW.anonymous_mask, false);
  v_actor_id uuid;
  v_actor_name text;
  v_actor_handle text;
  v_actor_avatar_url text;
  v_quoted_author uuid;
  v_sub record;
  v_mention record;
  v_comm record;
  v_comm_name text;
  v_comm_icon_url text;
  v_is_live boolean := coalesce(NEW.is_live_pk, false) OR NEW.space_id IS NOT NULL;
  v_tab text := CASE WHEN NEW.kind = 'squad' THEN 'squads' WHEN NEW.kind = 'reel' THEN 'reels' ELSE 'pulse' END;
  v_notified uuid[] := ARRAY[NEW.author_id];
  v_media_meta jsonb := '{}'::jsonb;
  v_emoji_meta jsonb := '{}'::jsonb;
  v_fallback_post_body text;
  v_base_extra jsonb;
  v_comm_extra jsonb;
BEGIN
  IF v_is_anon THEN
    v_actor_id := NULL;
    v_actor_name := 'Anonymous';
    v_actor_handle := NULL;
    v_actor_avatar_url := NULL;
  ELSE
    v_actor_id := NEW.author_id;
    SELECT coalesce(nullif(display_name, ''), handle, 'Someone'), nullif(handle, ''), nullif(avatar_url, '')
      INTO v_actor_name, v_actor_handle, v_actor_avatar_url
      FROM public.profiles
     WHERE id = NEW.author_id;
  END IF;

  v_media_meta := private.extract_post_media_meta(NEW.media_json);
  v_emoji_meta := private.extract_first_custom_emoji_meta(coalesce(NEW.title, '') || ' ' || coalesce(NEW.body, ''));
  v_fallback_post_body := left(
    COALESCE(
      NULLIF(btrim(coalesce(NEW.title, '')), ''),
      NULLIF(btrim(coalesce(NEW.body, '')), ''),
      CASE
        WHEN v_media_meta ? 'post_media_url' THEN
          CASE
            WHEN coalesce((v_media_meta ->> 'post_media_is_video')::boolean, false) THEN 'Shared a video'
            WHEN coalesce((v_media_meta ->> 'post_media_count')::int, 1) > 1 THEN 'Shared ' || (v_media_meta ->> 'post_media_count') || ' photos'
            ELSE 'Shared a photo'
          END
        ELSE ''
      END
    ),
    110
  );

  v_base_extra := jsonb_strip_nulls(jsonb_build_object(
    'post_kind', NEW.kind,
    'community_slug', NULLIF(NEW.community_slug, ''),
    'actor_name', v_actor_name,
    'actor_is_square', CASE WHEN v_is_anon THEN false ELSE NULL END
  )) || v_media_meta || v_emoji_meta;

  IF NEW.quoted_post_id IS NOT NULL THEN
    SELECT author_id INTO v_quoted_author FROM public.posts WHERE id = NEW.quoted_post_id;
    IF v_quoted_author IS NOT NULL AND v_quoted_author <> NEW.author_id
       AND NOT EXISTS (
         SELECT 1 FROM public.user_blocks ub
          WHERE (ub.blocker_id = NEW.author_id AND ub.blocked_id = v_quoted_author)
             OR (ub.blocker_id = v_quoted_author AND ub.blocked_id = NEW.author_id)
       ) THEN
      PERFORM private.enqueue_kruz_notification(
        v_quoted_author,
        v_actor_id,
        'quote',
        v_actor_name || ' quoted your post',
        v_fallback_post_body,
        v_tab,
        NEW.id,
        'kruz_social',
        v_base_extra
      );
      v_notified := array_append(v_notified, v_quoted_author);
    END IF;
  END IF;

  FOR v_mention IN
    SELECT DISTINCT pr.id AS uid
      FROM regexp_matches(coalesce(NEW.body, '') || ' ' || coalesce(NEW.title, ''), '@([A-Za-z0-9_]{2,32})', 'g') m
      JOIN public.profiles pr ON lower(pr.handle) = lower(m[1])
     WHERE NOT (pr.id = ANY(v_notified))
       AND NOT EXISTS (
         SELECT 1 FROM public.user_blocks ub
          WHERE (ub.blocker_id = NEW.author_id AND ub.blocked_id = pr.id)
             OR (ub.blocker_id = pr.id AND ub.blocked_id = NEW.author_id)
       )
     LIMIT 25
  LOOP
    PERFORM private.enqueue_kruz_notification(
      v_mention.uid,
      v_actor_id,
      'mention',
      v_actor_name || ' mentioned you',
      v_fallback_post_body,
      v_tab,
      NEW.id,
      'kruz_social',
      v_base_extra
    );
    v_notified := array_append(v_notified, v_mention.uid);
  END LOOP;

  IF NOT v_is_anon THEN
    FOR v_sub IN
      SELECT s.subscriber_id
        FROM public.post_notification_subscriptions s
       WHERE s.author_id = NEW.author_id
         AND NOT (s.subscriber_id = ANY(v_notified))
         AND NOT EXISTS (
           SELECT 1 FROM public.user_blocks ub
            WHERE (ub.blocker_id = NEW.author_id AND ub.blocked_id = s.subscriber_id)
               OR (ub.blocker_id = s.subscriber_id AND ub.blocked_id = NEW.author_id)
         )
         AND (
           (v_is_live AND s.mode IN ('all_posts', 'all_posts_and_replies', 'live_only'))
           OR (NOT v_is_live AND s.mode IN ('all_posts', 'all_posts_and_replies'))
         )
    LOOP
      PERFORM private.enqueue_kruz_notification(
        v_sub.subscriber_id,
        v_actor_id,
        CASE WHEN v_is_live THEN 'live' ELSE 'post' END,
        CASE WHEN v_is_live THEN v_actor_name || ' is live now' ELSE 'New post from ' || v_actor_name END,
        v_fallback_post_body,
        v_tab,
        NEW.id,
        'kruz_social',
        v_base_extra
      );
      v_notified := array_append(v_notified, v_sub.subscriber_id);
    END LOOP;
  END IF;

  IF NULLIF(btrim(coalesce(NEW.community_slug, '')), '') IS NOT NULL THEN
    SELECT coalesce(nullif(name, ''), NEW.community_slug), nullif(icon_url, '')
      INTO v_comm_name, v_comm_icon_url
      FROM public.communities
     WHERE lower(slug) = lower(NEW.community_slug)
     LIMIT 1;

    v_comm_name := coalesce(v_comm_name, NEW.community_slug);
    v_comm_extra := jsonb_strip_nulls(jsonb_build_object(
      'community_slug', NEW.community_slug,
      'community_name', v_comm_name,
      'community_icon_url', v_comm_icon_url,
      'post_kind', NEW.kind,
      'actor_name', v_actor_name,
      'actor_is_square', CASE WHEN v_is_anon THEN false ELSE NULL END
    )) || v_media_meta || v_emoji_meta;

    FOR v_comm IN
      SELECT cm.user_id
        FROM public.community_members cm
       WHERE lower(cm.community_slug) = lower(NEW.community_slug)
         AND cm.user_id <> NEW.author_id
         AND NOT (cm.user_id = ANY(v_notified))
         AND NOT EXISTS (
           SELECT 1 FROM public.user_blocks ub
            WHERE (ub.blocker_id = NEW.author_id AND ub.blocked_id = cm.user_id)
               OR (ub.blocker_id = cm.user_id AND ub.blocked_id = NEW.author_id)
         )
       LIMIT 250
    LOOP
      PERFORM private.enqueue_kruz_notification(
        v_comm.user_id,
        v_actor_id,
        'community_post',
        'New post in ' || v_comm_name,
        v_actor_name || ': ' || left(coalesce(nullif(v_fallback_post_body, ''), 'Shared a post'), 100),
        'squads',
        NEW.id,
        'kruz_social',
        v_comm_extra
      );
      v_notified := array_append(v_notified, v_comm.user_id);
    END LOOP;
  END IF;

  RETURN NEW;
END;
$function$;

CREATE OR REPLACE FUNCTION public.dispatch_suggested_post_notifications(p_post_id uuid DEFAULT NULL::uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_post public.posts%ROWTYPE;
  v_is_anon boolean;
  v_actor_id uuid;
  v_actor_name text;
  v_tab text;
  v_media_meta jsonb := '{}'::jsonb;
  v_emoji_meta jsonb := '{}'::jsonb;
  v_body text;
  v_extra jsonb;
  v_rec record;
  v_sent int := 0;
BEGIN
  IF p_post_id IS NOT NULL THEN
    SELECT * INTO v_post
      FROM public.posts
     WHERE id = p_post_id
       AND deleted_at IS NULL
       AND status = 'published';
  ELSE
    SELECT p.* INTO v_post
      FROM public.posts p
     WHERE p.deleted_at IS NULL
       AND p.status = 'published'
       AND COALESCE(p.published_at, p.created_at) > now() - interval '48 hours'
       AND (p.scheduled_for IS NULL OR p.scheduled_for <= now())
       AND (coalesce(p.likes_count, 0) + coalesce(p.reposts_count, 0) + coalesce(p.upvotes_count, 0)) >= 3
       AND NOT EXISTS (
         SELECT 1 FROM public.communities c
          WHERE lower(c.slug) = lower(p.community_slug)
            AND coalesce(c.is_private, false) = true
       )
     ORDER BY (coalesce(p.likes_count, 0) + coalesce(p.reposts_count, 0) + coalesce(p.upvotes_count, 0)) DESC,
              COALESCE(p.published_at, p.created_at) DESC
     LIMIT 1;
  END IF;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', true, 'sent', 0, 'reason', 'no_eligible_post');
  END IF;

  IF v_post.deleted_at IS NOT NULL
     OR v_post.status <> 'published'
     OR COALESCE(v_post.published_at, v_post.created_at) <= now() - interval '48 hours'
     OR (v_post.scheduled_for IS NOT NULL AND v_post.scheduled_for > now())
     OR EXISTS (
       SELECT 1 FROM public.communities c
        WHERE lower(c.slug) = lower(v_post.community_slug)
          AND coalesce(c.is_private, false) = true
     ) THEN
    RETURN jsonb_build_object('ok', true, 'sent', 0, 'post_id', v_post.id, 'reason', 'post_not_eligible');
  END IF;

  v_is_anon := coalesce(v_post.anonymous_mask, false);
  IF v_is_anon THEN
    v_actor_id := NULL;
    v_actor_name := 'Anonymous';
  ELSE
    v_actor_id := v_post.author_id;
    SELECT coalesce(nullif(display_name, ''), handle, 'Someone')
      INTO v_actor_name
      FROM public.profiles
     WHERE id = v_post.author_id;
    v_actor_name := coalesce(v_actor_name, 'Someone');
  END IF;

  v_tab := CASE
    WHEN v_post.kind = 'squad' THEN 'squads'
    WHEN v_post.kind = 'reel' THEN 'reels'
    ELSE 'pulse'
  END;

  v_media_meta := private.extract_post_media_meta(v_post.media_json);
  v_emoji_meta := private.extract_first_custom_emoji_meta(coalesce(v_post.title, '') || ' ' || coalesce(v_post.body, ''));
  v_body := left(coalesce(nullif(v_post.title, ''), nullif(v_post.body, ''), 'Trending on Kruz'), 110);

  v_extra := jsonb_strip_nulls(jsonb_build_object(
    'post_kind', v_post.kind,
    'suggested', true,
    'actor_name', v_actor_name,
    'actor_is_square', CASE WHEN v_is_anon THEN false ELSE NULL END
  )) || v_media_meta || v_emoji_meta;

  FOR v_rec IN
    SELECT pr.id AS uid
      FROM public.profiles pr
     WHERE pr.id <> v_post.author_id
       AND coalesce(pr.is_banned, false) = false
       AND NOT EXISTS (
         SELECT 1 FROM public.user_blocks ub
          WHERE (ub.blocker_id = v_post.author_id AND ub.blocked_id = pr.id)
             OR (ub.blocker_id = pr.id AND ub.blocked_id = v_post.author_id)
       )
       AND NOT EXISTS (
         SELECT 1 FROM public.notifications n
          WHERE n.user_id = pr.id
            AND n.kind = 'suggested_post'
            AND n.created_at > now() - interval '12 hours'
       )
       AND NOT EXISTS (
         SELECT 1 FROM public.notifications n
          WHERE n.user_id = pr.id
            AND n.target_post_id = v_post.id
       )
     ORDER BY (pr.campus = v_post.campus OR v_post.campus = 'ALL') DESC,
              pr.last_seen_at DESC
     LIMIT 50
  LOOP
    PERFORM private.enqueue_kruz_notification(
      v_rec.uid,
      v_actor_id,
      'suggested_post',
      'Suggested · ' || v_actor_name,
      v_body,
      v_tab,
      v_post.id,
      'kruz_social',
      v_extra
    );
    v_sent := v_sent + 1;
  END LOOP;

  RETURN jsonb_build_object('ok', true, 'post_id', v_post.id, 'sent', v_sent);
END;
$function$;

CREATE OR REPLACE FUNCTION private.trg_notify_comment()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_is_anon boolean := coalesce(NEW.anonymous_mask, false);
  v_post_author uuid;
  v_parent_author uuid;
  v_post_kind text;
  v_post_media jsonb;
  v_actor_id uuid;
  v_actor_name text;
  v_actor_handle text;
  v_actor_avatar_url text;
  v_sub record;
  v_mention record;
  v_tab text;
  v_media_meta jsonb := '{}'::jsonb;
  v_emoji_meta jsonb := '{}'::jsonb;
  v_extra jsonb;
  v_notified uuid[] := ARRAY[NEW.author_id];
BEGIN
  SELECT author_id, kind, media_json
    INTO v_post_author, v_post_kind, v_post_media
    FROM public.posts
   WHERE id = NEW.post_id;

  v_tab := CASE WHEN v_post_kind = 'squad' THEN 'squads' WHEN v_post_kind = 'reel' THEN 'reels' ELSE 'pulse' END;
  v_media_meta := private.extract_post_media_meta(v_post_media);
  v_emoji_meta := private.extract_first_custom_emoji_meta(NEW.body);

  IF v_is_anon THEN
    v_actor_id := NULL;
    v_actor_name := 'Anonymous';
    v_actor_handle := NULL;
    v_actor_avatar_url := NULL;

    v_extra := jsonb_strip_nulls(jsonb_build_object(
      'comment_id', NEW.id,
      'parent_comment_id', NEW.parent_comment_id,
      'post_id', NEW.post_id,
      'post_kind', v_post_kind,
      'actor_name', 'Anonymous',
      'actor_is_square', false
    )) || v_media_meta || v_emoji_meta;
  ELSE
    v_actor_id := NEW.author_id;
    SELECT coalesce(nullif(display_name, ''), handle, 'Someone'), nullif(handle, ''), nullif(avatar_url, '')
      INTO v_actor_name, v_actor_handle, v_actor_avatar_url
      FROM public.profiles
     WHERE id = NEW.author_id;

    v_extra := jsonb_strip_nulls(jsonb_build_object(
      'comment_id', NEW.id,
      'parent_comment_id', NEW.parent_comment_id,
      'post_id', NEW.post_id,
      'post_kind', v_post_kind,
      'actor_handle', v_actor_handle,
      'actor_avatar_url', v_actor_avatar_url
    )) || v_media_meta || v_emoji_meta;
  END IF;

  IF NEW.parent_comment_id IS NOT NULL THEN
    SELECT author_id INTO v_parent_author FROM public.post_comments WHERE id = NEW.parent_comment_id;
    IF v_parent_author IS NOT NULL AND NOT (v_parent_author = ANY(v_notified))
       AND NOT EXISTS (
         SELECT 1 FROM public.user_blocks ub
          WHERE (ub.blocker_id = NEW.author_id AND ub.blocked_id = v_parent_author)
             OR (ub.blocker_id = v_parent_author AND ub.blocked_id = NEW.author_id)
       ) THEN
      PERFORM private.enqueue_kruz_notification(
        v_parent_author,
        v_actor_id,
        'comment_reply',
        v_actor_name || ' replied to your comment',
        left(coalesce(NEW.body, ''), 110),
        v_tab,
        NEW.post_id,
        'kruz_social',
        v_extra
      );
      v_notified := array_append(v_notified, v_parent_author);
    END IF;
  END IF;

  IF v_post_author IS NOT NULL AND NOT (v_post_author = ANY(v_notified))
     AND NOT EXISTS (
       SELECT 1 FROM public.user_blocks ub
        WHERE (ub.blocker_id = NEW.author_id AND ub.blocked_id = v_post_author)
           OR (ub.blocker_id = v_post_author AND ub.blocked_id = NEW.author_id)
     ) THEN
    PERFORM private.enqueue_kruz_notification(
      v_post_author,
      v_actor_id,
      CASE WHEN v_post_kind = 'pulse' THEN 'reply' ELSE 'comment' END,
      v_actor_name || CASE WHEN v_post_kind = 'pulse' THEN ' replied to your post' ELSE ' commented on your post' END,
      left(coalesce(NEW.body, ''), 110),
      v_tab,
      NEW.post_id,
      'kruz_social',
      v_extra
    );
    v_notified := array_append(v_notified, v_post_author);
  END IF;

  FOR v_mention IN
    SELECT DISTINCT pr.id AS uid
      FROM regexp_matches(coalesce(NEW.body, ''), '@([A-Za-z0-9_]{2,32})', 'g') m
      JOIN public.profiles pr ON lower(pr.handle) = lower(m[1])
     WHERE NOT (pr.id = ANY(v_notified))
       AND NOT EXISTS (
         SELECT 1 FROM public.user_blocks ub
          WHERE (ub.blocker_id = NEW.author_id AND ub.blocked_id = pr.id)
             OR (ub.blocker_id = pr.id AND ub.blocked_id = NEW.author_id)
       )
     LIMIT 25
  LOOP
    PERFORM private.enqueue_kruz_notification(
      v_mention.uid,
      v_actor_id,
      'mention',
      v_actor_name || ' mentioned you',
      left(coalesce(NEW.body, ''), 110),
      v_tab,
      NEW.post_id,
      'kruz_social',
      v_extra
    );
    v_notified := array_append(v_notified, v_mention.uid);
  END LOOP;

  IF NOT v_is_anon THEN
    FOR v_sub IN
      SELECT s.subscriber_id
        FROM public.post_notification_subscriptions s
       WHERE s.author_id = NEW.author_id
         AND s.mode = 'all_posts_and_replies'
         AND NOT (s.subscriber_id = ANY(v_notified))
         AND NOT EXISTS (
           SELECT 1 FROM public.user_blocks ub
            WHERE (ub.blocker_id = NEW.author_id AND ub.blocked_id = s.subscriber_id)
               OR (ub.blocker_id = s.subscriber_id AND ub.blocked_id = NEW.author_id)
         )
       LIMIT 200
    LOOP
      PERFORM private.enqueue_kruz_notification(
        v_sub.subscriber_id,
        v_actor_id,
        'reply',
        v_actor_name || ' replied',
        left(coalesce(NEW.body, ''), 110),
        v_tab,
        NEW.post_id,
        'kruz_social',
        v_extra
      );
    END LOOP;
  END IF;

  RETURN NEW;
END;
$function$;

CREATE OR REPLACE FUNCTION private.trg_notify_engagement()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_author_id uuid;
  v_kind text;
  v_post_media jsonb;
  v_tab text;
  v_actor_name text;
  v_snippet text;
  v_clean_note text := NULLIF(btrim(NEW.note), '');
  v_old_note text;
  v_title text;
  v_body text;
  v_media_meta jsonb := '{}'::jsonb;
  v_emoji_meta jsonb := '{}'::jsonb;
BEGIN
  IF NEW.kind NOT IN ('like', 'repost') THEN RETURN NEW; END IF;

  IF TG_OP = 'UPDATE' THEN
    v_old_note := NULLIF(btrim(OLD.note), '');
    IF NEW.kind <> 'repost' OR v_clean_note IS NOT DISTINCT FROM v_old_note OR v_clean_note IS NULL THEN
      RETURN NEW;
    END IF;
  END IF;

  SELECT author_id, kind, left(coalesce(nullif(body, ''), title, ''), 90), media_json
    INTO v_author_id, v_kind, v_snippet, v_post_media
    FROM public.posts
   WHERE id = NEW.post_id;

  IF v_author_id IS NULL OR v_author_id = NEW.user_id THEN RETURN NEW; END IF;

  v_tab := CASE
    WHEN v_kind = 'squad' THEN 'squads'
    WHEN v_kind = 'reel' THEN 'reels'
    ELSE 'pulse'
  END;

  SELECT coalesce(nullif(display_name, ''), handle, 'Someone')
    INTO v_actor_name
    FROM public.profiles
   WHERE id = NEW.user_id;

  IF NEW.kind = 'like' THEN
    v_title := v_actor_name || ' liked your post';
    v_body := coalesce(v_snippet, '');
  ELSIF v_kind = 'reel' THEN
    IF v_clean_note IS NULL THEN
      v_title := v_actor_name || ' reposted this video';
      v_body := coalesce(v_snippet, '');
    ELSE
      v_title := v_actor_name || ' reposted this video and said ' || left(v_clean_note, 120);
      v_body := left(v_clean_note, 120);
    END IF;
  ELSE
    v_title := v_actor_name || ' reposted your post';
    v_body := coalesce(left(v_clean_note, 120), v_snippet, '');
  END IF;

  v_media_meta := private.extract_post_media_meta(v_post_media);
  v_emoji_meta := private.extract_first_custom_emoji_meta(v_body);

  PERFORM private.enqueue_kruz_notification(
    v_author_id,
    NEW.user_id,
    NEW.kind,
    v_title,
    v_body,
    v_tab,
    NEW.post_id,
    'kruz_social',
    jsonb_strip_nulls(jsonb_build_object(
      'post_kind', v_kind,
      'repost_note', CASE WHEN NEW.kind = 'repost' THEN v_clean_note ELSE NULL END
    )) || v_media_meta || v_emoji_meta
  );
  RETURN NEW;
END;
$function$;

-- Idempotent Backfill 1: Attach post_media_url/count/is_video to existing post-linked notifications
UPDATE public.notifications n
   SET metadata = coalesce(n.metadata, '{}'::jsonb) || private.extract_post_media_meta(p.media_json)
  FROM public.posts p
 WHERE n.target_post_id = p.id
   AND NOT (coalesce(n.metadata, '{}'::jsonb) ? 'post_media_url')
   AND p.media_json IS NOT NULL
   AND jsonb_typeof(p.media_json) = 'array'
   AND jsonb_array_length(p.media_json) > 0;

-- Idempotent Backfill 2: Replace "Sent a message" on existing sticker notifications with actual sticker metadata
UPDATE public.notifications n
   SET body = 'Sticker',
       metadata = coalesce(n.metadata, '{}'::jsonb) || jsonb_strip_nulls(jsonb_build_object(
         'media_type', 'sticker',
         'media_url', COALESCE(NULLIF(btrim(coalesce(m.media_url, '')), ''), NULLIF(btrim(coalesce(m.attachment ->> 'media_url', '')), '')),
         'sticker_url', COALESCE(NULLIF(btrim(coalesce(m.media_url, '')), ''), NULLIF(btrim(coalesce(m.attachment ->> 'media_url', '')), ''))
       ))
  FROM public.messages m
 WHERE n.kind = 'message'
   AND (n.metadata ->> 'message_id') ~ '^[0-9a-fA-F-]{36}$'
   AND m.id = (n.metadata ->> 'message_id')::uuid
   AND (lower(coalesce(m.media_type, '')) = 'sticker' OR lower(coalesce(m.attachment ->> 'kind', '')) = 'sticker')
   AND (n.body = 'Sent a message' OR NOT (coalesce(n.metadata, '{}'::jsonb) ? 'sticker_url'));

-- Idempotent Backfill 3: Populate custom_emoji_url metadata on existing notifications referencing custom emojis
UPDATE public.notifications n
   SET metadata = coalesce(n.metadata, '{}'::jsonb) || private.extract_first_custom_emoji_meta(n.body)
 WHERE n.body ~ '<a?:[a-zA-Z0-9_]{2,32}:[0-9a-fA-F-]{36}>'
   AND NOT (coalesce(n.metadata, '{}'::jsonb) ? 'custom_emoji_url');
