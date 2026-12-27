-- Fix service_* RPC authorization check so both legacy service_role JWTs (eyJ...)
-- and new Supabase secret API keys (sb_secret_...) succeed via PostgREST while
-- continuing to reject anon/authenticated/PUBLIC callers.

CREATE OR REPLACE FUNCTION private.is_service_role()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $$
  SELECT coalesce(
    nullif(current_setting('request.jwt.claim.role', true), ''),
    (SELECT auth.jwt() ->> 'role'),
    nullif(current_setting('role', true), ''),
    ''
  ) = 'service_role';
$$;

REVOKE ALL ON FUNCTION private.is_service_role() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION private.is_service_role() TO service_role, postgres;

CREATE OR REPLACE FUNCTION public.service_create_pending_payment(
  p_user_id uuid,
  p_reference text,
  p_purpose text,
  p_plan_id text,
  p_billing_cycle text,
  p_amount_kobo bigint,
  p_target_creator_id uuid DEFAULT NULL::uuid,
  p_verification_request_id uuid DEFAULT NULL::uuid,
  p_metadata jsonb DEFAULT '{}'::jsonb
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_row public.payments%rowtype;
BEGIN
  IF NOT private.is_service_role() THEN
    RAISE EXCEPTION 'Forbidden';
  END IF;

  INSERT INTO public.payments (
    user_id, reference, purpose, plan_id, billing_cycle, target_creator_id,
    verification_request_id, amount_kobo, currency, status, metadata
  ) VALUES (
    p_user_id, p_reference, p_purpose, p_plan_id, coalesce(p_billing_cycle, 'monthly'), p_target_creator_id,
    p_verification_request_id, p_amount_kobo, 'NGN', 'pending', coalesce(p_metadata, '{}'::jsonb)
  ) RETURNING * INTO v_row;

  RETURN jsonb_build_object('ok', true, 'payment', to_jsonb(v_row));
END;
$function$;

CREATE OR REPLACE FUNCTION public.service_credit_dva_deposit(
  p_account_number text,
  p_reference text,
  p_paystack_tx_id bigint,
  p_amount_kobo bigint,
  p_fee_kobo bigint DEFAULT 0,
  p_sender_name text DEFAULT ''::text,
  p_sender_bank text DEFAULT ''::text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_va public.user_virtual_accounts%rowtype;
  v_net bigint := greatest(0, p_amount_kobo - greatest(0, coalesce(p_fee_kobo, 0)));
  v_inserted boolean := false;
BEGIN
  IF NOT private.is_service_role() THEN RAISE EXCEPTION 'Forbidden'; END IF;
  IF p_amount_kobo IS NULL OR p_amount_kobo <= 0 THEN RAISE EXCEPTION 'Invalid deposit amount'; END IF;
  SELECT * INTO v_va FROM public.user_virtual_accounts WHERE account_number = btrim(p_account_number) AND active = true;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok', false, 'error', 'Virtual account not found'); END IF;
  INSERT INTO public.payments (user_id, reference, purpose, billing_cycle, amount_kobo, fee_kobo, currency, status, paystack_tx_id, channel, paid_at, metadata)
  VALUES (v_va.user_id, btrim(p_reference), 'wallet_deposit', 'one_time', p_amount_kobo, greatest(0, coalesce(p_fee_kobo, 0)), 'NGN', 'success', p_paystack_tx_id, 'dedicated_nuban', now(),
    jsonb_build_object('sender_name', p_sender_name, 'sender_bank', p_sender_bank, 'account_number', p_account_number))
  ON CONFLICT (reference) DO NOTHING RETURNING true INTO v_inserted;
  IF NOT coalesce(v_inserted, false) THEN RETURN jsonb_build_object('ok', true, 'already_credited', true); END IF;
  INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
  VALUES (v_va.user_id, 'wallet_deposit', v_net, 'available', now(), 'dva:' || btrim(p_reference), 'Bank transfer deposit',
    coalesce(nullif(btrim(p_sender_name), ''), v_va.bank_name) || CASE WHEN coalesce(p_fee_kobo, 0) > 0 THEN ' · Fee ₦' || to_char(p_fee_kobo / 100.0, 'FM999,990.00') ELSE '' END,
    jsonb_build_object('reference', p_reference, 'gross_kobo', p_amount_kobo, 'fee_kobo', coalesce(p_fee_kobo, 0)))
  ON CONFLICT (source_ref) DO NOTHING;
  PERFORM private.enqueue_kruz_notification(v_va.user_id, NULL, 'account', 'Wallet funded: ₦' || to_char(v_net / 100.0, 'FM999,999,990.00'), 'Your bank transfer deposit is now available in your Kruz Cash Wallet.', 'pulse', NULL, 'kruz_account', '{}'::jsonb);
  RETURN jsonb_build_object('ok', true, 'credited', true, 'user_id', v_va.user_id, 'net_kobo', v_net);
END;
$function$;

CREATE OR REPLACE FUNCTION public.service_finalize_paystack_transfer(
  p_reference text,
  p_status text,
  p_transfer_code text DEFAULT NULL::text,
  p_failure_reason text DEFAULT ''::text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_req public.creator_payout_requests%rowtype;
BEGIN
  IF NOT private.is_service_role() THEN
    RAISE EXCEPTION 'Forbidden';
  END IF;
  IF p_status NOT IN ('success', 'failed', 'reversed') THEN
    RAISE EXCEPTION 'Invalid transfer status';
  END IF;

  SELECT * INTO v_req FROM public.creator_payout_requests WHERE reference = p_reference FOR UPDATE;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Payout request not found');
  END IF;

  IF v_req.status IN ('success', 'failed', 'reversed', 'rejected') THEN
    RETURN jsonb_build_object('ok', true, 'already_final', true, 'status', v_req.status);
  END IF;

  UPDATE public.creator_payout_requests SET
    status = p_status,
    paystack_transfer_code = coalesce(nullif(p_transfer_code, ''), paystack_transfer_code),
    failure_reason = left(coalesce(p_failure_reason, ''), 240)
  WHERE id = v_req.id
  RETURNING * INTO v_req;

  IF p_status = 'success' THEN
    PERFORM private.enqueue_kruz_notification(
      v_req.user_id, NULL, 'account',
      'Bank withdrawal completed',
      '₦' || to_char(v_req.net_kobo / 100.0, 'FM999,999,990.00') || ' has been sent to your bank account.',
      'pulse', NULL, 'kruz_account', '{}'::jsonb
    );
  ELSE
    INSERT INTO public.creator_earnings_ledger (
      user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle
    ) VALUES (
      v_req.user_id, 'withdrawal_refund', v_req.amount_kobo, 'available', now(), 'refund:' || v_req.reference,
      'Withdrawal refunded', coalesce(nullif(p_failure_reason, ''), 'Bank transfer could not complete')
    ) ON CONFLICT (source_ref) DO NOTHING;

    PERFORM private.enqueue_kruz_notification(
      v_req.user_id, NULL, 'account',
      'Withdrawal refunded to wallet',
      '₦' || to_char(v_req.amount_kobo / 100.0, 'FM999,999,990.00') || ' was returned to your Cash Wallet.',
      'pulse', NULL, 'kruz_account', '{}'::jsonb
    );
  END IF;

  RETURN jsonb_build_object('ok', true, 'status', v_req.status);
END;
$function$;

CREATE OR REPLACE FUNCTION public.service_fulfill_paystack_charge(
  p_reference text,
  p_paystack_tx_id bigint,
  p_amount_kobo bigint,
  p_currency text,
  p_channel text DEFAULT 'card'::text,
  p_fee_kobo bigint DEFAULT 0
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_pay public.payments%rowtype;
  v_cfg public.monetization_config%rowtype;
  v_is_org boolean;
  v_days integer;
  v_net bigint;
  v_sender_name text;
BEGIN
  IF NOT private.is_service_role() THEN RAISE EXCEPTION 'Forbidden'; END IF;
  SELECT * INTO v_pay FROM public.payments WHERE reference = p_reference FOR UPDATE;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok', false, 'error', 'Payment reference not found'); END IF;
  IF v_pay.status = 'success' THEN RETURN jsonb_build_object('ok', true, 'already_fulfilled', true, 'purpose', v_pay.purpose, 'plan_id', v_pay.plan_id); END IF;
  IF upper(coalesce(p_currency, '')) <> 'NGN' OR p_amount_kobo <> v_pay.amount_kobo THEN RAISE EXCEPTION 'Payment amount or currency mismatch'; END IF;
  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;

  UPDATE public.payments SET status = 'success', paystack_tx_id = p_paystack_tx_id, channel = coalesce(p_channel, 'card'), fee_kobo = greatest(0, coalesce(p_fee_kobo, 0)), paid_at = now()
  WHERE id = v_pay.id RETURNING * INTO v_pay;

  IF v_pay.purpose = 'wallet_deposit' THEN
    v_net := greatest(0, v_pay.amount_kobo - greatest(0, coalesce(p_fee_kobo, 0)));
    INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
    VALUES (v_pay.user_id, 'wallet_deposit', v_net, 'available', now(), 'dep:' || v_pay.reference,
      'Wallet deposit (' || replace(coalesce(p_channel, 'bank_transfer'), '_', ' ') || ')',
      'Gross ₦' || to_char(v_pay.amount_kobo / 100.0, 'FM999,999,990.00') || CASE WHEN coalesce(p_fee_kobo, 0) > 0 THEN ' · Fee ₦' || to_char(p_fee_kobo / 100.0, 'FM999,990.00') ELSE '' END,
      jsonb_build_object('payment_reference', v_pay.reference, 'channel', p_channel)) ON CONFLICT (source_ref) DO NOTHING;
    PERFORM private.enqueue_kruz_notification(v_pay.user_id, NULL, 'account', 'Wallet funded: ₦' || to_char(v_net / 100.0, 'FM999,999,990.00'), 'Your deposit is now available in your Kruz Cash Wallet.', 'pulse', NULL, 'kruz_account', '{}'::jsonb);

  ELSIF v_pay.purpose IN ('subscription', 'org_verification') AND v_pay.plan_id IS NOT NULL THEN
    v_is_org := v_pay.plan_id IN ('org_starter', 'org_growth', 'org_scale', 'org_custom');
    v_days := CASE WHEN v_pay.billing_cycle = 'annual' THEN 365 ELSE 30 END;
    UPDATE public.profiles SET account_tier = v_pay.plan_id, avatar_shape = CASE WHEN v_is_org THEN 'square' ELSE 'circle' END, verified_since = coalesce(verified_since, now()) WHERE id = v_pay.user_id;
    INSERT INTO public.subscriptions (user_id, tier, status, started_at, expires_at, provider, provider_reference, billing_cycle, amount_kobo)
    VALUES (v_pay.user_id, v_pay.plan_id, 'active', now(), now() + make_interval(days => v_days), 'paystack', v_pay.reference, v_pay.billing_cycle, v_pay.amount_kobo)
    ON CONFLICT (user_id) DO UPDATE SET tier = EXCLUDED.tier, status = 'active', started_at = now(), expires_at = greatest(coalesce(public.subscriptions.expires_at, now()), now()) + make_interval(days => v_days), provider = 'paystack', provider_reference = EXCLUDED.provider_reference, billing_cycle = EXCLUDED.billing_cycle, amount_kobo = EXCLUDED.amount_kobo;
    IF v_pay.verification_request_id IS NOT NULL THEN
      UPDATE public.verification_requests SET payment_status = 'paid', payment_reference = v_pay.reference WHERE id = v_pay.verification_request_id;
    END IF;
    PERFORM private.enqueue_kruz_notification(v_pay.user_id, NULL, 'verification', 'Kruz subscription active', 'Your ' || replace(v_pay.plan_id, '_', ' ') || ' plan is now active via Paystack.', 'pulse', NULL, 'kruz_account', '{}'::jsonb);

  ELSIF v_pay.purpose = 'creator_tip' AND v_pay.target_creator_id IS NOT NULL THEN
    v_net := (v_pay.amount_kobo * (10000 - v_cfg.tips_platform_fee_bps)) / 10000;
    SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_sender_name FROM public.profiles WHERE id = v_pay.user_id;
    INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
    VALUES (v_pay.target_creator_id, 'creator_tip', v_net, 'pending', now() + make_interval(days => v_cfg.hold_days), 'tip:' || v_pay.reference, 'Tip from ' || v_sender_name, 'Gross ₦' || to_char(v_pay.amount_kobo / 100.0, 'FM999,999,990.00') || ' · 5% fee', jsonb_build_object('payment_reference', v_pay.reference, 'sender_id', v_pay.user_id)) ON CONFLICT (source_ref) DO NOTHING;
    PERFORM private.enqueue_kruz_notification(v_pay.target_creator_id, v_pay.user_id, 'account', v_sender_name || ' sent you a tip', '₦' || to_char(v_net / 100.0, 'FM999,999,990.00') || ' added to your Cash Wallet (pending hold).', 'pulse', NULL, 'kruz_account', '{}'::jsonb);

  ELSIF v_pay.purpose = 'creator_subscription' AND v_pay.target_creator_id IS NOT NULL THEN
    v_net := (v_pay.amount_kobo * (10000 - v_cfg.subscription_platform_fee_bps)) / 10000;
    SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_sender_name FROM public.profiles WHERE id = v_pay.user_id;
    INSERT INTO public.creator_subscriptions (creator_id, subscriber_id, plan_price_kobo, status, provider, provider_reference, started_at, expires_at)
    VALUES (v_pay.target_creator_id, v_pay.user_id, v_pay.amount_kobo, 'active', 'paystack', v_pay.reference, now(), now() + interval '30 days')
    ON CONFLICT (creator_id, subscriber_id) DO UPDATE SET plan_price_kobo = EXCLUDED.plan_price_kobo, status = 'active', provider = 'paystack', provider_reference = EXCLUDED.provider_reference, expires_at = greatest(public.creator_subscriptions.expires_at, now()) + interval '30 days';
    PERFORM private.refresh_creator_sub_count(v_pay.target_creator_id);
    INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
    VALUES (v_pay.target_creator_id, 'subscription_earned', v_net, 'pending', now() + make_interval(days => v_cfg.hold_days), 'csub:' || v_pay.reference, 'New subscriber: ' || v_sender_name, 'Monthly subscription · ' || (v_cfg.subscription_platform_fee_bps / 100.0) || '% fee', jsonb_build_object('payment_reference', v_pay.reference, 'subscriber_id', v_pay.user_id)) ON CONFLICT (source_ref) DO NOTHING;
    PERFORM private.enqueue_kruz_notification(v_pay.target_creator_id, v_pay.user_id, 'account', v_sender_name || ' subscribed to you!', '₦' || to_char(v_net / 100.0, 'FM999,999,990.00') || ' added to your Cash Wallet (pending hold).', 'pulse', NULL, 'kruz_account', '{}'::jsonb);
  END IF;
  RETURN jsonb_build_object('ok', true, 'fulfilled', true, 'purpose', v_pay.purpose, 'plan_id', v_pay.plan_id);
END;
$function$;

CREATE OR REPLACE FUNCTION public.service_save_payout_account(
  p_user_id uuid,
  p_bank_code text,
  p_bank_name text,
  p_account_number text,
  p_account_name text,
  p_recipient_code text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_row public.creator_payout_accounts%rowtype;
BEGIN
  IF NOT private.is_service_role() THEN
    RAISE EXCEPTION 'Forbidden';
  END IF;

  UPDATE public.creator_payout_accounts SET is_default = false WHERE user_id = p_user_id;

  INSERT INTO public.creator_payout_accounts (
    user_id, bank_code, bank_name, account_number, account_name, recipient_code, is_default, verified_at
  ) VALUES (
    p_user_id, btrim(p_bank_code), btrim(p_bank_name), btrim(p_account_number), btrim(p_account_name), btrim(p_recipient_code), true, now()
  )
  ON CONFLICT (user_id, bank_code, account_number) DO UPDATE SET
    bank_name = EXCLUDED.bank_name,
    account_name = EXCLUDED.account_name,
    recipient_code = EXCLUDED.recipient_code,
    is_default = true,
    verified_at = now()
  RETURNING * INTO v_row;

  RETURN jsonb_build_object('ok', true, 'account', to_jsonb(v_row));
END;
$function$;

CREATE OR REPLACE FUNCTION public.service_save_virtual_account(
  p_user_id uuid,
  p_customer_code text,
  p_dva_id bigint,
  p_bank_name text,
  p_bank_slug text,
  p_account_number text,
  p_account_name text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE v_row public.user_virtual_accounts%rowtype;
BEGIN
  IF NOT private.is_service_role() THEN RAISE EXCEPTION 'Forbidden'; END IF;
  INSERT INTO public.user_virtual_accounts (user_id, customer_code, dva_id, bank_name, bank_slug, account_number, account_name, active, updated_at)
  VALUES (p_user_id, btrim(p_customer_code), p_dva_id, btrim(p_bank_name), btrim(coalesce(p_bank_slug, '')), btrim(p_account_number), btrim(p_account_name), true, now())
  ON CONFLICT (user_id) DO UPDATE SET customer_code = EXCLUDED.customer_code, dva_id = EXCLUDED.dva_id, bank_name = EXCLUDED.bank_name, bank_slug = EXCLUDED.bank_slug, account_number = EXCLUDED.account_number, account_name = EXCLUDED.account_name, active = true, updated_at = now()
  RETURNING * INTO v_row;
  RETURN jsonb_build_object('ok', true, 'virtual_account', to_jsonb(v_row));
END;
$function$;

REVOKE ALL ON FUNCTION public.service_create_pending_payment(uuid, text, text, text, text, bigint, uuid, uuid, jsonb) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.service_create_pending_payment(uuid, text, text, text, text, bigint, uuid, uuid, jsonb) TO service_role;

REVOKE ALL ON FUNCTION public.service_credit_dva_deposit(text, text, bigint, bigint, bigint, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.service_credit_dva_deposit(text, text, bigint, bigint, bigint, text, text) TO service_role;

REVOKE ALL ON FUNCTION public.service_finalize_paystack_transfer(text, text, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.service_finalize_paystack_transfer(text, text, text, text) TO service_role;

REVOKE ALL ON FUNCTION public.service_fulfill_paystack_charge(text, bigint, bigint, text, text, bigint) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.service_fulfill_paystack_charge(text, bigint, bigint, text, text, bigint) TO service_role;

REVOKE ALL ON FUNCTION public.service_save_payout_account(uuid, text, text, text, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.service_save_payout_account(uuid, text, text, text, text, text) TO service_role;

REVOKE ALL ON FUNCTION public.service_save_virtual_account(uuid, text, bigint, text, text, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.service_save_virtual_account(uuid, text, bigint, text, text, text, text) TO service_role;
