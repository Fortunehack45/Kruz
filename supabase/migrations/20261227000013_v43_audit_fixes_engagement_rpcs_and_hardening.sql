-- v43: Full DB & backend audit fixes
-- 1. Add missing RPCs called by Web/clients: toggle_post_engagement, set_squad_vote
-- 2. Fix duplicate like/repost notifications in sync_post_engagement_counts
--    (private.trg_notify_engagement is the single source of truth with push + prefs + routing)
-- 3. Harden send_wallet_p2p to validate p_conversation_id membership (prevents cross-conversation injection)
-- 4. Revoke anon EXECUTE from mutating Space SECURITY DEFINER RPCs

CREATE OR REPLACE FUNCTION public.sync_post_engagement_counts()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
BEGIN
  IF TG_OP = 'INSERT' THEN
    IF NEW.kind = 'like' THEN
      UPDATE public.posts SET likes_count = likes_count + 1 WHERE id = NEW.post_id;
    ELSIF NEW.kind = 'repost' THEN
      UPDATE public.posts SET reposts_count = reposts_count + 1 WHERE id = NEW.post_id;
    ELSIF NEW.kind = 'bookmark' THEN
      UPDATE public.posts SET bookmarks_count = bookmarks_count + 1 WHERE id = NEW.post_id;
    END IF;
  ELSIF TG_OP = 'DELETE' THEN
    IF OLD.kind = 'like' THEN
      UPDATE public.posts SET likes_count = GREATEST(0, likes_count - 1) WHERE id = OLD.post_id;
    ELSIF OLD.kind = 'repost' THEN
      UPDATE public.posts SET reposts_count = GREATEST(0, reposts_count - 1) WHERE id = OLD.post_id;
    ELSIF OLD.kind = 'bookmark' THEN
      UPDATE public.posts SET bookmarks_count = GREATEST(0, bookmarks_count - 1) WHERE id = OLD.post_id;
    END IF;
  END IF;
  RETURN NULL;
END;
$function$;

CREATE OR REPLACE FUNCTION public.toggle_post_engagement(p_post_id uuid, p_kind text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_kind text := lower(btrim(coalesce(p_kind, '')));
  v_active boolean;
  v_likes int := 0;
  v_reposts int := 0;
  v_bookmarks int := 0;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF v_kind NOT IN ('like', 'repost', 'bookmark', 'hide', 'skip') THEN
    RAISE EXCEPTION 'Invalid engagement kind: %', v_kind;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM public.posts WHERE id = p_post_id) THEN
    RAISE EXCEPTION 'Post not found';
  END IF;

  IF EXISTS (
    SELECT 1 FROM public.post_engagements
    WHERE post_id = p_post_id AND user_id = v_uid AND kind = v_kind
  ) THEN
    DELETE FROM public.post_engagements
    WHERE post_id = p_post_id AND user_id = v_uid AND kind = v_kind;
    v_active := false;
  ELSE
    INSERT INTO public.post_engagements (post_id, user_id, kind)
    VALUES (p_post_id, v_uid, v_kind)
    ON CONFLICT (post_id, user_id, kind) DO NOTHING;
    v_active := true;
  END IF;

  SELECT coalesce(likes_count, 0), coalesce(reposts_count, 0), coalesce(bookmarks_count, 0)
    INTO v_likes, v_reposts, v_bookmarks
  FROM public.posts
  WHERE id = p_post_id;

  RETURN jsonb_build_object(
    'ok', true,
    'active', v_active,
    'likes_count', v_likes,
    'reposts_count', v_reposts,
    'bookmarks_count', v_bookmarks
  );
END;
$function$;

