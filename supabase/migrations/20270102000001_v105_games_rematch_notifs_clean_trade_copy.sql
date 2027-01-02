-- Migration v105: Clean trade notifications (zero '$' tickers, accurate actor copy),
-- readable game invite notification previews, high-priority login_alert channel,
-- instant rematch RPC (restart_game_session), and game_sessions REPLICA IDENTITY FULL.

-- 1. Ensure game_sessions emits complete rows on Realtime UPDATE
ALTER TABLE public.game_sessions REPLICA IDENTITY FULL;

-- 2. Update execute_kz_trade_v2: resolve author handle always, remove '$' tickers, fix buyer self-receipt copy
CREATE OR REPLACE FUNCTION public.execute_kz_trade_v2(
  p_post_id uuid,
  p_side text,
  p_amount_kz numeric DEFAULT NULL::numeric,
  p_shares_to_sell numeric DEFAULT NULL::numeric,
  p_idempotency_key text DEFAULT NULL::text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private', 'extensions', 'pg_temp'
AS $function$
DECLARE
  v_uid UUID := auth.uid();
  v_side TEXT := lower(trim(COALESCE(p_side, '')));
  v_idem TEXT := NULLIF(trim(COALESCE(p_idempotency_key, '')), '');
  v_existing public.market_trades%ROWTYPE;
  v_profile public.profiles%ROWTYPE;
  v_post public.posts%ROWTYPE;
  v_author_handle TEXT;
  v_market public.post_markets%ROWTYPE;
  v_pos public.market_positions%ROWTYPE;
  v_gross NUMERIC;
  v_total_fee NUMERIC;
  v_creator_fee NUMERIC;
  v_protocol_fee NUMERIC;
  v_net NUMERIC;
  v_shares NUMERIC;
  v_new_supply NUMERIC;
  v_new_reserve NUMERIC;
  v_new_spot NUMERIC;
  v_new_balance NUMERIC;
  v_new_pos_shares NUMERIC;
  v_new_pos_avg NUMERIC;
  v_holders INT;
  v_last_trade_at TIMESTAMPTZ;
  v_prev_seq BIGINT := 0;
  v_prev_hash TEXT := 'GENESIS';
  v_next_seq BIGINT;
  v_entry_hash TEXT;
  v_ticker TEXT;
  v_trade_id UUID;
  v_trader_name TEXT;
  v_author_label TEXT;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  IF v_side NOT IN ('buy', 'sell') THEN
    RAISE EXCEPTION 'Invalid trade side';
  END IF;

  IF v_idem IS NOT NULL THEN
    SELECT * INTO v_existing FROM public.market_trades WHERE idempotency_key = v_idem AND user_id = v_uid;
    IF FOUND THEN
      RETURN jsonb_build_object(
        'replayed', true,
        'trade_id', v_existing.id,
        'seq_no', v_existing.seq_no,
        'side', v_existing.side,
        'shares', v_existing.shares,
        'kz_amount', v_existing.kz_amount,
        'fee_kz', v_existing.fee_kz,
        'creator_fee_kz', v_existing.creator_fee_kz,
        'protocol_fee_kz', v_existing.protocol_fee_kz,
        'spot_after_kz', v_existing.spot_after_kz,
        'entry_hash', v_existing.entry_hash
      );
    END IF;
  END IF;

  SELECT * INTO v_profile FROM public.profiles WHERE id = v_uid FOR UPDATE;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Profile not found';
  END IF;
  IF COALESCE(v_profile.is_banned, false) THEN
    RAISE EXCEPTION 'Account suspended from trading';
  END IF;

  SELECT * INTO v_post FROM public.posts WHERE id = p_post_id;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Post not found';
  END IF;

  -- Always resolve post author handle so notifications show the real creator, never a wrong name
  SELECT NULLIF(btrim(handle), '') INTO v_author_handle
  FROM public.profiles
  WHERE id = v_post.author_id;

  SELECT * INTO v_market FROM public.post_markets WHERE post_id = p_post_id FOR UPDATE;
  IF NOT FOUND THEN
    v_ticker := upper(left(regexp_replace(COALESCE(v_author_handle, 'KRUZ'), '[^a-zA-Z0-9]', '', 'g'), 5));
    IF length(v_ticker) < 2 THEN v_ticker := 'KRUZ'; END IF;
    INSERT INTO public.post_markets (post_id, ticker, shares_supply, reserve_kz, heat_score, volume_kz, holders_count, price_floor_kz)
    VALUES (p_post_id, v_ticker, 0, 0, 0, 0, 0, 0.10)
    ON CONFLICT (post_id) DO NOTHING;
    SELECT * INTO v_market FROM public.post_markets WHERE post_id = p_post_id FOR UPDATE;
  END IF;

  SELECT MAX(created_at) INTO v_last_trade_at
  FROM public.market_trades
  WHERE market_id = v_market.id AND user_id = v_uid;
  IF v_last_trade_at IS NOT NULL AND now() - v_last_trade_at < interval '2 seconds' THEN
    RAISE EXCEPTION 'Please wait 2 seconds between trades';
  END IF;

  SELECT * INTO v_pos FROM public.market_positions WHERE market_id = v_market.id AND user_id = v_uid FOR UPDATE;

  IF v_side = 'buy' THEN
    v_gross := ROUND(COALESCE(p_amount_kz, 0), 2);
    IF v_gross < 0.50 THEN
      RAISE EXCEPTION 'Minimum buy is 0.50 KZ';
    END IF;
    IF v_gross > 500.00 THEN
      RAISE EXCEPTION 'Maximum single trade is 500.00 KZ';
    END IF;
    IF v_profile.kz_balance < v_gross THEN
      RAISE EXCEPTION 'Insufficient KZ balance';
    END IF;

    v_total_fee := ROUND(v_gross * 0.03, 6);
    v_creator_fee := ROUND(v_gross * 0.01, 6);
    v_protocol_fee := v_total_fee - v_creator_fee;
    v_net := v_gross - v_total_fee;

    v_shares := ROUND((-(1.00 + 0.04 * v_market.shares_supply) + sqrt(power(1.00 + 0.04 * v_market.shares_supply, 2) + 0.08 * v_net)) / 0.04, 6);
    IF v_shares <= 0 THEN
      RAISE EXCEPTION 'Trade amount too small for curve';
    END IF;

    v_new_supply := v_market.shares_supply + v_shares;
    v_new_reserve := v_market.reserve_kz + v_net;
    v_new_balance := v_profile.kz_balance - v_gross;

    v_new_pos_shares := COALESCE(v_pos.shares, 0) + v_shares;
    v_new_pos_avg := CASE
      WHEN v_new_pos_shares > 0 THEN ROUND(((COALESCE(v_pos.shares, 0) * COALESCE(v_pos.avg_entry_kz, 0)) + v_gross) / v_new_pos_shares, 6)
      ELSE 0
    END;
  ELSE
    v_shares := ROUND(COALESCE(p_shares_to_sell, 0), 6);
    IF v_shares <= 0 THEN
      RAISE EXCEPTION 'Sell shares must be positive';
    END IF;
    IF COALESCE(v_pos.shares, 0) < v_shares THEN
      RAISE EXCEPTION 'Insufficient shares owned';
    END IF;
    IF v_market.shares_supply < v_shares THEN
      RAISE EXCEPTION 'Market supply underflow blocked';
    END IF;

    v_new_supply := GREATEST(0, v_market.shares_supply - v_shares);
    v_gross := LEAST(v_market.reserve_kz, private.kz_curve_cost(v_new_supply, v_shares));
    IF v_gross > 500.00 THEN
      RAISE EXCEPTION 'Maximum single sell is 500.00 KZ';
    END IF;

    v_total_fee := ROUND(v_gross * 0.03, 6);
    v_creator_fee := ROUND(v_gross * 0.01, 6);
    v_protocol_fee := v_total_fee - v_creator_fee;
    v_net := v_gross - v_total_fee;

    v_new_reserve := GREATEST(0, v_market.reserve_kz - v_gross);
    v_new_balance := v_profile.kz_balance + v_net;
    v_new_pos_shares := GREATEST(0, v_pos.shares - v_shares);
    v_new_pos_avg := CASE WHEN v_new_pos_shares > 0 THEN v_pos.avg_entry_kz ELSE 0 END;
  END IF;

  v_new_spot := private.kz_spot_price(v_new_supply);

  PERFORM set_config('app.kruz_trusted_profile_write', '1', true);
  UPDATE public.profiles
  SET kz_balance = ROUND(v_new_balance, 6), updated_at = now()
  WHERE id = v_uid;

  IF v_creator_fee > 0 AND v_post.author_id IS NOT NULL THEN
    UPDATE public.profiles
    SET kz_balance = ROUND(kz_balance + v_creator_fee, 6),
        lifetime_earned_kz = ROUND(lifetime_earned_kz + v_creator_fee, 6),
        updated_at = now()
    WHERE id = v_post.author_id;
  END IF;
  PERFORM set_config('app.kruz_trusted_profile_write', '0', true);

  IF v_new_pos_shares <= 0.000001 THEN
    DELETE FROM public.market_positions WHERE market_id = v_market.id AND user_id = v_uid;
  ELSE
    INSERT INTO public.market_positions (market_id, user_id, shares, avg_entry_kz, updated_at)
    VALUES (v_market.id, v_uid, v_new_pos_shares, v_new_pos_avg, now())
    ON CONFLICT (market_id, user_id)
    DO UPDATE SET shares = EXCLUDED.shares, avg_entry_kz = EXCLUDED.avg_entry_kz, updated_at = now();
  END IF;

  SELECT COUNT(*)::int INTO v_holders FROM public.market_positions WHERE market_id = v_market.id AND shares > 0.000001;

  UPDATE public.post_markets
  SET shares_supply = ROUND(v_new_supply, 6),
      reserve_kz = ROUND(v_new_reserve, 6),
      fees_paid_kz = ROUND(fees_paid_kz + v_total_fee, 6),
      creator_royalties_kz = ROUND(creator_royalties_kz + v_creator_fee, 6),
      protocol_fees_kz = ROUND(protocol_fees_kz + v_protocol_fee, 6),
      volume_kz = ROUND(volume_kz + v_gross, 6),
      holders_count = v_holders,
      heat_score = LEAST(100, heat_score + 2),
      updated_at = now()
  WHERE id = v_market.id;

  SELECT COALESCE(seq_no, 0), COALESCE(entry_hash, 'GENESIS')
    INTO v_prev_seq, v_prev_hash
  FROM public.market_trades
  WHERE market_id = v_market.id AND seq_no IS NOT NULL
  ORDER BY seq_no DESC
  LIMIT 1;

  v_next_seq := COALESCE(v_prev_seq, 0) + 1;
  v_prev_hash := COALESCE(NULLIF(v_prev_hash, ''), 'GENESIS');
  v_entry_hash := private.kz_trade_entry_hash(
    v_market.id, v_next_seq, v_prev_hash, v_uid, v_side,
    v_shares, v_gross, v_total_fee, v_new_spot
  );

  INSERT INTO public.market_trades (
    market_id, user_id, side, shares, kz_amount, fee_kz,
    creator_fee_kz, protocol_fee_kz, spot_after_kz,
    seq_no, prev_hash, entry_hash, idempotency_key
  ) VALUES (
    v_market.id, v_uid, v_side, ROUND(v_shares, 6), ROUND(v_gross, 6), ROUND(v_total_fee, 6),
    ROUND(v_creator_fee, 6), ROUND(v_protocol_fee, 6), ROUND(v_new_spot, 6),
    v_next_seq, v_prev_hash, v_entry_hash, v_idem
  ) RETURNING id INTO v_trade_id;

  v_author_label := COALESCE('@' || v_author_handle, v_market.ticker, 'post');

  PERFORM private.enqueue_kruz_notification(
    v_uid,
    NULL,
    'market_trade',
    CASE WHEN v_side = 'buy' THEN 'You bought ' || v_author_label || ' post shares' ELSE 'You sold ' || v_author_label || ' post shares' END,
    ROUND(v_shares, 2)::text || ' shares · ' || ROUND(v_gross, 2)::text || ' KZ (Spot ' || ROUND(v_new_spot, 2)::text || ' KZ)',
    'pulse',
    p_post_id,
    'kruz_account',
    jsonb_strip_nulls(jsonb_build_object(
      'tx_type', 'market_trade_' || v_side,
      'amount_kz', ROUND(v_gross, 2),
      'reference', v_trade_id::text,
      'market_id', v_market.id,
      'side', v_side,
      'shares', ROUND(v_shares, 4),
      'actor_name', 'You',
      'is_self_receipt', true,
      'author_handle', v_author_handle
    ))
  );

  IF v_creator_fee > 0 AND v_post.author_id IS NOT NULL AND v_post.author_id <> v_uid THEN
    v_trader_name := coalesce(nullif(v_profile.display_name, ''), '@' || v_profile.handle, 'Someone');
    PERFORM private.enqueue_kruz_notification(
      v_post.author_id,
      v_uid,
      'market_trade',
      v_trader_name || ' ' || CASE WHEN v_side = 'buy' THEN 'bought' ELSE 'sold' END || ' shares on your post',
      '+' || ROUND(v_creator_fee, 4)::text || ' KZ creator royalty earned (' || ROUND(v_gross, 2)::text || ' KZ ' || v_side || ')',
      'pulse',
      p_post_id,
      'kruz_account',
      jsonb_strip_nulls(jsonb_build_object(
        'tx_type', 'creator_royalty',
        'amount_kz', ROUND(v_creator_fee, 4),
        'reference', v_trade_id::text,
        'market_id', v_market.id,
        'side', v_side
      ))
    );
  END IF;

  RETURN jsonb_build_object(
    'replayed', false,
    'trade_id', v_trade_id,
    'market_id', v_market.id,
    'ticker', v_market.ticker,
    'seq_no', v_next_seq,
    'side', v_side,
    'shares', ROUND(v_shares, 4),
    'kz_amount', ROUND(v_gross, 2),
    'fee_kz', ROUND(v_total_fee, 4),
    'creator_fee_kz', ROUND(v_creator_fee, 4),
    'protocol_fee_kz', ROUND(v_protocol_fee, 4),
    'spot_after_kz', ROUND(v_new_spot, 4),
    'new_balance_kz', ROUND(v_new_balance, 2),
    'owned_shares', ROUND(v_new_pos_shares, 4),
    'holders_count', v_holders,
    'entry_hash', v_entry_hash
  );
END;
$function$;

-- 3. Update private.trg_notify_message: turn [KRUZ_GAME:<id>:<type>] into readable copy
CREATE OR REPLACE FUNCTION private.trg_notify_message()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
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
  v_att_kind text := coalesce(NEW.attachment ->> 'kind', '');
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
        WHEN NEW.media_type = 'image' THEN
          CASE WHEN v_raw_trim <> '' THEN 'Photo: ' || left(v_raw_trim, 90) ELSE 'Sent a photo' END
        WHEN NEW.media_type = 'video' THEN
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
            'sender_avatar_url', v_sender_avatar_url
          ))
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
        jsonb_build_object(
          'id', m.id,
          'sender_id', m.sender_id,
          'sender_name', coalesce(nullif(pr.display_name, ''), pr.handle, 'Someone'),
          'sender_handle', coalesce(pr.handle, ''),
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
              WHEN m.media_type = 'image' THEN
                CASE WHEN btrim(coalesce(m.body, '')) <> '' THEN 'Photo: ' || left(btrim(m.body), 90) ELSE 'Sent a photo' END
              WHEN m.media_type = 'video' THEN
                CASE WHEN btrim(coalesce(m.body, '')) <> '' THEN 'Video: ' || left(btrim(m.body), 90) ELSE 'Sent a video' END
              WHEN coalesce(m.attachment ->> 'kind', '') = 'location' THEN 'Shared a location: ' || left(coalesce(nullif(m.attachment ->> 'label', ''), 'Pin'), 80)
              WHEN coalesce(m.attachment ->> 'kind', '') = 'post' THEN 'Shared a post'
              ELSE coalesce(nullif(btrim(m.body), ''), 'Sent a message')
            END,
            120
          ),
          'created_at', m.created_at
        ) AS item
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
    'recent_messages', v_recent_messages
  ));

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

