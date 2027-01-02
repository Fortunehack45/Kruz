-- v107: Game notifications & push, missed call notifications & push, and server-enforced anonymous VibeMatch

-- 1. Update private.enqueue_kruz_notification to support missed_call pref mapping (game passes through when push_enabled=true)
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
  v_prefs jsonb; v_np public.notification_preferences%ROWTYPE; v_has_np boolean := false;
  v_kind text := lower(coalesce(p_kind,'')); v_is_sec boolean := (lower(coalesce(p_kind,'')) = 'login_alert');
  v_pref_key text; v_pref_allowed boolean := true; v_push_enabled boolean := true;
  v_conv_id uuid; v_comm_slug text; v_comm_name text; v_comm_icon_url text; v_post_kind text;
  v_recipient_handle text; v_actor_name text; v_actor_handle text; v_actor_avatar_url text;
  v_actor_is_square boolean := false; v_comment_id uuid; v_notif_id uuid;
  v_extra jsonb := coalesce(p_extra,'{}'::jsonb); v_base jsonb; v_out_channel text;
BEGIN
  IF p_user_id IS NULL THEN RETURN; END IF;
  IF p_actor_id IS NOT NULL AND p_actor_id = p_user_id THEN RETURN; END IF;
  SELECT coalesce(notification_preferences,'{}'::jsonb), nullif(handle,'') INTO v_prefs, v_recipient_handle FROM public.profiles WHERE id = p_user_id;
  v_prefs := coalesce(v_prefs,'{}'::jsonb);
  IF NOT v_is_sec THEN
    SELECT * INTO v_np FROM public.notification_preferences WHERE user_id = p_user_id;
    v_has_np := FOUND;
    v_pref_key := CASE v_kind
      WHEN 'post' THEN 'posts' WHEN 'scheduled_published' THEN 'posts'
      WHEN 'suggested_post' THEN 'suggested_posts' WHEN 'suggested' THEN 'suggested_posts'
      WHEN 'community_post' THEN 'community_posts' WHEN 'profile_visit' THEN 'profile_visits'
      WHEN 'mention' THEN 'mentions_replies' WHEN 'reply' THEN 'mentions_replies' WHEN 'comment' THEN 'mentions_replies' WHEN 'comment_reply' THEN 'mentions_replies'
      WHEN 'like' THEN 'likes_reposts' WHEN 'repost' THEN 'likes_reposts' WHEN 'quote' THEN 'likes_reposts' WHEN 'story_like' THEN 'likes_reposts' WHEN 'comment_like' THEN 'likes_reposts'
      WHEN 'follow' THEN 'new_followers' WHEN 'contact_joined' THEN 'contact_joined'
      WHEN 'message' THEN 'direct_messages' WHEN 'message_reaction' THEN 'direct_messages' WHEN 'pinned_message' THEN 'direct_messages' WHEN 'group_join' THEN 'direct_messages'
      WHEN 'vibe' THEN 'vibe_calls' WHEN 'call' THEN 'vibe_calls' WHEN 'missed_call' THEN 'vibe_calls'
      WHEN 'live' THEN 'live_spaces' WHEN 'space' THEN 'live_spaces'
      WHEN 'campus' THEN 'campus_highlights' WHEN 'community_join' THEN 'campus_highlights'
      WHEN 'tip' THEN 'wallet_monetization' WHEN 'transfer' THEN 'wallet_monetization' WHEN 'subscribe' THEN 'wallet_monetization' WHEN 'withdrawal' THEN 'wallet_monetization' WHEN 'market_trade' THEN 'wallet_monetization' WHEN 'kz_reward' THEN 'wallet_monetization'
      WHEN 'verification' THEN 'account_alerts' WHEN 'affiliate' THEN 'account_alerts' WHEN 'account' THEN 'account_alerts' WHEN 'achievement' THEN 'account_alerts'
      WHEN 'draft_reminder' THEN 'draft_reminders' ELSE NULL END;
    IF v_pref_key IS NOT NULL THEN
      IF v_pref_key IN ('posts','community_posts') THEN v_pref_allowed := coalesce((v_prefs ->> v_pref_key)::boolean, (v_prefs ->> 'campus_highlights')::boolean, true);
      ELSE v_pref_allowed := coalesce((v_prefs ->> v_pref_key)::boolean, true); END IF;
      IF NOT v_pref_allowed THEN RETURN; END IF;
    END IF;
    IF v_has_np THEN
      IF v_kind IN ('post','scheduled_published') AND coalesce(v_np.posts,true)=false THEN RETURN;
      ELSIF v_kind IN ('suggested_post','suggested') AND (coalesce(v_np.suggested_posts,true)=false OR coalesce(v_np.suggested,true)=false) THEN RETURN;
      ELSIF v_kind='community_post' AND coalesce(v_np.community_posts,true)=false THEN RETURN;
      ELSIF v_kind='profile_visit' AND coalesce(v_np.profile_visits,true)=false THEN RETURN;
      ELSIF v_kind IN ('mention','reply','comment','comment_reply') AND (coalesce(v_np.mentions_replies,true)=false OR (v_kind IN ('reply','comment_reply') AND coalesce(v_np.replies,true)=false) OR (v_kind='comment' AND coalesce(v_np.comments,true)=false)) THEN RETURN;
      ELSIF v_kind IN ('like','repost','quote','story_like','comment_like') AND (coalesce(v_np.likes_reposts,true)=false OR (v_kind IN ('like','story_like','comment_like') AND coalesce(v_np.likes,true)=false) OR (v_kind='repost' AND coalesce(v_np.reposts,true)=false) OR (v_kind='quote' AND coalesce(v_np.quotes,true)=false)) THEN RETURN;
      ELSIF v_kind='follow' AND coalesce(v_np.new_followers,true)=false THEN RETURN;
      ELSIF v_kind='contact_joined' AND coalesce(v_np.contact_joined,true)=false THEN RETURN;
      ELSIF v_kind IN ('message','message_reaction','pinned_message','group_join') AND (coalesce(v_np.direct_messages,true)=false OR coalesce(v_np.messages,true)=false) THEN RETURN;
      ELSIF v_kind IN ('vibe','call','missed_call') AND (coalesce(v_np.vibe_calls,true)=false OR coalesce(v_np.calls,true)=false) THEN RETURN;
      ELSIF v_kind IN ('live','space') AND (coalesce(v_np.live_spaces,true)=false OR coalesce(v_np.live,true)=false) THEN RETURN;
      ELSIF v_kind IN ('campus','community_join') AND coalesce(v_np.campus_highlights,true)=false THEN RETURN;
      ELSIF v_kind IN ('tip','transfer','subscribe','withdrawal','market_trade','kz_reward') AND coalesce(v_np.wallet_monetization,true)=false THEN RETURN;
      ELSIF v_kind IN ('verification','affiliate','account') AND (coalesce(v_np.account_alerts,true)=false OR (v_kind='verification' AND coalesce(v_np.verification,true)=false) OR (v_kind='affiliate' AND coalesce(v_np.affiliate,true)=false)) THEN RETURN;
      ELSIF v_kind='draft_reminder' AND coalesce(v_np.draft_reminders,true)=false THEN RETURN;
      END IF;
    END IF;
  END IF;
  v_conv_id := CASE WHEN (v_extra->>'conversation_id') ~ '^[0-9a-fA-F-]{36}$' THEN (v_extra->>'conversation_id')::uuid WHEN (v_extra->>'target_conversation_id') ~ '^[0-9a-fA-F-]{36}$' THEN (v_extra->>'target_conversation_id')::uuid ELSE NULL END;
  v_comm_slug := coalesce(NULLIF(v_extra->>'community_slug',''), NULLIF(v_extra->>'target_community_slug',''));
  v_comment_id := CASE WHEN (v_extra->>'comment_id') ~ '^[0-9a-fA-F-]{36}$' THEN (v_extra->>'comment_id')::uuid ELSE NULL END;
  IF p_actor_id IS NOT NULL THEN
    SELECT coalesce(nullif(display_name,''),handle,'Someone'), nullif(handle,''), nullif(avatar_url,''), (coalesce(account_tier,'') LIKE 'org_%' AND coalesce(avatar_shape,'circle')='square')
      INTO v_actor_name, v_actor_handle, v_actor_avatar_url, v_actor_is_square FROM public.profiles WHERE id = p_actor_id;
  END IF;
  IF p_target_post_id IS NOT NULL THEN SELECT kind INTO v_post_kind FROM public.posts WHERE id = p_target_post_id; END IF;
  IF v_comm_slug IS NOT NULL THEN SELECT nullif(name,''), nullif(icon_url,'') INTO v_comm_name, v_comm_icon_url FROM public.communities WHERE lower(slug)=lower(v_comm_slug) LIMIT 1; END IF;
  v_base := jsonb_strip_nulls(jsonb_build_object('kind',p_kind,'target_tab',p_target_tab,'target_post_id',p_target_post_id,'post_id',p_target_post_id,'post_kind',coalesce(NULLIF(v_extra->>'post_kind',''),v_post_kind),'comment_id',v_comment_id,'target_conversation_id',v_conv_id,'conversation_id',v_conv_id,'target_community_slug',v_comm_slug,'community_slug',v_comm_slug,'community_name',coalesce(NULLIF(v_extra->>'community_name',''),v_comm_name),'community_icon_url',coalesce(NULLIF(v_extra->>'community_icon_url',''),v_comm_icon_url),'actor_id',p_actor_id,'actor_name',coalesce(NULLIF(v_extra->>'actor_name',''),v_actor_name),'actor_handle',coalesce(NULLIF(v_extra->>'actor_handle',''),v_actor_handle),'actor_avatar_url',coalesce(NULLIF(v_extra->>'actor_avatar_url',''),v_actor_avatar_url),'actor_is_square',CASE WHEN v_extra ? 'actor_is_square' THEN (v_extra->>'actor_is_square')::boolean ELSE v_actor_is_square END)) || v_extra;
  INSERT INTO public.notifications (user_id, actor_id, kind, title, body, target_tab, target_post_id, target_conversation_id, target_community_slug, metadata)
  VALUES (p_user_id, p_actor_id, p_kind, p_title, p_body, p_target_tab, p_target_post_id, v_conv_id, v_comm_slug, v_base) RETURNING id INTO v_notif_id;
  v_push_enabled := v_is_sec OR (coalesce((v_prefs->>'push_enabled')::boolean,true) AND (NOT v_has_np OR coalesce(v_np.push_enabled,true)));
  IF v_push_enabled THEN
    v_out_channel := CASE WHEN coalesce(NULLIF(p_channel,''),'kruz_social')='kruz_social' THEN 'kruz_social_v2' ELSE p_channel END;
    INSERT INTO public.push_outbox (user_id, kind, title, body, channel, data_json)
    VALUES (p_user_id, p_kind, p_title, p_body, v_out_channel, jsonb_strip_nulls(jsonb_build_object('notification_id',v_notif_id,'recipient_user_id',p_user_id,'recipient_handle',v_recipient_handle)) || v_base);
  END IF;
