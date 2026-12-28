-- Kruz v69: DM Privacy Controls & Message Requests
-- Combines X, Instagram/Threads, Discord, Reddit, TikTok, and Telegram best practices
-- tailored to Kruz's campus & creator ecosystem.

-- 1. Profile DM privacy columns
ALTER TABLE public.profiles
  ADD COLUMN IF NOT EXISTS dm_policy text NOT NULL DEFAULT 'everyone',
  ADD COLUMN IF NOT EXISTS dm_min_account_age_days integer NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS dm_route_non_mutuals_to_requests boolean NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS dm_allow_media_in_requests boolean NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS dm_read_receipts_in_requests boolean NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS dm_allow_group_invites text NOT NULL DEFAULT 'following';

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'profiles_dm_policy_check') THEN
    ALTER TABLE public.profiles
      ADD CONSTRAINT profiles_dm_policy_check
      CHECK (dm_policy IN ('everyone','verified','campus','following','mutuals','subscribers','nobody'));
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'profiles_dm_min_age_check') THEN
    ALTER TABLE public.profiles
      ADD CONSTRAINT profiles_dm_min_age_check
      CHECK (dm_min_account_age_days IN (0, 7, 30));
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'profiles_dm_group_invites_check') THEN
    ALTER TABLE public.profiles
      ADD CONSTRAINT profiles_dm_group_invites_check
      CHECK (dm_allow_group_invites IN ('everyone','following','mutuals','nobody'));
  END IF;
END;
$$;

-- 2. Conversation member request state columns + partial index
ALTER TABLE public.conversation_members
  ADD COLUMN IF NOT EXISTS request_status text NOT NULL DEFAULT 'accepted',
  ADD COLUMN IF NOT EXISTS dm_request_reason text,
  ADD COLUMN IF NOT EXISTS request_updated_at timestamptz;

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'conv_members_request_status_check') THEN
    ALTER TABLE public.conversation_members
      ADD CONSTRAINT conv_members_request_status_check
      CHECK (request_status IN ('accepted','pending','declined','blocked'));
  END IF;
END;
$$;

CREATE INDEX IF NOT EXISTS idx_conv_members_user_request_status
  ON public.conversation_members (user_id, request_status, conversation_id)
  WHERE request_status IN ('pending', 'declined');

