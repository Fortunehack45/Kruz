-- v71: Include recipient_user_id and recipient_handle in push_outbox payloads
-- so multi-account devices auto-switch to the target account and route directly
-- to the intended screen/comment/chat/call on notification tap or inline action.

CREATE OR REPLACE FUNCTION private.enqueue_call_dismiss_push(
  p_user_id uuid,
  p_call_id uuid,
  p_status text,
  p_call_type text DEFAULT 'voice'::text,
  p_call_mode text DEFAULT 'direct'::text
)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_recipient_handle text;
BEGIN
  IF p_user_id IS NULL OR p_call_id IS NULL THEN
    RETURN;
  END IF;

  SELECT nullif(handle, '')
    INTO v_recipient_handle
    FROM public.profiles
   WHERE id = p_user_id;

  INSERT INTO public.push_outbox (user_id, kind, title, body, channel, data_json)
  VALUES (
    p_user_id,
    'call',
    '',
    '',
    'kruz_calls_v2',
    jsonb_strip_nulls(jsonb_build_object(
      'kind', 'call',
      'call_id', p_call_id,
      'status', p_status,
      'silent', 'true',
      'call_type', coalesce(nullif(p_call_type, ''), 'voice'),
      'call_mode', coalesce(nullif(p_call_mode, ''), 'direct'),
      'recipient_user_id', p_user_id,
      'recipient_handle', v_recipient_handle
    ))
  );
END;
$function$;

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
  v_np public.notification_preferences%ROWTYPE;
  v_has_np boolean := false;
  v_kind text := lower(coalesce(p_kind, ''));
  v_pref_key text;
  v_pref_allowed boolean := true;
  v_push_enabled boolean := true;
  v_conv_id uuid;
  v_comm_slug text;
  v_comm_name text;
  v_comm_icon_url text;
  v_post_kind text;
  v_recipient_handle text;
  v_actor_name text;
  v_actor_handle text;
  v_actor_avatar_url text;
  v_actor_is_square boolean := false;
  v_comment_id uuid;
  v_notif_id uuid;
  v_extra jsonb := coalesce(p_extra, '{}'::jsonb);
  v_base jsonb;
  v_out_channel text;