REVOKE EXECUTE ON FUNCTION public.toggle_post_engagement(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.toggle_post_engagement(uuid, text) TO authenticated;

CREATE OR REPLACE FUNCTION public.set_squad_vote(p_post_id uuid, p_direction integer)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_up int := 0;
  v_down int := 0;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF p_direction IS NULL OR p_direction NOT IN (-1, 0, 1) THEN
    RAISE EXCEPTION 'Vote direction must be -1, 0, or 1';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM public.posts WHERE id = p_post_id) THEN
    RAISE EXCEPTION 'Post not found';
  END IF;

  IF p_direction = 0 THEN
    DELETE FROM public.squad_votes WHERE post_id = p_post_id AND user_id = v_uid;
  ELSE
    INSERT INTO public.squad_votes (post_id, user_id, vote, updated_at)
    VALUES (p_post_id, v_uid, p_direction::smallint, now())
    ON CONFLICT (post_id, user_id)
    DO UPDATE SET vote = EXCLUDED.vote, updated_at = now();
  END IF;

  SELECT coalesce(upvotes_count, 0), coalesce(downvotes_count, 0)
    INTO v_up, v_down
  FROM public.posts
  WHERE id = p_post_id;

  RETURN jsonb_build_object(
    'ok', true,
    'vote', p_direction,
    'upvotes_count', v_up,
    'downvotes_count', v_down,
    'score', (v_up - v_down)
  );
END;
$function$;

