-- v53: Enable auto-approved withdrawals up to auto_payout_max_kobo (without
-- blocking a user's very first withdrawal on v_has_prior_ok).
-- No app code or client rebuild required; Railway immediately calls Paystack
-- POST /transfer whenever status = 'processing' and auto-refunds on rejection.

UPDATE public.monetization_config
SET auto_payouts_enabled = true,
    updated_at = now()
WHERE id = 1;

CREATE OR REPLACE FUNCTION public.request_creator_withdrawal(p_payout_account_id uuid, p_amount_kobo bigint)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_cfg public.monetization_config%rowtype;
  v_acct public.creator_payout_accounts%rowtype;
  v_avail bigint := 0;
  v_today_sum bigint := 0;
  v_fee bigint;
  v_stamp bigint;
  v_net bigint;
  v_init_status text := 'pending_review';
  v_ref text;
  v_req public.creator_payout_requests%rowtype;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF p_amount_kobo IS NULL OR p_amount_kobo <= 0 THEN RAISE EXCEPTION 'Enter a valid withdrawal amount'; END IF;

  PERFORM 1 FROM public.profiles WHERE id = v_uid FOR UPDATE;
  PERFORM private.mature_user_earnings(v_uid);

  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;
  IF p_amount_kobo < v_cfg.min_withdrawal_kobo THEN
    RAISE EXCEPTION 'Minimum withdrawal is ₦%', (v_cfg.min_withdrawal_kobo / 100);
  END IF;

  SELECT * INTO v_acct FROM public.creator_payout_accounts WHERE id = p_payout_account_id AND user_id = v_uid;
  IF NOT FOUND THEN RAISE EXCEPTION 'Select a verified bank account'; END IF;

  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_avail
  FROM public.creator_earnings_ledger
  WHERE user_id = v_uid AND status = 'available';

  IF p_amount_kobo > v_avail THEN
    RAISE EXCEPTION 'Insufficient available balance';
  END IF;

  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_today_sum
  FROM public.creator_payout_requests
  WHERE user_id = v_uid
    AND status NOT IN ('failed', 'reversed', 'rejected')
    AND created_at >= (now() AT TIME ZONE 'UTC')::date;

  IF v_today_sum + p_amount_kobo > v_cfg.daily_withdrawal_limit_kobo THEN
    RAISE EXCEPTION 'Daily withdrawal limit reached';
  END IF;

  SELECT f.transfer_fee_kobo, f.stamp_duty_kobo, f.net_kobo
  INTO v_fee, v_stamp, v_net
  FROM private.calc_withdrawal_fees_kobo(p_amount_kobo) f;

  IF v_net <= 0 THEN
    RAISE EXCEPTION 'Amount must exceed transfer fees';
  END IF;

  IF v_cfg.auto_payouts_enabled AND p_amount_kobo <= v_cfg.auto_payout_max_kobo THEN
    v_init_status := 'processing';
  END IF;

  v_ref := 'kwd_' || replace(gen_random_uuid()::text, '-', '');

  INSERT INTO public.creator_earnings_ledger (
    user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle
  ) VALUES (
    v_uid, 'withdrawal_hold', -p_amount_kobo, 'available', now(), 'hold:' || v_ref,
    'Bank withdrawal', v_acct.bank_name || ' · ••••' || right(v_acct.account_number, 4)
  );

  INSERT INTO public.creator_payout_requests (
    user_id, payout_account_id, reference, amount_kobo, transfer_fee_kobo, stamp_duty_kobo, net_kobo, status
  ) VALUES (
    v_uid, v_acct.id, v_ref, p_amount_kobo, v_fee, v_stamp, v_net, v_init_status
  ) RETURNING * INTO v_req;

  RETURN jsonb_build_object(
    'ok', true,
    'request', to_jsonb(v_req),
    'recipient_code', v_acct.recipient_code,
    'reason', 'Kruz Creator Payout ' || v_ref
  );
END;
$function$;