BEGIN
  IF p_user_id IS NULL THEN RETURN; END IF;
  IF p_actor_id IS NOT NULL AND p_actor_id = p_user_id THEN RETURN; END IF;

  SELECT coalesce(notification_preferences, '{}'::jsonb), nullif(handle, '')
    INTO v_prefs, v_recipient_handle
    FROM public.profiles
   WHERE id = p_user_id;

  v_prefs := coalesce(v_prefs, '{}'::jsonb);

  SELECT *
    INTO v_np
    FROM public.notification_preferences
   WHERE user_id = p_user_id;
  v_has_np := FOUND;

  v_pref_key := CASE v_kind
    WHEN 'post' THEN 'posts'
    WHEN 'suggested_post' THEN 'suggested_posts'
    WHEN 'suggested' THEN 'suggested_posts'
    WHEN 'community_post' THEN 'community_posts'
    WHEN 'profile_visit' THEN 'profile_visits'
    WHEN 'mention' THEN 'mentions_replies'
    WHEN 'reply' THEN 'mentions_replies'
    WHEN 'comment' THEN 'mentions_replies'
    WHEN 'comment_reply' THEN 'mentions_replies'
    WHEN 'like' THEN 'likes_reposts'
    WHEN 'repost' THEN 'likes_reposts'
    WHEN 'quote' THEN 'likes_reposts'
    WHEN 'story_like' THEN 'likes_reposts'
    WHEN 'comment_like' THEN 'likes_reposts'
    WHEN 'follow' THEN 'new_followers'
    WHEN 'message' THEN 'direct_messages'
    WHEN 'message_reaction' THEN 'direct_messages'
    WHEN 'pinned_message' THEN 'direct_messages'
    WHEN 'group_join' THEN 'direct_messages'
    WHEN 'vibe' THEN 'vibe_calls'
    WHEN 'call' THEN 'vibe_calls'
    WHEN 'live' THEN 'live_spaces'
    WHEN 'space' THEN 'live_spaces'
    WHEN 'campus' THEN 'campus_highlights'
    WHEN 'community_join' THEN 'campus_highlights'
    WHEN 'tip' THEN 'wallet_monetization'
    WHEN 'transfer' THEN 'wallet_monetization'
    WHEN 'subscribe' THEN 'wallet_monetization'
    WHEN 'withdrawal' THEN 'wallet_monetization'
    WHEN 'market_trade' THEN 'wallet_monetization'
    WHEN 'kz_reward' THEN 'wallet_monetization'
    WHEN 'verification' THEN 'account_alerts'
    WHEN 'affiliate' THEN 'account_alerts'
    WHEN 'account' THEN 'account_alerts'
    WHEN 'achievement' THEN 'account_alerts'
    ELSE NULL
  END;

  IF v_pref_key IS NOT NULL THEN
    IF v_pref_key = 'posts' THEN
      IF v_prefs ? 'posts' THEN
        v_pref_allowed := coalesce((v_prefs ->> 'posts')::boolean, true);
      ELSE
        v_pref_allowed := coalesce((v_prefs ->> 'campus_highlights')::boolean, true);
      END IF;
    ELSIF v_pref_key = 'community_posts' THEN
      IF v_prefs ? 'community_posts' THEN
        v_pref_allowed := coalesce((v_prefs ->> 'community_posts')::boolean, true);
      ELSE
        v_pref_allowed := coalesce((v_prefs ->> 'campus_highlights')::boolean, true);
      END IF;
    ELSE
      v_pref_allowed := coalesce((v_prefs ->> v_pref_key)::boolean, true);
    END IF;

    IF NOT v_pref_allowed THEN
      RETURN;
    END IF;
  END IF;

  IF v_has_np THEN
    IF v_kind = 'post' AND coalesce(v_np.posts, true) = false THEN RETURN;
    ELSIF v_kind IN ('suggested_post', 'suggested') AND (coalesce(v_np.suggested_posts, true) = false OR coalesce(v_np.suggested, true) = false) THEN RETURN;
    ELSIF v_kind = 'community_post' AND coalesce(v_np.community_posts, true) = false THEN RETURN;
    ELSIF v_kind = 'profile_visit' AND coalesce(v_np.profile_visits, true) = false THEN RETURN;
    ELSIF v_kind IN ('mention', 'reply', 'comment', 'comment_reply') AND (
      coalesce(v_np.mentions_replies, true) = false
      OR (v_kind IN ('reply', 'comment_reply') AND coalesce(v_np.replies, true) = false)
      OR (v_kind = 'comment' AND coalesce(v_np.comments, true) = false)
    ) THEN RETURN;
    ELSIF v_kind IN ('like', 'repost', 'quote', 'story_like', 'comment_like') AND (
      coalesce(v_np.likes_reposts, true) = false
      OR (v_kind IN ('like', 'story_like', 'comment_like') AND coalesce(v_np.likes, true) = false)
      OR (v_kind = 'repost' AND coalesce(v_np.reposts, true) = false)
      OR (v_kind = 'quote' AND coalesce(v_np.quotes, true) = false)
    ) THEN RETURN;
    ELSIF v_kind = 'follow' AND coalesce(v_np.new_followers, true) = false THEN RETURN;
    ELSIF v_kind IN ('message', 'message_reaction', 'pinned_message', 'group_join') AND (
      coalesce(v_np.direct_messages, true) = false OR coalesce(v_np.messages, true) = false
    ) THEN RETURN;
    ELSIF v_kind IN ('vibe', 'call') AND (
      coalesce(v_np.vibe_calls, true) = false OR coalesce(v_np.calls, true) = false
    ) THEN RETURN;
    ELSIF v_kind IN ('live', 'space') AND (
      coalesce(v_np.live_spaces, true) = false OR coalesce(v_np.live, true) = false
    ) THEN RETURN;
    ELSIF v_kind IN ('campus', 'community_join') AND coalesce(v_np.campus_highlights, true) = false THEN RETURN;
    ELSIF v_kind IN ('tip', 'transfer', 'subscribe', 'withdrawal', 'market_trade', 'kz_reward') AND coalesce(v_np.wallet_monetization, true) = false THEN RETURN;
    ELSIF v_kind IN ('verification', 'affiliate', 'account') AND (
      coalesce(v_np.account_alerts, true) = false
      OR (v_kind = 'verification' AND coalesce(v_np.verification, true) = false)
      OR (v_kind = 'affiliate' AND coalesce(v_np.affiliate, true) = false)
    ) THEN RETURN;
    END IF;
  END IF;

  v_conv_id := CASE
    WHEN (v_extra ->> 'conversation_id') ~ '^[0-9a-fA-F-]{36}$' THEN (v_extra ->> 'conversation_id')::uuid
    WHEN (v_extra ->> 'target_conversation_id') ~ '^[0-9a-fA-F-]{36}$' THEN (v_extra ->> 'target_conversation_id')::uuid
    ELSE NULL
  END;
  v_comm_slug := coalesce(NULLIF(v_extra ->> 'community_slug', ''), NULLIF(v_extra ->> 'target_community_slug', ''));
  v_comment_id := CASE
    WHEN (v_extra ->> 'comment_id') ~ '^[0-9a-fA-F-]{36}$' THEN (v_extra ->> 'comment_id')::uuid
    ELSE NULL
  END;

  IF p_actor_id IS NOT NULL THEN
    SELECT
      coalesce(nullif(display_name, ''), handle, 'Someone'),
      nullif(handle, ''),
      nullif(avatar_url, ''),
      (coalesce(account_tier, '') LIKE 'org_%' AND coalesce(avatar_shape, 'circle') = 'square')
      INTO v_actor_name, v_actor_handle, v_actor_avatar_url, v_actor_is_square
      FROM public.profiles
     WHERE id = p_actor_id;
  END IF;

  IF p_target_post_id IS NOT NULL THEN
    SELECT kind INTO v_post_kind
      FROM public.posts
     WHERE id = p_target_post_id;
  END IF;

  IF v_comm_slug IS NOT NULL THEN
    SELECT nullif(name, ''), nullif(icon_url, '')
      INTO v_comm_name, v_comm_icon_url
      FROM public.communities
     WHERE lower(slug) = lower(v_comm_slug)
     LIMIT 1;
  END IF;

  v_base := jsonb_strip_nulls(jsonb_build_object(
    'kind', p_kind,
    'target_tab', p_target_tab,
    'target_post_id', p_target_post_id,
    'post_id', p_target_post_id,
    'post_kind', coalesce(NULLIF(v_extra ->> 'post_kind', ''), v_post_kind),
    'comment_id', v_comment_id,
    'target_conversation_id', v_conv_id,
    'conversation_id', v_conv_id,
    'target_community_slug', v_comm_slug,
    'community_slug', v_comm_slug,
    'community_name', coalesce(NULLIF(v_extra ->> 'community_name', ''), v_comm_name),
    'community_icon_url', coalesce(NULLIF(v_extra ->> 'community_icon_url', ''), v_comm_icon_url),
    'actor_id', p_actor_id,
    'actor_name', coalesce(NULLIF(v_extra ->> 'actor_name', ''), v_actor_name),
    'actor_handle', coalesce(NULLIF(v_extra ->> 'actor_handle', ''), v_actor_handle),
    'actor_avatar_url', coalesce(NULLIF(v_extra ->> 'actor_avatar_url', ''), v_actor_avatar_url),
    'actor_is_square', CASE WHEN v_extra ? 'actor_is_square' THEN (v_extra ->> 'actor_is_square')::boolean ELSE v_actor_is_square END
  )) || v_extra;

  INSERT INTO public.notifications (
    user_id, actor_id, kind, title, body, target_tab, target_post_id,
    target_conversation_id, target_community_slug, metadata
  )
  VALUES (
    p_user_id, p_actor_id, p_kind, p_title, p_body, p_target_tab, p_target_post_id,
    v_conv_id, v_comm_slug, v_base
  )
  RETURNING id INTO v_notif_id;

  v_push_enabled := coalesce((v_prefs ->> 'push_enabled')::boolean, true)
    AND (NOT v_has_np OR coalesce(v_np.push_enabled, true));

  IF v_push_enabled THEN
    v_out_channel := CASE
      WHEN coalesce(NULLIF(p_channel, ''), 'kruz_social') = 'kruz_social' THEN 'kruz_social_v2'
      ELSE p_channel
    END;

    INSERT INTO public.push_outbox (user_id, kind, title, body, channel, data_json)
    VALUES (
      p_user_id,
      p_kind,
      p_title,
      p_body,
      v_out_channel,
      jsonb_strip_nulls(jsonb_build_object(
        'notification_id', v_notif_id,
        'recipient_user_id', p_user_id,
        'recipient_handle', v_recipient_handle
      )) || v_base
    );
  END IF;
END;
$function$;