END;
$function$;

-- 2. Game label helper
CREATE OR REPLACE FUNCTION private.game_type_label(p_type text)
RETURNS text
LANGUAGE sql
IMMUTABLE
SET search_path TO ''
AS $function$
  SELECT CASE lower(btrim(coalesce(p_type, '')))
    WHEN 'chess' THEN 'Chess'
    WHEN 'checkers' THEN 'Checkers'
    WHEN 'connect4' THEN 'Connect 4'
    WHEN 'tictactoe' THEN 'Tic-Tac-Toe'
    ELSE initcap(coalesce(nullif(btrim(p_type), ''), 'Game'))
  END;
$function$;

-- 3. Game RPCs with in-app + push notifications
CREATE OR REPLACE FUNCTION public.create_game_session(
  p_game_type text,
  p_guest_id uuid DEFAULT NULL::uuid,
  p_conversation_id uuid DEFAULT NULL::uuid,
  p_time_control_sec integer DEFAULT 300,
  p_initial_board jsonb DEFAULT '{}'::jsonb
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_type text := lower(btrim(coalesce(p_game_type, '')));
  v_campus text;
  v_actor_name text;
  v_label text;
  v_tc integer := greatest(0, least(3600, coalesce(p_time_control_sec, 300)));
  v_session public.game_sessions%ROWTYPE;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required.');
  END IF;
  IF v_type NOT IN ('chess', 'tictactoe', 'connect4', 'checkers') THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Unsupported game type.');
  END IF;
  IF p_guest_id IS NOT NULL AND p_guest_id = v_uid THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Challenge another player.');
  END IF;

  SELECT coalesce(campus, 'ALL'), coalesce(nullif(display_name, ''), handle, 'Someone')
    INTO v_campus, v_actor_name
    FROM public.profiles WHERE id = v_uid;
  v_label := private.game_type_label(v_type);

  INSERT INTO public.game_sessions (
    game_type, conversation_id, host_id, guest_id, campus,
    status, board_state, current_turn_user_id,
    time_control_sec, host_time_ms, guest_time_ms
  )
  VALUES (
    v_type,
    p_conversation_id,
    v_uid,
    p_guest_id,
    v_campus,
    'waiting',
    coalesce(p_initial_board, '{}'::jsonb),
    v_uid,
    v_tc,
    CASE WHEN v_tc > 0 THEN v_tc * 1000 ELSE 0 END,
    CASE WHEN v_tc > 0 THEN v_tc * 1000 ELSE 0 END
  )
  RETURNING * INTO v_session;

  IF p_conversation_id IS NOT NULL AND EXISTS (
    SELECT 1 FROM public.conversation_members cm
    WHERE cm.conversation_id = p_conversation_id AND cm.user_id = v_uid
  ) THEN
    INSERT INTO public.messages (conversation_id, sender_id, body, attachment)
    VALUES (
      p_conversation_id,
      v_uid,
      '[KRUZ_GAME:' || v_session.id::text || ':' || v_type || ']',
      jsonb_build_object('kind', 'game_invite', 'session_id', v_session.id, 'game_type', v_type, 'host_id', v_uid)
    );
    UPDATE public.conversations SET updated_at = now() WHERE id = p_conversation_id;
  END IF;

  IF p_guest_id IS NOT NULL THEN
    PERFORM private.enqueue_kruz_notification(
      p_guest_id,
      v_uid,
      'game',
      v_actor_name || ' challenged you to ' || v_label,
      'Tap to accept and play ' || v_label || '.',
      'games',
      NULL,
      'kruz_social_v2',
      jsonb_strip_nulls(jsonb_build_object(
        'session_id', v_session.id,
        'game_session_id', v_session.id,
        'game_type', v_type,
        'game_event', 'invite',
        'conversation_id', p_conversation_id
      ))
    );
  END IF;

  RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_session));