-- 3. Private helper: evaluate whether p_sender can DM p_recipient
CREATE OR REPLACE FUNCTION private.can_message_user(
  p_sender uuid,
  p_recipient uuid,
  p_is_existing_accepted boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_sender public.profiles%rowtype;
  v_recip public.profiles%rowtype;
  v_recip_follows_sender boolean := false;
  v_sender_follows_recip boolean := false;
  v_mutual boolean := false;
  v_same_campus boolean := false;
  v_is_verified boolean := false;
  v_is_subscriber boolean := false;
  v_reason_tag text := 'not_following';
BEGIN
  IF p_sender IS NULL OR p_recipient IS NULL OR p_sender = p_recipient THEN
    RETURN jsonb_build_object(
      'allowed', false, 'access', 'restricted', 'route', 'blocked',
      'code', 'invalid_recipient', 'reason_tag', NULL
    );
  END IF;

  -- Block check in either direction
  IF EXISTS (
    SELECT 1 FROM public.user_blocks ub
    WHERE (ub.blocker_id = p_sender AND ub.blocked_id = p_recipient)
       OR (ub.blocker_id = p_recipient AND ub.blocked_id = p_sender)
  ) THEN
    RETURN jsonb_build_object(
      'allowed', false, 'access', 'restricted', 'route', 'blocked',
      'code', 'dm_blocked', 'reason_tag', NULL
    );
  END IF;

  SELECT * INTO v_sender FROM public.profiles WHERE id = p_sender;
  SELECT * INTO v_recip FROM public.profiles WHERE id = p_recipient;

  IF NOT FOUND OR v_sender.id IS NULL THEN
    RETURN jsonb_build_object(
      'allowed', false, 'access', 'restricted', 'route', 'blocked',
      'code', 'account_unavailable', 'reason_tag', NULL
    );
  END IF;

  IF coalesce(v_recip.is_banned, false) OR v_recip.account_status = 'suspended' THEN
    RETURN jsonb_build_object(
      'allowed', false, 'access', 'restricted', 'route', 'blocked',
      'code', 'account_unavailable', 'reason_tag', NULL
    );
  END IF;

  -- Existing accepted DM threads stay open unless explicitly blocked
  IF coalesce(p_is_existing_accepted, false) THEN
    RETURN jsonb_build_object(
      'allowed', true, 'access', 'direct', 'route', 'accepted',
      'code', 'ok', 'reason_tag', NULL
    );
  END IF;

  -- Trusted P2P wallet transfer receipt bypass (transaction-local GUC set only by send_wallet_p2p)
  IF coalesce(current_setting('app.kruz_trusted_p2p_dm', true), '') = '1' THEN
    RETURN jsonb_build_object(
      'allowed', true, 'access', 'direct', 'route', 'accepted',
      'code', 'ok', 'reason_tag', NULL
    );
  END IF;

  v_recip_follows_sender := EXISTS (
    SELECT 1 FROM public.follows f WHERE f.follower_id = p_recipient AND f.followee_id = p_sender
  );
  v_sender_follows_recip := EXISTS (
    SELECT 1 FROM public.follows f WHERE f.follower_id = p_sender AND f.followee_id = p_recipient
  );
  v_mutual := v_recip_follows_sender AND v_sender_follows_recip;

  v_is_verified := coalesce(v_sender.account_tier, 'free') <> 'free';
  v_same_campus := (
    nullif(btrim(coalesce(v_recip.campus, '')), '') IS NOT NULL
    AND lower(btrim(v_recip.campus)) = lower(btrim(coalesce(v_sender.campus, '')))
  );
  v_is_subscriber := EXISTS (
    SELECT 1 FROM public.creator_subscriptions cs
    WHERE cs.creator_id = p_recipient
      AND cs.subscriber_id = p_sender
      AND cs.status = 'active'
      AND (cs.expires_at IS NULL OR cs.expires_at > now())
  );

  -- Account age anti-throwaway filter (skipped if recipient follows sender)
  IF NOT v_recip_follows_sender
     AND coalesce(v_recip.dm_min_account_age_days, 0) > 0
     AND (now() - v_sender.created_at) < make_interval(days => v_recip.dm_min_account_age_days) THEN
    RETURN jsonb_build_object(
      'allowed', false, 'access', 'restricted', 'route', 'blocked',
      'code', 'dm_account_too_new', 'reason_tag', NULL
    );
  END IF;

  -- Evaluate dm_policy
  CASE coalesce(v_recip.dm_policy, 'everyone')
    WHEN 'nobody' THEN
      RETURN jsonb_build_object(
        'allowed', false, 'access', 'restricted', 'route', 'blocked',
        'code', 'dm_closed', 'reason_tag', NULL
      );
    WHEN 'mutuals' THEN
      IF NOT v_mutual THEN
        RETURN jsonb_build_object(
          'allowed', false, 'access', 'restricted', 'route', 'blocked',
          'code', 'dm_policy_mutuals', 'reason_tag', NULL
        );
      END IF;
    WHEN 'following' THEN
      IF NOT v_recip_follows_sender THEN
        RETURN jsonb_build_object(
          'allowed', false, 'access', 'restricted', 'route', 'blocked',
          'code', 'dm_policy_following', 'reason_tag', NULL
        );
      END IF;
    WHEN 'verified' THEN
      IF NOT (v_is_verified OR v_recip_follows_sender) THEN
        RETURN jsonb_build_object(
          'allowed', false, 'access', 'restricted', 'route', 'blocked',
          'code', 'dm_policy_verified', 'reason_tag', NULL
        );
      END IF;
    WHEN 'campus' THEN
      IF NOT (v_same_campus OR v_recip_follows_sender) THEN
        RETURN jsonb_build_object(
          'allowed', false, 'access', 'restricted', 'route', 'blocked',
          'code', 'dm_policy_campus', 'reason_tag', NULL
        );
      END IF;
    WHEN 'subscribers' THEN
      IF NOT (v_is_subscriber OR v_recip_follows_sender) THEN
        RETURN jsonb_build_object(
          'allowed', false, 'access', 'restricted', 'route', 'blocked',
          'code', 'dm_policy_subscribers', 'reason_tag', NULL
        );
      END IF;
    ELSE
      -- 'everyone'
      NULL;
  END CASE;

  IF v_is_subscriber THEN
    v_reason_tag := 'subscriber';
  ELSIF v_is_verified THEN
    v_reason_tag := 'verified_sender';
  ELSIF v_same_campus THEN
    v_reason_tag := 'campus_match';
  ELSE
    v_reason_tag := 'not_following';
  END IF;

  -- Non-mutuals route to Message Requests when recipient has filtering enabled
  IF NOT v_recip_follows_sender AND coalesce(v_recip.dm_route_non_mutuals_to_requests, true) THEN
    RETURN jsonb_build_object(
      'allowed', true, 'access', 'request', 'route', 'pending',
      'code', 'ok', 'reason_tag', v_reason_tag
    );
  END IF;

  RETURN jsonb_build_object(
    'allowed', true, 'access', 'direct', 'route', 'accepted',
    'code', 'ok', 'reason_tag', NULL
  );
END;
$$;

REVOKE ALL ON FUNCTION private.can_message_user(uuid, uuid, boolean) FROM PUBLIC, anon, authenticated;

-- 4. Guard direct client tampering with conversation_members.request_status
CREATE OR REPLACE FUNCTION private.trg_guard_conv_member_request_status()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF (
    NEW.request_status IS DISTINCT FROM OLD.request_status
    OR NEW.dm_request_reason IS DISTINCT FROM OLD.dm_request_reason
    OR NEW.request_updated_at IS DISTINCT FROM OLD.request_updated_at
  ) AND coalesce(current_setting('app.kruz_allow_req_status', true), '') <> '1' THEN
    RAISE EXCEPTION 'Message request status can only be changed through the app action.';
  END IF;
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_guard_conv_member_request_status ON public.conversation_members;
CREATE TRIGGER trg_guard_conv_member_request_status
  BEFORE UPDATE ON public.conversation_members
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_guard_conv_member_request_status();

-- 5. Enforce DM privacy, blocks, declined state, request media gating, and auto-accept on reply
CREATE OR REPLACE FUNCTION private.trg_enforce_dm_privacy()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_conv_kind text;
  v_other_id uuid;
  v_other_status text;
  v_sender_status text;
  v_allow_media boolean := false;
BEGIN
  IF NEW.unsent_at IS NOT NULL THEN
    RETURN NEW;
  END IF;

  -- Skip check for trusted P2P transfer receipt messages
  IF coalesce(current_setting('app.kruz_trusted_p2p_dm', true), '') = '1'
     OR coalesce(NEW.attachment ->> 'kind', '') = 'wallet_transfer' THEN
    RETURN NEW;
  END IF;

  SELECT kind INTO v_conv_kind FROM public.conversations WHERE id = NEW.conversation_id;
  IF v_conv_kind <> 'dm' THEN
    RETURN NEW;
  END IF;

  SELECT user_id, request_status INTO v_other_id, v_other_status
    FROM public.conversation_members
   WHERE conversation_id = NEW.conversation_id
     AND user_id <> NEW.sender_id
   LIMIT 1;

  IF v_other_id IS NULL THEN
    RETURN NEW;
  END IF;

  SELECT request_status INTO v_sender_status
    FROM public.conversation_members
   WHERE conversation_id = NEW.conversation_id
     AND user_id = NEW.sender_id
   LIMIT 1;

  -- Block check either direction
  IF EXISTS (
    SELECT 1 FROM public.user_blocks ub
    WHERE (ub.blocker_id = NEW.sender_id AND ub.blocked_id = v_other_id)
       OR (ub.blocker_id = v_other_id AND ub.blocked_id = NEW.sender_id)
  ) THEN
    RAISE EXCEPTION 'dm_blocked';
  END IF;

  -- Declined or blocked request thread
  IF v_other_status IN ('declined', 'blocked') THEN
    RAISE EXCEPTION 'dm_closed';
  END IF;

  -- Auto-accept when recipient replies to a pending message request
  IF v_sender_status = 'pending' THEN
    PERFORM set_config('app.kruz_allow_req_status', '1', true);
    UPDATE public.conversation_members
       SET request_status = 'accepted',
           request_updated_at = now()
     WHERE conversation_id = NEW.conversation_id
       AND user_id = NEW.sender_id
       AND request_status = 'pending';
    PERFORM set_config('app.kruz_allow_req_status', '', true);
  END IF;

  -- Enforce media restriction while recipient hasn't accepted yet
  IF v_other_status = 'pending'
     AND (
       nullif(btrim(coalesce(NEW.media_url, '')), '') IS NOT NULL
       OR coalesce(NEW.is_voice_note, false)
       OR coalesce(NEW.media_type, '') IN ('image', 'video', 'audio')
     ) THEN
    SELECT coalesce(dm_allow_media_in_requests, false)
      INTO v_allow_media
      FROM public.profiles
     WHERE id = v_other_id;
    IF NOT v_allow_media THEN
      RAISE EXCEPTION 'dm_request_media_disabled';
    END IF;
  END IF;

  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_enforce_dm_privacy ON public.messages;
CREATE TRIGGER trg_enforce_dm_privacy
  BEFORE INSERT ON public.messages
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_enforce_dm_privacy();

-- 6. Update start_or_get_dm to enforce policy & assign initial request_status
CREATE OR REPLACE FUNCTION public.start_or_get_dm(p_other_user_id uuid)
RETURNS uuid
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_conv_id uuid;
  v_existing_other_status text;
  v_check jsonb;
  v_route text;
  v_reason text;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF p_other_user_id IS NULL OR p_other_user_id = v_uid THEN
    RAISE EXCEPTION 'invalid_recipient';
  END IF;

  SELECT c.id, m2.request_status
    INTO v_conv_id, v_existing_other_status
    FROM public.conversations c
    JOIN public.conversation_members m1 ON m1.conversation_id = c.id AND m1.user_id = v_uid
    JOIN public.conversation_members m2 ON m2.conversation_id = c.id AND m2.user_id = p_other_user_id
   WHERE c.kind = 'dm'
   LIMIT 1;

  IF v_conv_id IS NOT NULL THEN
    v_check := private.can_message_user(
      v_uid,
      p_other_user_id,
      coalesce(v_existing_other_status, 'accepted') = 'accepted'
    );
    IF NOT coalesce((v_check ->> 'allowed')::boolean, false) THEN
      RAISE EXCEPTION '%', coalesce(v_check ->> 'code', 'dm_closed');
    END IF;
    RETURN v_conv_id;
  END IF;

  v_check := private.can_message_user(v_uid, p_other_user_id, false);
  IF NOT coalesce((v_check ->> 'allowed')::boolean, false) THEN
    RAISE EXCEPTION '%', coalesce(v_check ->> 'code', 'dm_closed');
  END IF;

  v_route := coalesce(v_check ->> 'route', 'accepted');
  v_reason := v_check ->> 'reason_tag';

  INSERT INTO public.conversations (kind, created_by)
  VALUES ('dm', v_uid)
  RETURNING id INTO v_conv_id;

  INSERT INTO public.conversation_members (conversation_id, user_id, request_status, request_updated_at)
  VALUES (v_conv_id, v_uid, 'accepted', now());

  INSERT INTO public.conversation_members (conversation_id, user_id, request_status, dm_request_reason, request_updated_at)
  VALUES (
    v_conv_id,
    p_other_user_id,
    CASE WHEN v_route = 'pending' THEN 'pending' ELSE 'accepted' END,
    CASE WHEN v_route = 'pending' THEN v_reason ELSE NULL END,
    now()
  );

  RETURN v_conv_id;
END;
$$;

-- 7. Update send_wallet_p2p to set transaction-local trusted flag around DM creation & receipt insert
CREATE OR REPLACE FUNCTION public.send_wallet_p2p(
  p_recipient_handle text,
  p_amount_kobo bigint,
  p_note text DEFAULT ''::text,
  p_pin text DEFAULT ''::text,
  p_conversation_id uuid DEFAULT NULL::uuid
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_cfg public.monetization_config%rowtype;
  v_sender public.profiles%rowtype;
  v_recip public.profiles%rowtype;
  v_clean_handle text := lower(regexp_replace(btrim(coalesce(p_recipient_handle, '')), '^@+', ''));
  v_note text := left(btrim(coalesce(p_note, '')), 140);
  v_avail bigint := 0;
  v_today_sent bigint := 0;
  v_ref text;
  v_conv_id uuid := p_conversation_id;
  v_msg_id uuid;
  v_tx_id uuid;
  v_sender_name text;
  v_recip_name text;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;
  IF NOT v_cfg.p2p_transfers_enabled THEN
    RAISE EXCEPTION 'In-app wallet transfers are temporarily paused';
  END IF;

  IF p_amount_kobo IS NULL OR p_amount_kobo < v_cfg.p2p_min_kobo THEN
    RAISE EXCEPTION 'Minimum transfer is ₦%', (v_cfg.p2p_min_kobo / 100);
  END IF;
  IF p_amount_kobo > v_cfg.p2p_max_tx_kobo THEN
    RAISE EXCEPTION 'Maximum per transfer is ₦%', (v_cfg.p2p_max_tx_kobo / 100);
  END IF;

  SELECT * INTO v_recip FROM public.profiles WHERE lower(handle) = v_clean_handle LIMIT 1;
  IF NOT FOUND THEN RAISE EXCEPTION 'User @% not found', v_clean_handle; END IF;
  IF v_recip.id = v_uid THEN RAISE EXCEPTION 'You cannot send money to yourself'; END IF;
  IF coalesce(v_recip.is_banned, false) THEN RAISE EXCEPTION 'Recipient account cannot receive transfers'; END IF;

  PERFORM private.assert_wallet_pin(v_uid, p_pin);

  PERFORM 1 FROM public.profiles WHERE id = least(v_uid, v_recip.id) FOR UPDATE;
  PERFORM 1 FROM public.profiles WHERE id = greatest(v_uid, v_recip.id) FOR UPDATE;

  SELECT * INTO v_sender FROM public.profiles WHERE id = v_uid;
  IF coalesce(v_sender.is_banned, false) THEN RAISE EXCEPTION 'Account suspended'; END IF;

  PERFORM private.mature_user_earnings(v_uid);

  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_avail
  FROM public.creator_earnings_ledger
  WHERE user_id = v_uid AND status = 'available';

  IF p_amount_kobo > v_avail THEN
    RAISE EXCEPTION 'Insufficient Cash Wallet balance';
  END IF;

  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_today_sent
  FROM public.wallet_p2p_transfers
  WHERE sender_id = v_uid AND created_at >= (now() AT TIME ZONE 'UTC')::date;

  IF v_today_sent + p_amount_kobo > v_cfg.p2p_daily_limit_kobo THEN
    RAISE EXCEPTION 'Daily P2P transfer limit reached (₦%)', (v_cfg.p2p_daily_limit_kobo / 100);
  END IF;

  v_ref := 'kp2p_' || replace(gen_random_uuid()::text, '-', '');
  v_sender_name := coalesce(nullif(v_sender.display_name, ''), '@' || v_sender.handle);
  v_recip_name := coalesce(nullif(v_recip.display_name, ''), '@' || v_recip.handle);

  INSERT INTO public.creator_earnings_ledger (
    user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata
  ) VALUES (
    v_uid, 'p2p_sent', -p_amount_kobo, 'available', now(), 'p2p_out:' || v_ref,
    'Sent to @' || v_recip.handle,
    coalesce(nullif(v_note, ''), 'Instant Kruz Wallet transfer'),
    jsonb_build_object('reference', v_ref, 'recipient_id', v_recip.id, 'recipient_handle', v_recip.handle)
  );

  INSERT INTO public.creator_earnings_ledger (
    user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata
  ) VALUES (
    v_recip.id, 'p2p_received', p_amount_kobo, 'available', now(), 'p2p_in:' || v_ref,
    'Received from @' || v_sender.handle,
    coalesce(nullif(v_note, ''), 'Instant Kruz Wallet transfer'),
    jsonb_build_object('reference', v_ref, 'sender_id', v_uid, 'sender_handle', v_sender.handle)
  );

  PERFORM set_config('app.kruz_trusted_p2p_dm', '1', true);
  IF v_conv_id IS NULL THEN
    v_conv_id := public.start_or_get_dm(v_recip.id);
  ELSE
    IF NOT EXISTS (
      SELECT 1 FROM public.conversation_members
       WHERE conversation_id = v_conv_id AND user_id = v_uid
    ) OR NOT EXISTS (
      SELECT 1 FROM public.conversation_members
       WHERE conversation_id = v_conv_id AND user_id = v_recip.id
    ) THEN
      PERFORM set_config('app.kruz_trusted_p2p_dm', '', true);
      RAISE EXCEPTION 'Invalid conversation for this transfer';
    END IF;
  END IF;

  PERFORM set_config('app.kruz_skip_msg_notify', '1', true);
  INSERT INTO public.messages (conversation_id, sender_id, body, attachment, status)
  VALUES (
    v_conv_id,
    v_uid,
    'Sent ₦' || to_char(p_amount_kobo / 100.0, 'FM999,999,990.00') || CASE WHEN v_note <> '' THEN ' · ' || v_note ELSE '' END,
    jsonb_build_object(
      'kind', 'wallet_transfer',
      'reference', v_ref,
      'amount_kobo', p_amount_kobo,
      'note', v_note,
      'sender_id', v_uid,
      'sender_handle', v_sender.handle,
      'sender_name', v_sender_name,
      'recipient_id', v_recip.id,
      'recipient_handle', v_recip.handle,
      'recipient_name', v_recip_name
    ),
    'sent'
  ) RETURNING id INTO v_msg_id;
  PERFORM set_config('app.kruz_skip_msg_notify', '0', true);
  PERFORM set_config('app.kruz_trusted_p2p_dm', '', true);

  INSERT INTO public.wallet_p2p_transfers (
    reference, sender_id, recipient_id, amount_kobo, note, conversation_id, message_id
  ) VALUES (
    v_ref, v_uid, v_recip.id, p_amount_kobo, v_note, v_conv_id, v_msg_id
  ) RETURNING id INTO v_tx_id;

  PERFORM private.enqueue_kruz_notification(
    v_recip.id,
    v_uid,
    'transfer',
    v_sender_name || ' sent you ₦' || to_char(p_amount_kobo / 100.0, 'FM999,999,990.00'),
    coalesce(nullif(v_note, ''), 'Added instantly to your Kruz Cash Wallet.'),
    'wallet',
    NULL,
    'kruz_account',
    jsonb_strip_nulls(jsonb_build_object(
      'tx_type', 'p2p_received',
      'amount_kobo', p_amount_kobo,
      'reference', v_ref,
      'conversation_id', v_conv_id
    ))
  );

  PERFORM private.enqueue_kruz_notification(
    v_uid,
    NULL,
    'transfer',
    'Sent ₦' || to_char(p_amount_kobo / 100.0, 'FM999,999,990.00') || ' to ' || v_recip_name,
    coalesce(nullif(v_note, ''), 'Delivered instantly to @' || v_recip.handle || '.'),
    'wallet',
    NULL,
    'kruz_account',
    jsonb_strip_nulls(jsonb_build_object(
      'tx_type', 'p2p_sent',
      'amount_kobo', p_amount_kobo,
      'reference', v_ref,
      'conversation_id', v_conv_id,
      'actor_name', v_recip_name,
      'actor_handle', v_recip.handle,
      'actor_avatar_url', nullif(v_recip.avatar_url, '')
    ))
  );

  RETURN jsonb_build_object(
    'ok', true,
    'id', v_tx_id,
    'reference', v_ref,
    'amount_kobo', p_amount_kobo,
    'conversation_id', v_conv_id,
    'message_id', v_msg_id,
    'new_available_kobo', greatest(0, v_avail - p_amount_kobo)
  );
END;
$$;

-- 8. Update unread & notification triggers for pending/declined/blocked requests
CREATE OR REPLACE FUNCTION private.trg_messages_increment_unread()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF NEW.unsent_at IS NOT NULL THEN
    RETURN NEW;
  END IF;

  UPDATE public.conversation_members
  SET unread_count = COALESCE(unread_count, 0) + 1
  WHERE conversation_id = NEW.conversation_id
    AND user_id <> NEW.sender_id
    AND coalesce(request_status, 'accepted') = 'accepted';

  UPDATE public.conversations
  SET updated_at = now()
  WHERE id = NEW.conversation_id;

  RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION private.trg_notify_message()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_conv_kind text := 'dm';
  v_group_title text;
  v_group_avatar_url text;
  v_sender_name text;
  v_sender_handle text;
  v_sender_avatar_url text;
  v_sender_is_square boolean := false;
  v_body text;
  v_is_story boolean := NEW.story_reply IS NOT NULL;
  v_att_kind text := coalesce(NEW.attachment ->> 'kind', '');
  v_recent_messages jsonb := '[]'::jsonb;
  v_title text;
  v_notif_body text;
  v_member record;
  v_extra jsonb;
  v_msg_count int := 0;
BEGIN
  IF NEW.unsent_at IS NOT NULL THEN
    RETURN NEW;
  END IF;

  IF coalesce(current_setting('app.kruz_skip_msg_notify', true), '') = '1'
     OR v_att_kind = 'wallet_transfer' THEN
    RETURN NEW;
  END IF;

  SELECT coalesce(kind, 'dm'), nullif(btrim(title), ''), nullif(avatar_url, '')
    INTO v_conv_kind, v_group_title, v_group_avatar_url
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

  v_body := left(
    CASE
      WHEN v_is_story THEN 'Replied to your story: ' || left(coalesce(nullif(btrim(NEW.body), ''), '🔥'), 90)
      WHEN coalesce(NEW.is_voice_note, false) THEN 'Sent a voice note (' || coalesce(nullif(NEW.voice_duration, ''), '0:05') || ')'
      WHEN NEW.media_type = 'image' THEN
        CASE WHEN btrim(coalesce(NEW.body, '')) <> '' THEN 'Photo: ' || left(btrim(NEW.body), 90) ELSE 'Sent a photo' END
      WHEN NEW.media_type = 'video' THEN
        CASE WHEN btrim(coalesce(NEW.body, '')) <> '' THEN 'Video: ' || left(btrim(NEW.body), 90) ELSE 'Sent a video' END
      WHEN v_att_kind = 'location' THEN 'Shared a location: ' || left(coalesce(nullif(NEW.attachment ->> 'label', ''), 'Pin'), 80)
      WHEN v_att_kind = 'post' THEN 'Shared a post'
      ELSE coalesce(nullif(btrim(NEW.body), ''), 'Sent a message')
    END,
    120
  );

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
      -- Quiet single notification on the first message of a pending request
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
$$;

-- 9. Respect read-receipt suppression on pending requests
CREATE OR REPLACE FUNCTION public.mark_conversation_messages_read(p_conversation_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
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

  UPDATE public.conversation_members
     SET unread_count = 0, last_read_at = now()
   WHERE conversation_id = p_conversation_id AND user_id = v_uid;

  IF v_req_status = 'pending' THEN
    SELECT coalesce(dm_read_receipts_in_requests, false)
      INTO v_send_receipts
      FROM public.profiles
     WHERE id = v_uid;
    IF NOT v_send_receipts THEN
      RETURN jsonb_build_object('ok', true, 'receipts_suppressed', true);
    END IF;
  END IF;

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

-- 10. Expose derived dm_access in get_profile_relationship (without leaking raw settings)
CREATE OR REPLACE FUNCTION public.get_profile_relationship(p_target_handle text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean text := lower(btrim(regexp_replace(coalesce(p_target_handle, ''), '^@', '')));
  v_target record;
  v_eff_status text := 'active';
  v_is_following boolean := false;
  v_follows_me boolean := false;
  v_notif_mode text := 'off';
  v_followers int := 0;
  v_following int := 0;
  v_dm_check jsonb;
  v_dm_access text := 'direct';
  v_dm_reason_code text := 'ok';
  v_is_blocked boolean := false;
  v_blocked_by_me boolean := false;
  v_existing_accepted boolean := false;
BEGIN
  SELECT id, followers_count, following_count, account_status, is_banned, restricted_until, restricted_features
    INTO v_target FROM public.profiles WHERE lower(handle) = v_clean LIMIT 1;
  IF NOT FOUND THEN
    RETURN jsonb_build_object(
      'found', false, 'following', false, 'follows_me', false, 'notif_mode', 'off',
      'followers_count', 0, 'following_count', 0, 'account_status', 'active', 'is_banned', false,
      'restricted_until', NULL, 'restricted_features', '[]'::jsonb,
      'dm_access', 'restricted', 'dm_reason_code', 'account_unavailable',
      'is_blocked', false, 'blocked_by_me', false
    );
  END IF;

  v_eff_status := CASE
    WHEN coalesce(v_target.is_banned, false) OR v_target.account_status = 'suspended' THEN 'suspended'
    WHEN v_target.account_status = 'restricted' AND (v_target.restricted_until IS NULL OR v_target.restricted_until > now()) THEN 'restricted'
    ELSE 'active' END;

  IF v_eff_status = 'suspended' THEN
    RETURN jsonb_build_object(
      'found', true, 'target_id', v_target.id, 'following', false, 'follows_me', false,
      'notif_mode', 'off', 'followers_count', 0, 'following_count', 0, 'account_status', 'suspended',
      'is_banned', true, 'restricted_until', NULL, 'restricted_features', '[]'::jsonb,
      'dm_access', 'restricted', 'dm_reason_code', 'account_unavailable',
      'is_blocked', false, 'blocked_by_me', false
    );
  END IF;

  SELECT count(*)::int INTO v_followers FROM public.follows WHERE followee_id = v_target.id;
  SELECT count(*)::int INTO v_following FROM public.follows WHERE follower_id = v_target.id;

  IF v_uid IS NOT NULL THEN
    v_is_following := EXISTS (SELECT 1 FROM public.follows WHERE follower_id = v_uid AND followee_id = v_target.id);
    v_follows_me := EXISTS (SELECT 1 FROM public.follows WHERE follower_id = v_target.id AND followee_id = v_uid);
    SELECT coalesce(mode, 'all_posts') INTO v_notif_mode FROM public.post_notification_subscriptions
      WHERE subscriber_id = v_uid AND author_id = v_target.id LIMIT 1;
    IF NOT FOUND THEN v_notif_mode := 'off'; END IF;

    v_blocked_by_me := EXISTS (
      SELECT 1 FROM public.user_blocks ub WHERE ub.blocker_id = v_uid AND ub.blocked_id = v_target.id
    );
    v_is_blocked := v_blocked_by_me OR EXISTS (
      SELECT 1 FROM public.user_blocks ub WHERE ub.blocker_id = v_target.id AND ub.blocked_id = v_uid
    );

    IF v_uid <> v_target.id THEN
      v_existing_accepted := EXISTS (
        SELECT 1
          FROM public.conversations c
          JOIN public.conversation_members m1 ON m1.conversation_id = c.id AND m1.user_id = v_uid
          JOIN public.conversation_members m2 ON m2.conversation_id = c.id AND m2.user_id = v_target.id
         WHERE c.kind = 'dm'
           AND coalesce(m2.request_status, 'accepted') = 'accepted'
      );
      v_dm_check := private.can_message_user(v_uid, v_target.id, v_existing_accepted);
      v_dm_access := coalesce(v_dm_check ->> 'access', 'direct');
      v_dm_reason_code := coalesce(v_dm_check ->> 'code', 'ok');
    END IF;
  END IF;

  RETURN jsonb_build_object(
    'found', true, 'target_id', v_target.id, 'following', v_is_following, 'follows_me', v_follows_me,
    'notif_mode', coalesce(v_notif_mode, 'off'), 'followers_count', v_followers, 'following_count', v_following,
    'account_status', v_eff_status, 'is_banned', false,
    'restricted_until', CASE WHEN v_eff_status = 'restricted' THEN v_target.restricted_until ELSE NULL END,
    'restricted_features', CASE WHEN v_eff_status = 'restricted' THEN to_jsonb(coalesce(v_target.restricted_features, '{}'::text[])) ELSE '[]'::jsonb END,
    'dm_access', v_dm_access,
    'dm_reason_code', v_dm_reason_code,
    'is_blocked', v_is_blocked,
    'blocked_by_me', v_blocked_by_me
  );
END;
$$;

-- 11. Client RPCs for DM privacy settings and Message Requests
CREATE OR REPLACE FUNCTION public.get_dm_privacy_settings()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_row public.profiles%rowtype;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  SELECT * INTO v_row FROM public.profiles WHERE id = v_uid;
  IF NOT FOUND THEN RAISE EXCEPTION 'Profile not found'; END IF;

  RETURN jsonb_build_object(
    'dm_policy', coalesce(v_row.dm_policy, 'everyone'),
    'dm_min_account_age_days', coalesce(v_row.dm_min_account_age_days, 0),
    'dm_route_non_mutuals_to_requests', coalesce(v_row.dm_route_non_mutuals_to_requests, true),
    'dm_allow_media_in_requests', coalesce(v_row.dm_allow_media_in_requests, false),
    'dm_read_receipts_in_requests', coalesce(v_row.dm_read_receipts_in_requests, false),
    'dm_allow_group_invites', coalesce(v_row.dm_allow_group_invites, 'following')
  );
END;
$$;

CREATE OR REPLACE FUNCTION public.update_dm_privacy_settings(
  p_dm_policy text,
  p_min_account_age_days integer DEFAULT 0,
  p_route_non_mutuals boolean DEFAULT true,
  p_allow_media_in_requests boolean DEFAULT false,
  p_read_receipts_in_requests boolean DEFAULT false,
  p_allow_group_invites text DEFAULT 'following'
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_policy text := lower(btrim(coalesce(p_dm_policy, 'everyone')));
  v_group text := lower(btrim(coalesce(p_allow_group_invites, 'following')));
  v_age int := coalesce(p_min_account_age_days, 0);
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF v_policy NOT IN ('everyone','verified','campus','following','mutuals','subscribers','nobody') THEN
    RAISE EXCEPTION 'Invalid message privacy option';
  END IF;
  IF v_age NOT IN (0, 7, 30) THEN
    RAISE EXCEPTION 'Invalid account age filter';
  END IF;
  IF v_group NOT IN ('everyone','following','mutuals','nobody') THEN
    RAISE EXCEPTION 'Invalid group invite option';
  END IF;

  UPDATE public.profiles
     SET dm_policy = v_policy,
         dm_min_account_age_days = v_age,
         dm_route_non_mutuals_to_requests = coalesce(p_route_non_mutuals, true),
         dm_allow_media_in_requests = coalesce(p_allow_media_in_requests, false),
         dm_read_receipts_in_requests = coalesce(p_read_receipts_in_requests, false),
         dm_allow_group_invites = v_group
   WHERE id = v_uid;

  RETURN jsonb_build_object(
    'ok', true,
    'dm_policy', v_policy,
    'dm_min_account_age_days', v_age,
    'dm_route_non_mutuals_to_requests', coalesce(p_route_non_mutuals, true),
    'dm_allow_media_in_requests', coalesce(p_allow_media_in_requests, false),
    'dm_read_receipts_in_requests', coalesce(p_read_receipts_in_requests, false),
    'dm_allow_group_invites', v_group
  );
END;
$$;

CREATE OR REPLACE FUNCTION public.respond_to_message_request(
  p_conversation_id uuid,
  p_action text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_action text := lower(btrim(coalesce(p_action, '')));
  v_other_id uuid;
  v_new_status text;
  v_unread int := 0;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF v_action NOT IN ('accept', 'decline', 'block') THEN
    RAISE EXCEPTION 'Invalid request action';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM public.conversation_members cm
    JOIN public.conversations c ON c.id = cm.conversation_id
    WHERE cm.conversation_id = p_conversation_id
      AND cm.user_id = v_uid
      AND c.kind = 'dm'
  ) THEN
    RAISE EXCEPTION 'Message request not found';
  END IF;

  SELECT user_id INTO v_other_id
    FROM public.conversation_members
   WHERE conversation_id = p_conversation_id AND user_id <> v_uid
   LIMIT 1;

  v_new_status := CASE v_action
    WHEN 'accept' THEN 'accepted'
    WHEN 'decline' THEN 'declined'
    ELSE 'blocked'
  END;

  PERFORM set_config('app.kruz_allow_req_status', '1', true);
  UPDATE public.conversation_members
     SET request_status = v_new_status,
         request_updated_at = now(),
         unread_count = CASE WHEN v_new_status = 'accepted' THEN unread_count ELSE 0 END
   WHERE conversation_id = p_conversation_id
     AND user_id = v_uid;
  PERFORM set_config('app.kruz_allow_req_status', '', true);

  IF v_action = 'block' AND v_other_id IS NOT NULL THEN
    INSERT INTO public.user_blocks (blocker_id, blocked_id)
    VALUES (v_uid, v_other_id)
    ON CONFLICT DO NOTHING;
  ELSIF v_action = 'accept' THEN
    SELECT count(*)::int INTO v_unread
      FROM public.messages m
     WHERE m.conversation_id = p_conversation_id
       AND m.sender_id <> v_uid
       AND m.unsent_at IS NULL
       AND coalesce(m.status, 'sent') <> 'seen';
    UPDATE public.conversation_members
       SET unread_count = greatest(coalesce(unread_count, 0), v_unread)
     WHERE conversation_id = p_conversation_id AND user_id = v_uid;
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'conversation_id', p_conversation_id,
    'request_status', v_new_status
  );
END;
$$;

CREATE OR REPLACE FUNCTION public.list_message_requests()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_allow_media boolean := false;
  v_items jsonb := '[]'::jsonb;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;

  SELECT coalesce(dm_allow_media_in_requests, false)
    INTO v_allow_media
    FROM public.profiles
   WHERE id = v_uid;

  SELECT coalesce(jsonb_agg(row_data ORDER BY row_ts DESC NULLS LAST), '[]'::jsonb)
    INTO v_items
    FROM (
      SELECT
        coalesce(lm.created_at, cm.request_updated_at, c.updated_at) AS row_ts,
        jsonb_strip_nulls(jsonb_build_object(
          'conversation_id', c.id,
          'other_user_id', p.id,
          'display_name', coalesce(nullif(p.display_name, ''), p.handle, 'Kruz user'),
          'handle', coalesce(p.handle, ''),
          'avatar_url', nullif(p.avatar_url, ''),
          'account_tier', coalesce(p.account_tier, 'free'),
          'verified', coalesce(p.account_tier, 'free') <> 'free',
          'campus', nullif(btrim(coalesce(p.campus, '')), ''),
          'affiliated_org', nullif(btrim(coalesce(p.affiliated_org, '')), ''),
          'account_age_days', greatest(0, floor(extract(epoch FROM (now() - p.created_at)) / 86400)::int),
          'dm_request_reason', coalesce(cm.dm_request_reason, 'not_following'),
          'allow_media', v_allow_media,
          'last_message_at', lm.created_at,
          'last_message_has_media', (
            nullif(btrim(coalesce(lm.media_url, '')), '') IS NOT NULL
            OR coalesce(lm.is_voice_note, false)
            OR coalesce(lm.media_type, '') IN ('image', 'video', 'audio')
          ),
          'last_message_body', CASE
            WHEN lm.id IS NULL THEN 'Wants to send you a message'
            WHEN NOT v_allow_media AND (
              nullif(btrim(coalesce(lm.media_url, '')), '') IS NOT NULL
              OR coalesce(lm.is_voice_note, false)
              OR coalesce(lm.media_type, '') IN ('image', 'video', 'audio')
            ) THEN 'Sent media · accept to view'
            WHEN coalesce(lm.is_voice_note, false) THEN 'Voice note'
            WHEN lm.media_type = 'image' THEN coalesce(nullif(btrim(lm.body), ''), 'Photo')
            WHEN lm.media_type = 'video' THEN coalesce(nullif(btrim(lm.body), ''), 'Video')
            ELSE left(coalesce(nullif(btrim(lm.body), ''), 'Message'), 140)
          END
        )) AS row_data
      FROM public.conversation_members cm
      JOIN public.conversations c ON c.id = cm.conversation_id AND c.kind = 'dm'
      JOIN public.conversation_members other_cm ON other_cm.conversation_id = c.id AND other_cm.user_id <> v_uid
      JOIN public.profiles p ON p.id = other_cm.user_id
      LEFT JOIN LATERAL (
        SELECT m.id, m.body, m.media_url, m.media_type, m.is_voice_note, m.created_at
          FROM public.messages m
         WHERE m.conversation_id = c.id
           AND m.unsent_at IS NULL
         ORDER BY m.created_at DESC
         LIMIT 1
      ) lm ON true
      WHERE cm.user_id = v_uid
        AND cm.request_status = 'pending'
    ) sub;

  RETURN jsonb_build_object(
    'ok', true,
    'allow_media', v_allow_media,
    'count', jsonb_array_length(v_items),
    'requests', v_items
  );
END;
$$;

REVOKE ALL ON FUNCTION public.get_dm_privacy_settings() FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.update_dm_privacy_settings(text, integer, boolean, boolean, boolean, text) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.respond_to_message_request(uuid, text) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.list_message_requests() FROM PUBLIC, anon;

GRANT EXECUTE ON FUNCTION public.get_dm_privacy_settings() TO authenticated;
GRANT EXECUTE ON FUNCTION public.update_dm_privacy_settings(text, integer, boolean, boolean, boolean, text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.respond_to_message_request(uuid, text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.list_message_requests() TO authenticated;