REVOKE EXECUTE ON FUNCTION public.set_squad_vote(uuid, integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.set_squad_vote(uuid, integer) TO authenticated;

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
 SET search_path TO ''
AS $function$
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
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;
  IF NOT v_cfg.p2p_transfers_enabled THEN RAISE EXCEPTION 'In-app wallet transfers are temporarily paused'; END IF;
  IF p_amount_kobo IS NULL OR p_amount_kobo < v_cfg.p2p_min_kobo THEN RAISE EXCEPTION 'Minimum transfer is ₦%', (v_cfg.p2p_min_kobo / 100); END IF;
  IF p_amount_kobo > v_cfg.p2p_max_tx_kobo THEN RAISE EXCEPTION 'Maximum per transfer is ₦%', (v_cfg.p2p_max_tx_kobo / 100); END IF;

  SELECT * INTO v_recip FROM public.profiles WHERE lower(handle) = v_clean_handle LIMIT 1;
  IF NOT FOUND THEN RAISE EXCEPTION 'User @% not found', v_clean_handle; END IF;
  IF v_recip.id = v_uid THEN RAISE EXCEPTION 'You cannot send money to yourself'; END IF;
  IF coalesce(v_recip.is_banned, false) THEN RAISE EXCEPTION 'Recipient account cannot receive transfers'; END IF;

  IF v_conv_id IS NOT NULL THEN
    IF NOT EXISTS (
      SELECT 1 FROM public.conversation_members WHERE conversation_id = v_conv_id AND user_id = v_uid
    ) OR NOT EXISTS (
      SELECT 1 FROM public.conversation_members WHERE conversation_id = v_conv_id AND user_id = v_recip.id
    ) THEN
      RAISE EXCEPTION 'Invalid conversation for this transfer';
    END IF;
  END IF;

  PERFORM private.assert_wallet_pin(v_uid, p_pin);
  PERFORM 1 FROM public.profiles WHERE id = least(v_uid, v_recip.id) FOR UPDATE;
  PERFORM 1 FROM public.profiles WHERE id = greatest(v_uid, v_recip.id) FOR UPDATE;

  SELECT * INTO v_sender FROM public.profiles WHERE id = v_uid;
  IF coalesce(v_sender.is_banned, false) THEN RAISE EXCEPTION 'Account suspended'; END IF;
  PERFORM private.mature_user_earnings(v_uid);

  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_avail FROM public.creator_earnings_ledger WHERE user_id = v_uid AND status = 'available';
  IF p_amount_kobo > v_avail THEN RAISE EXCEPTION 'Insufficient Cash Wallet balance'; END IF;

  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_today_sent FROM public.wallet_p2p_transfers WHERE sender_id = v_uid AND created_at >= (now() AT TIME ZONE 'UTC')::date;
  IF v_today_sent + p_amount_kobo > v_cfg.p2p_daily_limit_kobo THEN RAISE EXCEPTION 'Daily P2P transfer limit reached (₦%)', (v_cfg.p2p_daily_limit_kobo / 100); END IF;

  v_ref := 'kp2p_' || replace(gen_random_uuid()::text, '-', '');

  INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
  VALUES (v_uid, 'p2p_sent', -p_amount_kobo, 'available', now(), 'p2p_out:' || v_ref,
    'Sent to @' || v_recip.handle, coalesce(nullif(v_note, ''), 'Instant Kruz Wallet transfer'),
    jsonb_build_object('reference', v_ref, 'recipient_id', v_recip.id, 'recipient_handle', v_recip.handle));

  INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
  VALUES (v_recip.id, 'p2p_received', p_amount_kobo, 'available', now(), 'p2p_in:' || v_ref,
    'Received from @' || v_sender.handle, coalesce(nullif(v_note, ''), 'Instant Kruz Wallet transfer'),
    jsonb_build_object('reference', v_ref, 'sender_id', v_uid, 'sender_handle', v_sender.handle));

  IF v_conv_id IS NULL THEN v_conv_id := public.start_or_get_dm(v_recip.id); END IF;

  INSERT INTO public.messages (conversation_id, sender_id, body, attachment, status)
  VALUES (
    v_conv_id, v_uid,
    'Sent ₦' || to_char(p_amount_kobo / 100.0, 'FM999,999,990.00') || CASE WHEN v_note <> '' THEN ' · ' || v_note ELSE '' END,
    jsonb_build_object(
      'kind', 'wallet_transfer', 'reference', v_ref, 'amount_kobo', p_amount_kobo, 'note', v_note,
      'sender_id', v_uid, 'sender_handle', v_sender.handle, 'sender_name', coalesce(nullif(v_sender.display_name, ''), v_sender.handle),
      'recipient_id', v_recip.id, 'recipient_handle', v_recip.handle, 'recipient_name', coalesce(nullif(v_recip.display_name, ''), v_recip.handle)
    ),
    'sent'
  ) RETURNING id INTO v_msg_id;

  INSERT INTO public.wallet_p2p_transfers (reference, sender_id, recipient_id, amount_kobo, note, conversation_id, message_id)
  VALUES (v_ref, v_uid, v_recip.id, p_amount_kobo, v_note, v_conv_id, v_msg_id) RETURNING id INTO v_tx_id;

  PERFORM private.enqueue_kruz_notification(
    v_recip.id, v_uid, 'message',
    coalesce(nullif(v_sender.display_name, ''), '@' || v_sender.handle) || ' sent you ₦' || to_char(p_amount_kobo / 100.0, 'FM999,999,990.00'),
    coalesce(nullif(v_note, ''), 'Added instantly to your Kruz Cash Wallet.'),
    'chat', NULL, 'kruz_messages', jsonb_build_object('conversation_id', v_conv_id)
  );

  RETURN jsonb_build_object('ok', true, 'id', v_tx_id, 'reference', v_ref, 'amount_kobo', p_amount_kobo, 'conversation_id', v_conv_id, 'message_id', v_msg_id, 'new_available_kobo', greatest(0, v_avail - p_amount_kobo));
END;
$function$;

REVOKE EXECUTE ON FUNCTION public.send_wallet_p2p(text, bigint, text, text, uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.send_wallet_p2p(text, bigint, text, text, uuid) TO authenticated;

-- Revoke anon EXECUTE from mutating Space SECURITY DEFINER RPCs
REVOKE EXECUTE ON FUNCTION public.create_space(text, text, text, timestamp with time zone, boolean, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.create_space(text, text, text, timestamp with time zone, boolean, text) TO authenticated;

REVOKE EXECUTE ON FUNCTION public.end_space(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.end_space(uuid) TO authenticated;

REVOKE EXECUTE ON FUNCTION public.join_space(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.join_space(uuid) TO authenticated;

REVOKE EXECUTE ON FUNCTION public.leave_space(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.leave_space(uuid) TO authenticated;

REVOKE EXECUTE ON FUNCTION public.start_scheduled_space(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.start_scheduled_space(uuid) TO authenticated;

REVOKE EXECUTE ON FUNCTION public.toggle_space_reminder(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.toggle_space_reminder(uuid) TO authenticated;

NOTIFY pgrst, 'reload schema';