END;
$function$;

CREATE OR REPLACE FUNCTION public.accept_game_session(p_session_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_s public.game_sessions%ROWTYPE;
  v_actor_name text;
  v_label text;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required.');
  END IF;

  SELECT * INTO v_s FROM public.game_sessions WHERE id = p_session_id FOR UPDATE;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Game not found.');
  END IF;
  IF v_s.host_id = v_uid THEN
    RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_s));
  END IF;
  IF v_s.status = 'active' AND v_s.guest_id = v_uid THEN
    RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_s));
  END IF;
  IF v_s.status <> 'waiting' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Game is no longer open.');
  END IF;
  IF v_s.guest_id IS NOT NULL AND v_s.guest_id <> v_uid THEN
    RETURN jsonb_build_object('ok', false, 'error', 'This challenge is for someone else.');
  END IF;

  UPDATE public.game_sessions
  SET guest_id = v_uid,
      status = 'active',
      current_turn_user_id = v_s.host_id,
      turn_started_at = now(),
      updated_at = now()
  WHERE id = p_session_id
  RETURNING * INTO v_s;

  SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name FROM public.profiles WHERE id = v_uid;
  v_label := private.game_type_label(v_s.game_type);
  PERFORM private.enqueue_kruz_notification(
    v_s.host_id,
    v_uid,
    'game',
    v_actor_name || ' joined your ' || v_label || ' match',
    'Game on — it is your turn to move!',
    'games',
    NULL,
    'kruz_social_v2',
    jsonb_build_object(
      'session_id', v_s.id,
      'game_session_id', v_s.id,
      'game_type', v_s.game_type,
      'game_event', 'accepted'
    )
  );

  RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_s));
END;
$function$;

CREATE OR REPLACE FUNCTION public.submit_game_move(
  p_session_id uuid,
  p_move_json jsonb,
  p_next_board jsonb,
  p_next_turn_user_id uuid DEFAULT NULL::uuid,
  p_winner_id uuid DEFAULT NULL::uuid,
  p_result_reason text DEFAULT NULL::text,
  p_is_draw boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_s public.game_sessions%ROWTYPE;
  v_elapsed_ms integer := 0;
  v_host_ms integer;
  v_guest_ms integer;
  v_next_status text := 'active';
  v_move_no integer;
  v_winner uuid := p_winner_id;
  v_reason text := p_result_reason;
  v_draw boolean := coalesce(p_is_draw, false);
  v_opp uuid;
  v_actor_name text;
  v_label text;
  v_title text;
  v_body text;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required.');
  END IF;

  SELECT * INTO v_s FROM public.game_sessions WHERE id = p_session_id FOR UPDATE;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Game not found.');
  END IF;
  IF v_s.status <> 'active' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Game is not active.');
  END IF;
  IF v_s.guest_id IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Waiting for opponent to join.');
  END IF;
  IF v_s.current_turn_user_id <> v_uid THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Not your turn.');
  END IF;

  v_host_ms := v_s.host_time_ms;
  v_guest_ms := v_s.guest_time_ms;
  IF v_s.time_control_sec > 0 AND v_s.turn_started_at IS NOT NULL THEN
    v_elapsed_ms := greatest(0, floor(extract(epoch FROM (now() - v_s.turn_started_at)) * 1000)::integer);
    IF v_uid = v_s.host_id THEN
      v_host_ms := greatest(0, v_s.host_time_ms - v_elapsed_ms);
      IF v_host_ms = 0 AND v_winner IS NULL AND NOT v_draw THEN
        v_winner := v_s.guest_id;
        v_reason := 'timeout';
      END IF;
    ELSE
      v_guest_ms := greatest(0, v_s.guest_time_ms - v_elapsed_ms);
      IF v_guest_ms = 0 AND v_winner IS NULL AND NOT v_draw THEN
        v_winner := v_s.host_id;
        v_reason := 'timeout';
      END IF;
    END IF;
  END IF;

  v_move_no := v_s.move_count + 1;
  INSERT INTO public.game_moves (session_id, move_number, player_id, move_json)
  VALUES (p_session_id, v_move_no, v_uid, coalesce(p_move_json, '{}'::jsonb))
  ON CONFLICT (session_id, move_number)
  DO UPDATE SET player_id = EXCLUDED.player_id, move_json = EXCLUDED.move_json;

  IF v_winner IS NOT NULL OR v_draw THEN
    v_next_status := 'finished';
  END IF;

  UPDATE public.game_sessions
  SET board_state = coalesce(p_next_board, '{}'::jsonb),
      current_turn_user_id = CASE
        WHEN v_next_status = 'finished' THEN NULL
        ELSE coalesce(p_next_turn_user_id, CASE WHEN v_uid = v_s.host_id THEN v_s.guest_id ELSE v_s.host_id END)
      END,
      winner_id = v_winner,
      result_reason = v_reason,
      status = v_next_status,
      move_count = v_move_no,
      host_time_ms = v_host_ms,
      guest_time_ms = v_guest_ms,
      turn_started_at = CASE WHEN v_next_status = 'finished' THEN NULL ELSE now() END,
      draw_offered_by = NULL,
      updated_at = now()
  WHERE id = p_session_id
  RETURNING * INTO v_s;

  v_opp := CASE WHEN v_uid = v_s.host_id THEN v_s.guest_id ELSE v_s.host_id END;
  SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name FROM public.profiles WHERE id = v_uid;
  v_label := private.game_type_label(v_s.game_type);

  IF v_next_status = 'finished' THEN
    PERFORM private.record_game_result(v_s.game_type, v_s.host_id, v_s.guest_id, v_winner, v_draw);
    IF v_opp IS NOT NULL THEN
      IF v_draw THEN
        v_title := 'Draw in ' || v_label;
        v_body := v_actor_name || ' · Match ended in a draw.';
      ELSIF v_winner = v_uid THEN
        v_title := CASE
          WHEN lower(coalesce(v_reason, '')) = 'checkmate' THEN 'Checkmate! ' || v_actor_name || ' won ' || v_label
          ELSE v_actor_name || ' won your ' || v_label || ' match'
        END;
        v_body := 'Tap to view the final board or start a rematch.';
      ELSE
        v_title := 'You won ' || v_label || '!';
        v_body := v_actor_name || ' ran out of time.';
      END IF;
      PERFORM private.enqueue_kruz_notification(
        v_opp,
        v_uid,
        'game',
        v_title,
        v_body,
        'games',
        NULL,
        'kruz_social_v2',
        jsonb_strip_nulls(jsonb_build_object(
          'session_id', v_s.id,
          'game_session_id', v_s.id,
          'game_type', v_s.game_type,
          'game_event', 'finished',
          'result_reason', v_reason
        ))
      );
    END IF;
  ELSIF v_opp IS NOT NULL AND v_s.current_turn_user_id = v_opp THEN
    PERFORM private.enqueue_kruz_notification(
      v_opp,
      v_uid,
      'game',
      'Your turn in ' || v_label,
      v_actor_name || ' made a move. Tap to play!',
      'games',
      NULL,
      'kruz_social_v2',
      jsonb_build_object(
        'session_id', v_s.id,
        'game_session_id', v_s.id,
        'game_type', v_s.game_type,
        'game_event', 'move'
      )
    );
  END IF;

  RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_s));