-- 4. Update public.register_login_session to dispatch login alerts on high-priority 'kruz_account' channel
CREATE OR REPLACE FUNCTION public.register_login_session(
  p_device_key text,
  p_platform text,
  p_device_name text,
  p_os_name text DEFAULT ''::text,
  p_os_version text DEFAULT ''::text,
  p_browser_or_app text DEFAULT ''::text,
  p_app_version text DEFAULT ''::text,
  p_ip_address text DEFAULT NULL::text,
  p_location_label text DEFAULT NULL::text,
  p_user_agent text DEFAULT NULL::text,
  p_is_new_login boolean DEFAULT true
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private', 'pg_temp'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_key text := left(btrim(coalesce(p_device_key,'')),128);
  v_plat text := lower(btrim(coalesce(p_platform,'unknown')));
  v_name text := left(coalesce(nullif(btrim(p_device_name),''),'Unknown device'),120);
  v_auth_sid_raw text := ''; v_auth_sid uuid := NULL;
  v_row public.user_device_sessions%ROWTYPE; v_os_label text; v_summary text;
BEGIN
  IF v_uid IS NULL THEN RETURN jsonb_build_object('ok',false,'error','Authentication required'); END IF;
  IF v_key = '' THEN RETURN jsonb_build_object('ok',false,'error','Missing device key'); END IF;
  IF v_plat NOT IN ('android','ios','web','desktop','unknown') THEN v_plat := 'unknown'; END IF;
  BEGIN
    v_auth_sid_raw := coalesce((SELECT auth.jwt())->>'session_id','');
    IF v_auth_sid_raw ~ '^[0-9a-fA-F-]{36}$' THEN v_auth_sid := v_auth_sid_raw::uuid; END IF;
  EXCEPTION WHEN OTHERS THEN v_auth_sid := NULL; END;
  INSERT INTO public.user_device_sessions (
    user_id, device_key, auth_session_id, platform, device_name, os_name, os_version,
    browser_or_app, app_version, ip_address, location_label, user_agent, status, verified_by_user,
    verified_at, login_count, last_active_at, revoked_at, revoked_reason
  ) VALUES (
    v_uid, v_key, v_auth_sid, v_plat, v_name, left(btrim(coalesce(p_os_name,'')),60),
    left(btrim(coalesce(p_os_version,'')),40), left(btrim(coalesce(p_browser_or_app,'')),80),
    left(btrim(coalesce(p_app_version,'')),40), NULLIF(left(btrim(coalesce(p_ip_address,'')),64),''),
    NULLIF(left(btrim(coalesce(p_location_label,'')),120),''), NULLIF(left(btrim(coalesce(p_user_agent,'')),360),''),
    'active', false, NULL, 1, now(), NULL, NULL
  )
  ON CONFLICT (user_id, device_key) DO UPDATE SET
    auth_session_id = coalesce(EXCLUDED.auth_session_id, public.user_device_sessions.auth_session_id),
    platform = EXCLUDED.platform, device_name = EXCLUDED.device_name,
    os_name = CASE WHEN EXCLUDED.os_name<>'' THEN EXCLUDED.os_name ELSE public.user_device_sessions.os_name END,
    os_version = CASE WHEN EXCLUDED.os_version<>'' THEN EXCLUDED.os_version ELSE public.user_device_sessions.os_version END,
    browser_or_app = CASE WHEN EXCLUDED.browser_or_app<>'' THEN EXCLUDED.browser_or_app ELSE public.user_device_sessions.browser_or_app END,
    app_version = CASE WHEN EXCLUDED.app_version<>'' THEN EXCLUDED.app_version ELSE public.user_device_sessions.app_version END,
    ip_address = coalesce(EXCLUDED.ip_address, public.user_device_sessions.ip_address),
    location_label = coalesce(EXCLUDED.location_label, public.user_device_sessions.location_label),
    user_agent = coalesce(EXCLUDED.user_agent, public.user_device_sessions.user_agent),
    status = 'active', revoked_at = NULL, revoked_reason = NULL,
    verified_by_user = CASE WHEN p_is_new_login THEN false ELSE public.user_device_sessions.verified_by_user END,
    verified_at = CASE WHEN p_is_new_login THEN NULL ELSE public.user_device_sessions.verified_at END,
    login_count = CASE WHEN p_is_new_login THEN public.user_device_sessions.login_count + 1 ELSE public.user_device_sessions.login_count END,
    last_active_at = now()
  RETURNING * INTO v_row;
  IF coalesce(p_is_new_login, false) THEN
    v_os_label := btrim(v_row.os_name || ' ' || v_row.os_version);
    v_summary := v_row.device_name || CASE WHEN v_os_label<>'' THEN ' · ' || v_os_label ELSE '' END || CASE WHEN coalesce(v_row.location_label,'')<>'' THEN ' · ' || v_row.location_label ELSE '' END;
    PERFORM private.enqueue_kruz_notification(
      v_uid, NULL, 'login_alert',
      'New login to your Kruz account',
      left(v_summary, 180),
      'settings', NULL, 'kruz_account',
      jsonb_strip_nulls(jsonb_build_object(
        'session_id', v_row.id, 'device_key', v_row.device_key,
        'device_name', v_row.device_name, 'platform', v_row.platform,
        'os_name', v_row.os_name, 'os_version', v_row.os_version,
        'browser_or_app', v_row.browser_or_app, 'app_version', v_row.app_version,
        'ip_address', v_row.ip_address, 'location_label', v_row.location_label,
        'login_at', now(), 'resolution', 'pending'
      ))
    );
  END IF;
  RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_row));
