-- Strictly gate Tips (Tier 1) and Creator Subscriptions (Tier 2) on enrollment + not suspended + not banned.
CREATE OR REPLACE FUNCTION public.get_creator_monetization_public(p_handle text)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean text := lower(regexp_replace(btrim(coalesce(p_handle, '')), '^@+', ''));
  v_prof public.profiles%rowtype;
  v_enr public.creator_monetization_profiles%rowtype;
  v_plan public.creator_subscription_plans%rowtype;
  v_sub public.creator_subscriptions%rowtype;
  v_has_plan boolean := false;
  v_is_sub boolean := false;
  v_tips_ok boolean := false;
  v_subs_ok boolean := false;
BEGIN
  SELECT * INTO v_prof FROM public.profiles WHERE lower(handle) = v_clean LIMIT 1;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok', false, 'error', 'Profile not found'); END IF;
  SELECT * INTO v_enr FROM public.creator_monetization_profiles WHERE user_id = v_prof.id;
  v_tips_ok := coalesce(v_enr.tips_enabled, false) AND NOT coalesce(v_enr.suspended, false) AND NOT coalesce(v_prof.is_banned, false);
  v_subs_ok := coalesce(v_enr.rewards_enabled, false) AND NOT coalesce(v_enr.suspended, false) AND NOT coalesce(v_prof.is_banned, false);
  IF v_subs_ok THEN
    SELECT * INTO v_plan FROM public.creator_subscription_plans WHERE creator_id = v_prof.id AND enabled = true;
    v_has_plan := FOUND;
  END IF;
  IF v_uid IS NOT NULL THEN
    SELECT * INTO v_sub FROM public.creator_subscriptions WHERE creator_id = v_prof.id AND subscriber_id = v_uid AND status = 'active' AND expires_at > now();
    v_is_sub := FOUND;
  END IF;
  RETURN jsonb_build_object(
    'ok', true, 'creator_id', v_prof.id, 'handle', v_prof.handle,
    'tips_enabled', v_tips_ok,
    'subscriptions_eligible', v_subs_ok,
    'subscription_plan', CASE WHEN v_has_plan THEN to_jsonb(v_plan) ELSE NULL END,
    'is_subscribed', v_is_sub,
    'expires_at', CASE WHEN v_is_sub THEN v_sub.expires_at ELSE NULL END
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.tip_creator_from_wallet(p_creator_id uuid, p_amount_kobo bigint, p_note text DEFAULT ''::text, p_post_id uuid DEFAULT NULL::uuid, p_pin text DEFAULT ''::text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_cfg public.monetization_config%rowtype;
  v_enr public.creator_monetization_profiles%rowtype;
  v_sender public.profiles%rowtype;
  v_creator public.profiles%rowtype;
  v_avail bigint := 0;
  v_net bigint;
  v_ref text;
  v_note text := left(btrim(coalesce(p_note, '')), 140);
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF p_creator_id IS NULL OR p_creator_id = v_uid THEN RAISE EXCEPTION 'You cannot tip yourself'; END IF;
  IF p_amount_kobo IS NULL OR p_amount_kobo < 20000 OR p_amount_kobo > 50000000 THEN RAISE EXCEPTION 'Tip must be between ₦200 and ₦500,000'; END IF;

  SELECT * INTO v_enr FROM public.creator_monetization_profiles WHERE user_id = p_creator_id;
  IF NOT FOUND OR NOT coalesce(v_enr.tips_enabled, false) OR coalesce(v_enr.suspended, false) THEN
    RAISE EXCEPTION 'Tips are not enabled for this creator yet';
  END IF;

  PERFORM private.assert_wallet_pin(v_uid, p_pin);
  PERFORM 1 FROM public.profiles WHERE id = least(v_uid, p_creator_id) FOR UPDATE;
  PERFORM 1 FROM public.profiles WHERE id = greatest(v_uid, p_creator_id) FOR UPDATE;

  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;
  SELECT * INTO v_sender FROM public.profiles WHERE id = v_uid;
  SELECT * INTO v_creator FROM public.profiles WHERE id = p_creator_id;
  IF NOT FOUND OR coalesce(v_creator.is_banned, false) THEN RAISE EXCEPTION 'Creator not available for tips'; END IF;

  PERFORM private.mature_user_earnings(v_uid);
  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_avail FROM public.creator_earnings_ledger WHERE user_id = v_uid AND status = 'available';
  IF p_amount_kobo > v_avail THEN RAISE EXCEPTION 'Insufficient Cash Wallet balance'; END IF;

  v_net := (p_amount_kobo * (10000 - v_cfg.tips_platform_fee_bps)) / 10000;
  v_ref := 'ktip_' || replace(gen_random_uuid()::text, '-', '');

  INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
  VALUES (v_uid, 'tip_sent', -p_amount_kobo, 'available', now(), 'tip_out:' || v_ref,
    'Tipped @' || v_creator.handle, coalesce(nullif(v_note, ''), 'Creator tip from Cash Wallet'),
    jsonb_build_object('reference', v_ref, 'creator_id', p_creator_id, 'post_id', p_post_id));

  INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
  VALUES (p_creator_id, 'creator_tip', v_net, 'pending', now() + make_interval(days => v_cfg.hold_days), 'tip_in:' || v_ref,
    'Tip from @' || v_sender.handle,
    'Gross ₦' || to_char(p_amount_kobo / 100.0, 'FM999,999,990.00') || ' · ' || (v_cfg.tips_platform_fee_bps / 100.0) || '% fee',
    jsonb_build_object('reference', v_ref, 'sender_id', v_uid, 'post_id', p_post_id, 'note', v_note));

  PERFORM private.enqueue_kruz_notification(
    p_creator_id, v_uid, 'account',
    coalesce(nullif(v_sender.display_name, ''), '@' || v_sender.handle) || ' tipped you ₦' || to_char(p_amount_kobo / 100.0, 'FM999,999,990.00'),
    coalesce(nullif(v_note, ''), '₦' || to_char(v_net / 100.0, 'FM999,999,990.00') || ' added to your Cash Wallet (pending hold).'),
    'pulse', p_post_id, 'kruz_account', '{}'::jsonb
  );
  RETURN jsonb_build_object('ok', true, 'reference', v_ref, 'net_kobo', v_net, 'new_available_kobo', greatest(0, v_avail - p_amount_kobo));
END;
$function$;

CREATE OR REPLACE FUNCTION public.subscribe_to_creator_from_wallet(p_creator_id uuid, p_pin text DEFAULT ''::text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_cfg public.monetization_config%rowtype;
  v_enr public.creator_monetization_profiles%rowtype;
  v_plan public.creator_subscription_plans%rowtype;
  v_sender public.profiles%rowtype;
  v_creator public.profiles%rowtype;
  v_avail bigint := 0;
  v_net bigint;
  v_ref text;
  v_exp timestamptz;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF p_creator_id IS NULL OR p_creator_id = v_uid THEN RAISE EXCEPTION 'You cannot subscribe to yourself'; END IF;
  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;
  IF NOT v_cfg.creator_subscriptions_enabled THEN RAISE EXCEPTION 'Creator Subscriptions are temporarily paused'; END IF;
  SELECT * INTO v_enr FROM public.creator_monetization_profiles WHERE user_id = p_creator_id;
  IF NOT FOUND OR NOT coalesce(v_enr.rewards_enabled, false) OR coalesce(v_enr.suspended, false) THEN
    RAISE EXCEPTION 'Subscriptions are not available for this creator yet';
  END IF;
  SELECT * INTO v_plan FROM public.creator_subscription_plans WHERE creator_id = p_creator_id AND enabled = true;
  IF NOT FOUND THEN RAISE EXCEPTION 'This creator does not have an active subscription tier'; END IF;

  PERFORM private.assert_wallet_pin(v_uid, p_pin);
  PERFORM 1 FROM public.profiles WHERE id = least(v_uid, p_creator_id) FOR UPDATE;
  PERFORM 1 FROM public.profiles WHERE id = greatest(v_uid, p_creator_id) FOR UPDATE;
  SELECT * INTO v_sender FROM public.profiles WHERE id = v_uid;
  SELECT * INTO v_creator FROM public.profiles WHERE id = p_creator_id;
  IF NOT FOUND OR coalesce(v_creator.is_banned, false) THEN RAISE EXCEPTION 'Creator not available for subscriptions'; END IF;

  PERFORM private.mature_user_earnings(v_uid);
  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_avail FROM public.creator_earnings_ledger WHERE user_id = v_uid AND status = 'available';
  IF v_plan.monthly_price_kobo > v_avail THEN RAISE EXCEPTION 'Insufficient Cash Wallet balance'; END IF;

  v_net := (v_plan.monthly_price_kobo * (10000 - v_cfg.subscription_platform_fee_bps)) / 10000;
  v_ref := 'kcsub_' || replace(gen_random_uuid()::text, '-', '');

  INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
  VALUES (v_uid, 'subscription_sent', -v_plan.monthly_price_kobo, 'available', now(), 'csub_out:' || v_ref,
    'Subscribed to @' || v_creator.handle, v_plan.title || ' · 30 days', jsonb_build_object('reference', v_ref, 'creator_id', p_creator_id));

  INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
  VALUES (p_creator_id, 'subscription_earned', v_net, 'pending', now() + make_interval(days => v_cfg.hold_days), 'csub_in:' || v_ref,
    'New subscriber: @' || v_sender.handle, v_plan.title || ' · ' || (v_cfg.subscription_platform_fee_bps / 100.0) || '% fee', jsonb_build_object('reference', v_ref, 'subscriber_id', v_uid));

  INSERT INTO public.creator_subscriptions (creator_id, subscriber_id, plan_price_kobo, status, provider, provider_reference, started_at, expires_at)
  VALUES (p_creator_id, v_uid, v_plan.monthly_price_kobo, 'active', 'wallet', v_ref, now(), now() + interval '30 days')
  ON CONFLICT (creator_id, subscriber_id) DO UPDATE SET
    plan_price_kobo = EXCLUDED.plan_price_kobo, status = 'active', provider = 'wallet', provider_reference = EXCLUDED.provider_reference,
    expires_at = greatest(public.creator_subscriptions.expires_at, now()) + interval '30 days'
  RETURNING expires_at INTO v_exp;

  PERFORM private.refresh_creator_sub_count(p_creator_id);
  PERFORM private.enqueue_kruz_notification(
    p_creator_id, v_uid, 'account', '@' || v_sender.handle || ' subscribed to you!',
    '₦' || to_char(v_net / 100.0, 'FM999,999,990.00') || ' added to your Cash Wallet (pending hold).',
    'pulse', NULL, 'kruz_account', '{}'::jsonb
  );
  RETURN jsonb_build_object('ok', true, 'reference', v_ref, 'expires_at', v_exp, 'new_available_kobo', greatest(0, v_avail - v_plan.monthly_price_kobo));
END;
$function$;

CREATE OR REPLACE FUNCTION public.upsert_my_creator_subscription_plan(p_enabled boolean, p_title text, p_description text, p_monthly_price_kobo bigint, p_perks jsonb DEFAULT NULL::jsonb)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_cfg public.monetization_config%rowtype;
  v_enr public.creator_monetization_profiles%rowtype;
  v_row public.creator_subscription_plans%rowtype;
  v_price bigint := greatest(50000, least(10000000, coalesce(p_monthly_price_kobo, 150000)));
  v_perks jsonb := CASE WHEN p_perks IS NOT NULL AND jsonb_typeof(p_perks) = 'array' THEN p_perks
    ELSE '["Subscriber-only posts", "Supporter badge on replies", "Priority DM attention"]'::jsonb END;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;
  IF p_enabled THEN
    IF NOT v_cfg.creator_subscriptions_enabled THEN RAISE EXCEPTION 'Creator Subscriptions are temporarily paused'; END IF;
    SELECT * INTO v_enr FROM public.creator_monetization_profiles WHERE user_id = v_uid;
    IF NOT FOUND OR NOT coalesce(v_enr.rewards_enabled, false) OR coalesce(v_enr.suspended, false) THEN
      RAISE EXCEPTION 'Complete Tier 2 Creator Rewards milestones to enable Subscriptions';
    END IF;
  END IF;
  INSERT INTO public.creator_subscription_plans (creator_id, enabled, title, description, monthly_price_kobo, perks, updated_at)
  VALUES (v_uid, coalesce(p_enabled, false), coalesce(nullif(left(btrim(p_title), 48), ''), 'Supporter Tier'),
    coalesce(nullif(left(btrim(p_description), 200), ''), 'Exclusive posts, early drops & subscriber badge.'), v_price, v_perks, now())
  ON CONFLICT (creator_id) DO UPDATE SET
    enabled = EXCLUDED.enabled, title = EXCLUDED.title, description = EXCLUDED.description,
    monthly_price_kobo = EXCLUDED.monthly_price_kobo, perks = EXCLUDED.perks, updated_at = now()
  RETURNING * INTO v_row;
  RETURN jsonb_build_object('ok', true, 'plan', to_jsonb(v_row));
END;
$function$;