END;
$function$;

CREATE OR REPLACE FUNCTION public.offer_or_respond_draw(p_session_id uuid, p_action text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_act text := lower(btrim(coalesce(p_action, '')));
  v_s public.game_sessions%ROWTYPE;
  v_opp uuid;
  v_actor_name text;
  v_label text;
BEGIN
  SELECT * INTO v_s FROM public.game_sessions WHERE id = p_session_id FOR UPDATE;
  IF NOT FOUND OR v_s.status <> 'active' OR (v_s.host_id <> v_uid AND v_s.guest_id <> v_uid) THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Game not active.');
  END IF;

  v_opp := CASE WHEN v_uid = v_s.host_id THEN v_s.guest_id ELSE v_s.host_id END;
  SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name FROM public.profiles WHERE id = v_uid;
  v_label := private.game_type_label(v_s.game_type);

  IF v_act = 'offer' THEN
    UPDATE public.game_sessions SET draw_offered_by = v_uid, updated_at = now() WHERE id = p_session_id RETURNING * INTO v_s;
    IF v_opp IS NOT NULL THEN
      PERFORM private.enqueue_kruz_notification(
        v_opp,
        v_uid,
        'game',
        v_actor_name || ' offered a draw',
        'Tap to accept or decline in ' || v_label || '.',
        'games',
        NULL,
        'kruz_social_v2',
        jsonb_build_object(
          'session_id', v_s.id,
          'game_session_id', v_s.id,
          'game_type', v_s.game_type,
          'game_event', 'draw_offer'
        )
      );
    END IF;
  ELSIF v_act = 'accept' AND v_s.draw_offered_by IS NOT NULL AND v_s.draw_offered_by <> v_uid THEN
    UPDATE public.game_sessions
    SET status = 'finished', winner_id = NULL, result_reason = 'draw',
        current_turn_user_id = NULL, turn_started_at = NULL, draw_offered_by = NULL, updated_at = now()
    WHERE id = p_session_id
    RETURNING * INTO v_s;
    PERFORM private.record_game_result(v_s.game_type, v_s.host_id, v_s.guest_id, NULL, true);
    IF v_opp IS NOT NULL THEN
      PERFORM private.enqueue_kruz_notification(
        v_opp,
        v_uid,
        'game',
        'Draw accepted in ' || v_label,
        v_actor_name || ' agreed to a draw.',
        'games',
        NULL,
        'kruz_social_v2',
        jsonb_build_object(
          'session_id', v_s.id,
          'game_session_id', v_s.id,
          'game_type', v_s.game_type,
          'game_event', 'draw_accepted'
        )
      );
    END IF;
  ELSIF v_act = 'decline' THEN
    UPDATE public.game_sessions SET draw_offered_by = NULL, updated_at = now() WHERE id = p_session_id RETURNING * INTO v_s;
  END IF;

  RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_s));
END;
$function$;

CREATE OR REPLACE FUNCTION public.resign_game_session(p_session_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_s public.game_sessions%ROWTYPE;
  v_winner uuid;
  v_actor_name text;
  v_label text;
BEGIN
  SELECT * INTO v_s FROM public.game_sessions WHERE id = p_session_id FOR UPDATE;
  IF NOT FOUND OR (v_s.host_id <> v_uid AND v_s.guest_id <> v_uid) THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Game not found.');
  END IF;
  IF v_s.status = 'waiting' THEN
    UPDATE public.game_sessions SET status = 'declined', updated_at = now() WHERE id = p_session_id RETURNING * INTO v_s;
    RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_s));
  END IF;
  IF v_s.status <> 'active' THEN
    RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_s));
  END IF;

  v_winner := CASE WHEN v_uid = v_s.host_id THEN v_s.guest_id ELSE v_s.host_id END;
  UPDATE public.game_sessions
  SET status = 'finished', winner_id = v_winner, result_reason = 'resign',
      current_turn_user_id = NULL, turn_started_at = NULL, updated_at = now()
  WHERE id = p_session_id
  RETURNING * INTO v_s;

  PERFORM private.record_game_result(v_s.game_type, v_s.host_id, v_s.guest_id, v_winner, false);

  IF v_winner IS NOT NULL THEN
    SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name FROM public.profiles WHERE id = v_uid;
    v_label := private.game_type_label(v_s.game_type);
    PERFORM private.enqueue_kruz_notification(
      v_winner,
      v_uid,
      'game',
      'You won ' || v_label || '!',
      v_actor_name || ' resigned. Tap to view or rematch.',
      'games',
      NULL,
      'kruz_social_v2',
      jsonb_build_object(
        'session_id', v_s.id,
        'game_session_id', v_s.id,
        'game_type', v_s.game_type,
        'game_event', 'resign'
      )
    );
  END IF;

  RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_s));