END;
$function$;

-- 5. Instant rematch / restart RPC for active or finished game sessions
CREATE OR REPLACE FUNCTION public.restart_game_session(
  p_session_id uuid,
  p_initial_board jsonb
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_row public.game_sessions%ROWTYPE;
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

  UPDATE public.game_sessions
  SET board_state = coalesce(p_initial_board, '{}'::jsonb),
      status = 'active',
      current_turn_user_id = v_row.host_id,
      winner_id = NULL,
      result_reason = NULL,
      draw_offered_by = NULL,
      move_count = 0,
      turn_started_at = now(),
      updated_at = now()
  WHERE id = p_session_id
  RETURNING * INTO v_row;

  RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_row));
END;
$function$;

REVOKE ALL ON FUNCTION public.restart_game_session(uuid, jsonb) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.restart_game_session(uuid, jsonb) TO authenticated;

-- 6. Clean up legacy '$' ticker strings & raw [KRUZ_GAME:...] bodies in existing notifications
UPDATE public.notifications
SET title = regexp_replace(
      regexp_replace(
        regexp_replace(title, '^Bought \$([A-Z0-9]+) shares$', 'You bought \1 post shares'),
        '^Sold \$([A-Z0-9]+) shares$', 'You sold \1 post shares'
      ),
      '\(\$([A-Z0-9]+)\)', '(\1)'
    ),
    metadata = CASE
      WHEN coalesce(metadata->>'actor_name', '') = 'Post Market'
        THEN jsonb_set(metadata, '{actor_name}', '"You"'::jsonb)
      ELSE metadata
    END
WHERE kind = 'market_trade'
  AND (title LIKE '%$%' OR coalesce(metadata->>'actor_name', '') = 'Post Market');

UPDATE public.notifications
SET body = CASE lower(split_part(btrim(btrim(body), '[]'), ':', 3))
  WHEN 'chess' THEN 'Challenged you to a 3D Chess match'
  WHEN 'checkers' THEN 'Challenged you to Checkers'
  WHEN 'connect4' THEN 'Challenged you to Connect 4'
  WHEN 'tictactoe' THEN 'Challenged you to Tic-Tac-Toe'
  ELSE 'Sent a Campus Game challenge'
END
WHERE kind = 'message'
  AND btrim(body) ~ '^\[KRUZ_GAME:[0-9a-fA-F-]+:[a-z0-9_]+\]$';