END;
$function$;

CREATE OR REPLACE FUNCTION public.restart_game_session(p_session_id uuid, p_initial_board jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_row public.game_sessions%ROWTYPE;
  v_reset_ms integer;
  v_opp uuid;
  v_actor_name text;
  v_label text;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required');
  END IF;

  SELECT * INTO v_row
  FROM public.game_sessions
  WHERE id = p_session_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Game session not found');
  END IF;

  IF v_uid <> v_row.host_id AND v_uid IS DISTINCT FROM v_row.guest_id THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Not a player in this game');
  END IF;

  IF v_row.guest_id IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Waiting for an opponent to join');
  END IF;

  DELETE FROM public.game_moves WHERE session_id = p_session_id;

  v_reset_ms := CASE WHEN coalesce(v_row.time_control_sec, 0) > 0 THEN v_row.time_control_sec * 1000 ELSE 0 END;

  UPDATE public.game_sessions
  SET board_state = coalesce(p_initial_board, '{}'::jsonb),
      status = 'active',
      current_turn_user_id = v_row.host_id,
      winner_id = NULL,
      result_reason = NULL,
      draw_offered_by = NULL,
      move_count = 0,
      host_time_ms = v_reset_ms,
      guest_time_ms = v_reset_ms,
      turn_started_at = now(),
      updated_at = now()
  WHERE id = p_session_id
  RETURNING * INTO v_row;

  v_opp := CASE WHEN v_uid = v_row.host_id THEN v_row.guest_id ELSE v_row.host_id END;
  IF v_opp IS NOT NULL THEN
    SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name FROM public.profiles WHERE id = v_uid;
    v_label := private.game_type_label(v_row.game_type);
    PERFORM private.enqueue_kruz_notification(
      v_opp,
      v_uid,
      'game',
      v_actor_name || ' started a ' || v_label || ' rematch',
      'Board reset — jump back in!',
      'games',
      NULL,
      'kruz_social_v2',
      jsonb_build_object(
        'session_id', v_row.id,
        'game_session_id', v_row.id,
        'game_type', v_row.game_type,
        'game_event', 'rematch'
      )
    );
  END IF;

  RETURN jsonb_build_object('ok', true, 'session', public.get_game_session_detail(v_row.id));
END;
$function$;

-- 4. Missed call notification helper + respond_to_call + mark_call_missed
CREATE OR REPLACE FUNCTION private.notify_missed_call_users(p_call public.calls, p_missed_user_ids uuid[])
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_host_name text;
  v_call_label text;
  v_target uuid;
BEGIN
  IF p_missed_user_ids IS NULL OR array_length(p_missed_user_ids, 1) IS NULL THEN
    RETURN;
  END IF;
  SELECT coalesce(nullif(display_name, ''), handle, 'Someone')
    INTO v_host_name
    FROM public.profiles WHERE id = p_call.host_id;
  v_host_name := coalesce(v_host_name, 'Someone');
  v_call_label := CASE WHEN lower(coalesce(p_call.call_type, 'voice')) = 'video' THEN 'video call' ELSE 'voice call' END;

  FOR v_target IN
    SELECT DISTINCT u FROM unnest(p_missed_user_ids) AS u
    WHERE u IS NOT NULL AND u <> p_call.host_id
  LOOP
    IF NOT EXISTS (
      SELECT 1 FROM public.notifications
      WHERE user_id = v_target
        AND kind = 'missed_call'
        AND metadata->>'call_id' = p_call.id::text
    ) THEN
      PERFORM private.enqueue_kruz_notification(
        v_target,
        p_call.host_id,
        'missed_call',
        'Missed ' || v_call_label,
        v_host_name || ' tried calling you',
        'calls',
        NULL,
        'kruz_social_v2',
        jsonb_strip_nulls(jsonb_build_object(
          'call_id', p_call.id,
          'call_type', p_call.call_type,
          'call_mode', p_call.mode,
          'conversation_id', p_call.conversation_id,
          'missed', true
        ))
      );
    END IF;
  END LOOP;
END;
$function$;

CREATE OR REPLACE FUNCTION public.respond_to_call(p_call_id uuid, p_action text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_action text := lower(btrim(coalesce(p_action, '')));
  v_call public.calls%rowtype;
  v_is_member boolean := false;
  v_remaining_ringing int := 0;
  v_remaining_joined int := 0;
  v_rec record;
  v_next_status text;
  v_missed_ids uuid[];
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  IF v_action NOT IN ('join', 'accept', 'decline', 'reject', 'leave', 'end', 'cancel', 'start') THEN
    RAISE EXCEPTION 'Invalid call action';
  END IF;

  SELECT * INTO v_call FROM public.calls WHERE id = p_call_id FOR UPDATE;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Call not found';
  END IF;

  IF v_action = 'start' THEN
    RETURN public.start_scheduled_call(p_call_id);
  END IF;

  SELECT EXISTS (
    SELECT 1 FROM public.call_participants cp
     WHERE cp.call_id = p_call_id AND cp.user_id = v_uid
  ) OR v_call.host_id = v_uid INTO v_is_member;

  IF NOT v_is_member AND v_action IN ('join', 'accept') AND v_call.conversation_id IS NOT NULL THEN
    SELECT EXISTS (
      SELECT 1 FROM public.conversation_members cm
       WHERE cm.conversation_id = v_call.conversation_id AND cm.user_id = v_uid
    ) INTO v_is_member;
  END IF;

  IF NOT v_is_member THEN
    RAISE EXCEPTION 'Not a participant in this call';
  END IF;

  IF v_action IN ('join', 'accept') THEN
    IF v_call.status IN ('ended', 'declined', 'missed') THEN
      RAISE EXCEPTION 'This call has already ended';
    END IF;

    INSERT INTO public.call_participants (call_id, user_id, role, status, joined_at)
    VALUES (
      p_call_id,
      v_uid,
      CASE WHEN v_call.host_id = v_uid THEN 'host' ELSE 'participant' END,
      'joined',
      now()
    )
    ON CONFLICT (call_id, user_id) DO UPDATE SET
      status = 'joined',
      joined_at = coalesce(public.call_participants.joined_at, now());

    IF v_call.status IN ('ringing', 'scheduled') THEN
      UPDATE public.calls
         SET status = 'active',
             started_at = coalesce(started_at, now())
       WHERE id = p_call_id
       RETURNING * INTO v_call;
    END IF;

    RETURN jsonb_build_object(
      'ok', true,
      'call_id', p_call_id,
      'status', v_call.status,
      'my_status', 'joined'
    );
  END IF;

  IF v_action IN ('decline', 'reject') THEN
    UPDATE public.call_participants
       SET status = 'declined'
     WHERE call_id = p_call_id
       AND user_id = v_uid;

    PERFORM private.enqueue_call_dismiss_push(v_uid, p_call_id, 'declined', v_call.call_type, v_call.mode);

    SELECT count(*)::int INTO v_remaining_ringing
      FROM public.call_participants
     WHERE call_id = p_call_id
       AND user_id <> v_call.host_id
       AND user_id <> v_uid
       AND status IN ('ringing', 'invited', 'joined');

    IF v_remaining_ringing = 0 AND v_call.status IN ('ringing', 'scheduled') THEN
      UPDATE public.calls
         SET status = 'declined',
             ended_at = coalesce(ended_at, now())
       WHERE id = p_call_id
       RETURNING * INTO v_call;

      UPDATE public.call_participants
         SET status = 'ended'
       WHERE call_id = p_call_id
         AND user_id = v_call.host_id
         AND status = 'joined';

      FOR v_rec IN
        SELECT user_id FROM public.call_participants
         WHERE call_id = p_call_id AND user_id <> v_uid
      LOOP
        PERFORM private.enqueue_call_dismiss_push(v_rec.user_id, p_call_id, 'declined', v_call.call_type, v_call.mode);
      END LOOP;
    END IF;

    RETURN jsonb_build_object(
      'ok', true,
      'call_id', p_call_id,
      'status', v_call.status,
      'my_status', 'declined'
    );
  END IF;

  IF v_action = 'leave' THEN
    UPDATE public.call_participants
       SET status = 'left'
     WHERE call_id = p_call_id
       AND user_id = v_uid;

    SELECT count(*)::int INTO v_remaining_joined
      FROM public.call_participants
     WHERE call_id = p_call_id
       AND status = 'joined';

    SELECT count(*)::int INTO v_remaining_ringing
      FROM public.call_participants
     WHERE call_id = p_call_id
       AND status IN ('ringing', 'invited');

    IF v_remaining_joined = 0 OR (v_call.mode = 'direct' AND v_remaining_joined <= 1 AND v_remaining_ringing = 0) THEN
      SELECT array_agg(user_id) INTO v_missed_ids
        FROM public.call_participants
       WHERE call_id = p_call_id
         AND status IN ('ringing', 'invited')
         AND user_id <> v_call.host_id;

      v_next_status := CASE
        WHEN v_call.status = 'ringing' AND v_call.started_at IS NULL AND v_missed_ids IS NOT NULL AND array_length(v_missed_ids, 1) > 0 THEN 'missed'
        ELSE 'ended'
      END;

      UPDATE public.calls
         SET status = v_next_status,
             ended_at = coalesce(ended_at, now())
       WHERE id = p_call_id
       RETURNING * INTO v_call;

      UPDATE public.call_participants
         SET status = CASE
           WHEN status IN ('ringing', 'invited') THEN 'missed'
           WHEN status = 'joined' THEN 'left'
           ELSE status
         END
       WHERE call_id = p_call_id;

      FOR v_rec IN
        SELECT user_id FROM public.call_participants WHERE call_id = p_call_id
      LOOP
        PERFORM private.enqueue_call_dismiss_push(v_rec.user_id, p_call_id, 'ended', v_call.call_type, v_call.mode);
      END LOOP;

      IF v_missed_ids IS NOT NULL AND array_length(v_missed_ids, 1) > 0 THEN
        PERFORM private.notify_missed_call_users(v_call, v_missed_ids);
      END IF;
    END IF;

    RETURN jsonb_build_object(
      'ok', true,
      'call_id', p_call_id,
      'status', v_call.status,
      'my_status', 'left'
    );
  END IF;

  IF v_call.host_id = v_uid OR v_call.mode = 'direct' THEN
    SELECT array_agg(user_id) INTO v_missed_ids
      FROM public.call_participants
     WHERE call_id = p_call_id
       AND status IN ('ringing', 'invited')
       AND user_id <> v_call.host_id;

    v_next_status := CASE
      WHEN v_call.status = 'ringing' AND v_call.started_at IS NULL AND v_missed_ids IS NOT NULL AND array_length(v_missed_ids, 1) > 0 THEN 'missed'
      ELSE 'ended'
    END;

    UPDATE public.calls
       SET status = v_next_status,
           ended_at = coalesce(ended_at, now())
     WHERE id = p_call_id
     RETURNING * INTO v_call;

    UPDATE public.call_participants
       SET status = CASE
         WHEN status IN ('ringing', 'invited') THEN 'missed'
         WHEN status = 'joined' THEN 'left'
         ELSE status
       END
     WHERE call_id = p_call_id;

    FOR v_rec IN
      SELECT user_id FROM public.call_participants WHERE call_id = p_call_id
    LOOP
      PERFORM private.enqueue_call_dismiss_push(v_rec.user_id, p_call_id, 'ended', v_call.call_type, v_call.mode);
    END LOOP;

    IF v_missed_ids IS NOT NULL AND array_length(v_missed_ids, 1) > 0 THEN
      PERFORM private.notify_missed_call_users(v_call, v_missed_ids);
    END IF;

    RETURN jsonb_build_object(
      'ok', true,
      'call_id', p_call_id,
      'status', v_call.status,
      'my_status', 'left'
    );
  END IF;

  UPDATE public.call_participants
     SET status = 'left'
   WHERE call_id = p_call_id
     AND user_id = v_uid;

  SELECT count(*)::int INTO v_remaining_joined
    FROM public.call_participants
   WHERE call_id = p_call_id
     AND status = 'joined';

  IF v_remaining_joined = 0 THEN
    SELECT array_agg(user_id) INTO v_missed_ids
      FROM public.call_participants
     WHERE call_id = p_call_id
       AND status IN ('ringing', 'invited')
       AND user_id <> v_call.host_id;

    v_next_status := CASE
      WHEN v_call.status = 'ringing' AND v_call.started_at IS NULL AND v_missed_ids IS NOT NULL AND array_length(v_missed_ids, 1) > 0 THEN 'missed'
      ELSE 'ended'
    END;

    UPDATE public.calls
       SET status = v_next_status,
           ended_at = coalesce(ended_at, now())
     WHERE id = p_call_id
     RETURNING * INTO v_call;

    UPDATE public.call_participants
       SET status = CASE
         WHEN status IN ('ringing', 'invited') THEN 'missed'
         ELSE status
       END
     WHERE call_id = p_call_id;

    FOR v_rec IN
      SELECT user_id FROM public.call_participants WHERE call_id = p_call_id
    LOOP
      PERFORM private.enqueue_call_dismiss_push(v_rec.user_id, p_call_id, 'ended', v_call.call_type, v_call.mode);
    END LOOP;

    IF v_missed_ids IS NOT NULL AND array_length(v_missed_ids, 1) > 0 THEN
      PERFORM private.notify_missed_call_users(v_call, v_missed_ids);
    END IF;
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'call_id', p_call_id,
    'status', v_call.status,
    'my_status', 'left'
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.mark_call_missed(p_call_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_call public.calls%rowtype;
  v_is_member boolean := false;
  v_other_joined int := 0;
  v_missed_ids uuid[];
  v_rec record;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_call FROM public.calls WHERE id = p_call_id FOR UPDATE;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Call not found');
  END IF;

  SELECT EXISTS (
    SELECT 1 FROM public.call_participants cp
     WHERE cp.call_id = p_call_id AND cp.user_id = v_uid
  ) OR v_call.host_id = v_uid INTO v_is_member;

  IF NOT v_is_member THEN
    RAISE EXCEPTION 'Not a participant in this call';
  END IF;

  IF v_call.status IN ('ended', 'declined', 'missed') THEN
    RETURN jsonb_build_object('ok', true, 'call_id', p_call_id, 'status', v_call.status);
  END IF;

  SELECT count(*)::int INTO v_other_joined
    FROM public.call_participants
   WHERE call_id = p_call_id
     AND user_id <> v_call.host_id
     AND status = 'joined';

  IF v_other_joined > 0 AND v_uid <> v_call.host_id THEN
    -- Group/multi call is still active with someone else joined: only mark this unanswered invitee as missed
    UPDATE public.call_participants
       SET status = 'missed'
     WHERE call_id = p_call_id
       AND user_id = v_uid
       AND status IN ('ringing', 'invited');
    IF FOUND THEN
      PERFORM private.enqueue_call_dismiss_push(v_uid, p_call_id, 'ended', v_call.call_type, v_call.mode);
      PERFORM private.notify_missed_call_users(v_call, ARRAY[v_uid]);
    END IF;
    RETURN jsonb_build_object('ok', true, 'call_id', p_call_id, 'status', v_call.status, 'my_status', 'missed');
  END IF;

  IF v_call.status = 'ringing' OR v_other_joined = 0 THEN
    SELECT array_agg(user_id) INTO v_missed_ids
      FROM public.call_participants
     WHERE call_id = p_call_id
       AND status IN ('ringing', 'invited')
       AND user_id <> v_call.host_id;

    UPDATE public.calls
       SET status = CASE WHEN v_call.started_at IS NULL THEN 'missed' ELSE 'ended' END,
           ended_at = coalesce(ended_at, now())
     WHERE id = p_call_id
     RETURNING * INTO v_call;

    UPDATE public.call_participants
       SET status = CASE
         WHEN status IN ('ringing', 'invited') THEN 'missed'
         WHEN status = 'joined' THEN 'left'
         ELSE status
       END
     WHERE call_id = p_call_id;

    FOR v_rec IN
      SELECT user_id FROM public.call_participants WHERE call_id = p_call_id
    LOOP
      PERFORM private.enqueue_call_dismiss_push(v_rec.user_id, p_call_id, 'ended', v_call.call_type, v_call.mode);
    END LOOP;

    IF v_missed_ids IS NOT NULL AND array_length(v_missed_ids, 1) > 0 THEN
      PERFORM private.notify_missed_call_users(v_call, v_missed_ids);
    END IF;
  END IF;

  RETURN jsonb_build_object('ok', true, 'call_id', p_call_id, 'status', v_call.status);
END;
$function$;

REVOKE ALL ON FUNCTION public.mark_call_missed(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.mark_call_missed(uuid) TO authenticated;

-- 5. Server-enforced anonymous VibeMatch
ALTER TABLE public.vibe_queue
  ADD COLUMN IF NOT EXISTS anonymous_mode boolean NOT NULL DEFAULT false;

ALTER TABLE public.vibe_sessions
  ADD COLUMN IF NOT EXISTS user_a_anonymous boolean NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS user_b_anonymous boolean NOT NULL DEFAULT false;

DROP FUNCTION IF EXISTS public.join_vibe_queue(text, text, text, boolean);

CREATE OR REPLACE FUNCTION public.join_vibe_queue(
  p_mode text,
  p_campus text DEFAULT 'ALL'::text,
  p_topic text DEFAULT 'Any'::text,
  p_verified_only boolean DEFAULT false,
  p_anonymous boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_me public.profiles%rowtype;
  v_mode text := CASE WHEN lower(btrim(coalesce(p_mode, 'video'))) = 'voice' THEN 'voice' ELSE 'video' END;
  v_raw_campus text := btrim(coalesce(p_campus, 'ALL'));
  v_campus text;
  v_topic text := coalesce(nullif(btrim(coalesce(p_topic, '')), ''), 'Any');
  v_verified_only boolean := coalesce(p_verified_only, false);
  v_anonymous boolean := coalesce(p_anonymous, false);
  v_cand record;
  v_cand_anon boolean := false;
  v_session_id uuid;
  v_room_key text;
  v_peer_json jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  v_campus := CASE
    WHEN v_raw_campus = '' OR lower(v_raw_campus) IN ('all', 'all regions') THEN 'ALL'
    ELSE v_raw_campus
  END;

  SELECT * INTO v_me FROM public.profiles WHERE id = v_uid;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Profile not found';
  END IF;
  IF coalesce(v_me.is_banned, false) THEN
    RAISE EXCEPTION 'Account is not eligible for VibeMatch';
  END IF;

  DELETE FROM public.vibe_queue
   WHERE updated_at <= now() - interval '60 seconds'
      OR user_id = v_uid;

  SELECT
    q.user_id,
    q.anonymous_mode,
    pr.display_name,
    pr.handle,
    pr.avatar_url,
    pr.avatar_shape,
    pr.campus AS peer_campus,
    pr.department,
    pr.academic_level,
    pr.account_tier,
    pr.affiliated_org,
    pr.affiliated_org_avatar_url
    INTO v_cand
    FROM public.vibe_queue q
    JOIN public.profiles pr ON pr.id = q.user_id
   WHERE q.user_id <> v_uid
     AND q.updated_at > now() - interval '60 seconds'
     AND q.mode = v_mode
     AND coalesce(pr.is_banned, false) = false
     AND (upper(v_campus) = 'ALL' OR upper(q.campus) = 'ALL' OR upper(q.campus) = upper(v_campus))
     AND (lower(v_topic) = 'any' OR lower(q.topic) = 'any' OR lower(q.topic) = lower(v_topic))
     AND (NOT v_verified_only OR (NOT coalesce(q.anonymous_mode, false) AND coalesce(pr.account_tier, 'free') <> 'free'))
     AND (NOT coalesce(q.verified_only, false) OR (NOT v_anonymous AND coalesce(v_me.account_tier, 'free') <> 'free'))
     AND NOT EXISTS (
       SELECT 1
         FROM public.user_blocks ub
        WHERE (ub.blocker_id = v_uid AND ub.blocked_id = q.user_id)
           OR (ub.blocker_id = q.user_id AND ub.blocked_id = v_uid)
     )
   ORDER BY
     (upper(q.campus) = upper(v_campus)) DESC,
     (lower(q.topic) = lower(v_topic)) DESC,
     q.updated_at ASC
   FOR UPDATE OF q SKIP LOCKED
   LIMIT 1;

  IF FOUND THEN
    DELETE FROM public.vibe_queue WHERE user_id IN (v_uid, v_cand.user_id);

    v_cand_anon := coalesce(v_cand.anonymous_mode, false);
    v_session_id := gen_random_uuid();
    v_room_key := 'vibe:' || replace(v_session_id::text, '-', '');

    INSERT INTO public.vibe_sessions (
      id, user_a, user_b, mode, campus, topic, room_key, status,
      user_a_anonymous, user_b_anonymous, created_at
    )
    VALUES (
      v_session_id, v_cand.user_id, v_uid, v_mode, v_campus, v_topic, v_room_key, 'active',
      v_cand_anon, v_anonymous, now()
    );

    IF v_cand_anon THEN
      v_peer_json := jsonb_build_object(
        'id', v_cand.user_id,
        'display_name', 'Anonymous',
        'handle', 'anonymous',
        'avatar_url', NULL,
        'avatar_shape', 'circle',
        'campus', coalesce(v_cand.peer_campus, 'ALL'),
        'department', NULL,
        'academic_level', NULL,
        'account_tier', 'free',
        'affiliated_org', NULL,
        'affiliated_org_avatar_url', NULL,
        'is_anonymous', true
      );
    ELSE
      v_peer_json := jsonb_build_object(
        'id', v_cand.user_id,
        'display_name', coalesce(nullif(v_cand.display_name, ''), v_cand.handle, 'Kruz User'),
        'handle', coalesce(v_cand.handle, 'kruz_user'),
        'avatar_url', v_cand.avatar_url,
        'avatar_shape', coalesce(v_cand.avatar_shape, 'circle'),
        'campus', coalesce(v_cand.peer_campus, 'ALL'),
        'department', v_cand.department,
        'academic_level', v_cand.academic_level,
        'account_tier', coalesce(v_cand.account_tier, 'free'),
        'affiliated_org', v_cand.affiliated_org,
        'affiliated_org_avatar_url', v_cand.affiliated_org_avatar_url,
        'is_anonymous', false
      );
    END IF;

    RETURN jsonb_build_object(
      'ok', true,
      'matched', true,
      'session_id', v_session_id,
      'room_key', v_room_key,
      'mode', v_mode,
      'campus', v_campus,
      'topic', v_topic,
      'self_anonymous', v_anonymous,
      'peer', v_peer_json
    );
  END IF;

  INSERT INTO public.vibe_queue (user_id, mode, campus, topic, verified_only, anonymous_mode, updated_at, created_at)
  VALUES (v_uid, v_mode, v_campus, v_topic, v_verified_only, v_anonymous, now(), now())
  ON CONFLICT (user_id) DO UPDATE SET
    mode = EXCLUDED.mode,
    campus = EXCLUDED.campus,
    topic = EXCLUDED.topic,
    verified_only = EXCLUDED.verified_only,
    anonymous_mode = EXCLUDED.anonymous_mode,
    updated_at = now();

  RETURN jsonb_build_object(
    'ok', true,
    'matched', false,
    'queued', true,
    'mode', v_mode,
    'campus', v_campus,
    'topic', v_topic,
    'self_anonymous', v_anonymous
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.join_vibe_queue(text, text, text, boolean, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.join_vibe_queue(text, text, text, boolean, boolean) TO authenticated;

CREATE OR REPLACE FUNCTION public.get_vibe_session_details(p_session_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
STABLE SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_sess public.vibe_sessions%rowtype;
  v_peer_id uuid;
  v_peer_anon boolean := false;
  v_self_anon boolean := false;
  v_peer public.profiles%rowtype;
  v_peer_json jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_sess
    FROM public.vibe_sessions
   WHERE id = p_session_id
     AND (user_a = v_uid OR user_b = v_uid);
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Vibe session not found';
  END IF;

  IF v_sess.user_a = v_uid THEN
    v_peer_id := v_sess.user_b;
    v_peer_anon := coalesce(v_sess.user_b_anonymous, false);
    v_self_anon := coalesce(v_sess.user_a_anonymous, false);
  ELSE
    v_peer_id := v_sess.user_a;
    v_peer_anon := coalesce(v_sess.user_a_anonymous, false);
    v_self_anon := coalesce(v_sess.user_b_anonymous, false);
  END IF;

  SELECT * INTO v_peer FROM public.profiles WHERE id = v_peer_id;

  IF v_peer_anon THEN
    v_peer_json := jsonb_build_object(
      'id', v_peer.id,
      'display_name', 'Anonymous',
      'handle', 'anonymous',
      'avatar_url', NULL,
      'avatar_shape', 'circle',
      'campus', coalesce(v_peer.campus, 'ALL'),
      'department', NULL,
      'academic_level', NULL,
      'account_tier', 'free',
      'affiliated_org', NULL,
      'affiliated_org_avatar_url', NULL,
      'is_anonymous', true
    );
  ELSE
    v_peer_json := jsonb_build_object(
      'id', v_peer.id,
      'display_name', coalesce(nullif(v_peer.display_name, ''), v_peer.handle, 'Kruz User'),
      'handle', coalesce(v_peer.handle, 'kruz_user'),
      'avatar_url', v_peer.avatar_url,
      'avatar_shape', coalesce(v_peer.avatar_shape, 'circle'),
      'campus', coalesce(v_peer.campus, 'ALL'),
      'department', v_peer.department,
      'academic_level', v_peer.academic_level,
      'account_tier', coalesce(v_peer.account_tier, 'free'),
      'affiliated_org', v_peer.affiliated_org,
      'affiliated_org_avatar_url', v_peer.affiliated_org_avatar_url,
      'is_anonymous', false
    );
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'session_id', v_sess.id,
    'room_key', coalesce(v_sess.room_key, 'vibe:' || replace(v_sess.id::text, '-', '')),
    'mode', v_sess.mode,
    'campus', v_sess.campus,
    'topic', v_sess.topic,
    'status', v_sess.status,
    'self_anonymous', v_self_anon,
    'peer', v_peer_json
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.restart_game_session(uuid, jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.restart_game_session(uuid, jsonb) TO authenticated;
