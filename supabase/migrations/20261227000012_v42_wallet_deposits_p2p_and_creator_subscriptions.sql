-- v42: Bank-Transfer Wallet Deposits (Paystack DVA + Instant Bank Transfer Checkout),
-- 4-digit Wallet PIN Security, In-App P2P Wallet Transfers (Send ₦ + inline DM receipt bubble),
-- In-App Wallet Checkout (Tips / Creator Subscriptions / Kruz Premium),
-- and Live Creator Subscriptions + Subscriber-Only Posts.
-- All NGN amounts remain strictly BIGINT kobo (100 kobo = 1.00 NGN).

-- 0. Ensure pgcrypto is installed in extensions schema
CREATE EXTENSION IF NOT EXISTS pgcrypto WITH SCHEMA extensions;

-- 1. Extend existing payments & ledger CHECK constraints + columns
ALTER TABLE public.payments
  DROP CONSTRAINT IF EXISTS payments_purpose_check;
ALTER TABLE public.payments
  ADD CONSTRAINT payments_purpose_check
  CHECK (purpose IN ('subscription', 'org_verification', 'creator_tip', 'wallet_deposit', 'creator_subscription'));

ALTER TABLE public.payments
  ADD COLUMN IF NOT EXISTS plan_tier_id uuid;

ALTER TABLE public.creator_earnings_ledger
  DROP CONSTRAINT IF EXISTS creator_earnings_ledger_entry_type_check;
ALTER TABLE public.creator_earnings_ledger
  ADD CONSTRAINT creator_earnings_ledger_entry_type_check
  CHECK (entry_type IN (
    'content_reward',
    'creator_tip',
    'withdrawal_hold',
    'withdrawal_refund',
    'admin_adjustment',
    'wallet_deposit',
    'p2p_sent',
    'p2p_received',
    'tip_sent',
    'subscription_sent',
    'subscription_earned',
    'premium_spent'
  ));

-- 2. Extend live-tunable monetization_config with v42 controls
ALTER TABLE public.monetization_config
  ADD COLUMN IF NOT EXISTS wallet_deposits_enabled boolean NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS p2p_transfers_enabled boolean NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS creator_subscriptions_enabled boolean NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS subscription_platform_fee_bps integer NOT NULL DEFAULT 1000 CHECK (subscription_platform_fee_bps BETWEEN 0 AND 3000),
  ADD COLUMN IF NOT EXISTS p2p_min_kobo bigint NOT NULL DEFAULT 10000 CHECK (p2p_min_kobo >= 5000),
  ADD COLUMN IF NOT EXISTS p2p_max_tx_kobo bigint NOT NULL DEFAULT 10000000,
  ADD COLUMN IF NOT EXISTS p2p_daily_limit_kobo bigint NOT NULL DEFAULT 25000000;

-- 3. Extend posts for Subscriber-Only content
ALTER TABLE public.posts
  ADD COLUMN IF NOT EXISTS subscriber_only boolean NOT NULL DEFAULT false;

-- 4. Permanent Paystack Dedicated Virtual Accounts (DVA) per user
CREATE TABLE IF NOT EXISTS public.user_virtual_accounts (
  user_id uuid PRIMARY KEY REFERENCES public.profiles(id) ON DELETE CASCADE,
  customer_code text NOT NULL,
  dva_id bigint,
  bank_name text NOT NULL,
  bank_slug text NOT NULL DEFAULT '',
  account_number text NOT NULL UNIQUE CHECK (account_number ~ '^[0-9]{10}$'),
  account_name text NOT NULL,
  active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

ALTER TABLE public.user_virtual_accounts ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS user_virtual_accounts_select_own ON public.user_virtual_accounts;
CREATE POLICY user_virtual_accounts_select_own ON public.user_virtual_accounts
  FOR SELECT TO authenticated
  USING ((SELECT auth.uid()) = user_id);

-- 5. Wallet 4-Digit Security PINs (ZERO direct client access — SECURITY DEFINER RPCs only)
CREATE TABLE IF NOT EXISTS public.wallet_security_pins (
  user_id uuid PRIMARY KEY REFERENCES public.profiles(id) ON DELETE CASCADE,
  pin_hash text NOT NULL,
  failed_attempts integer NOT NULL DEFAULT 0,
  locked_until timestamptz,
  updated_at timestamptz NOT NULL DEFAULT now()
);

ALTER TABLE public.wallet_security_pins ENABLE ROW LEVEL SECURITY;

-- 6. In-App P2P Wallet Transfers
CREATE TABLE IF NOT EXISTS public.wallet_p2p_transfers (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  reference text NOT NULL UNIQUE,
  sender_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  recipient_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  amount_kobo bigint NOT NULL CHECK (amount_kobo > 0),
  note text NOT NULL DEFAULT '',
  conversation_id uuid REFERENCES public.conversations(id) ON DELETE SET NULL,
  message_id uuid REFERENCES public.messages(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  CHECK (sender_id <> recipient_id)
);

CREATE INDEX IF NOT EXISTS idx_wallet_p2p_sender ON public.wallet_p2p_transfers (sender_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_wallet_p2p_recipient ON public.wallet_p2p_transfers (recipient_id, created_at DESC);

ALTER TABLE public.wallet_p2p_transfers ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS wallet_p2p_select_participant ON public.wallet_p2p_transfers;
CREATE POLICY wallet_p2p_select_participant ON public.wallet_p2p_transfers
  FOR SELECT TO authenticated
  USING ((SELECT auth.uid()) = sender_id OR (SELECT auth.uid()) = recipient_id);

-- 7. Creator Subscription Plans (one customizable monthly tier per creator)
CREATE TABLE IF NOT EXISTS public.creator_subscription_plans (
  creator_id uuid PRIMARY KEY REFERENCES public.profiles(id) ON DELETE CASCADE,
  enabled boolean NOT NULL DEFAULT false,
  title text NOT NULL DEFAULT 'Supporter Tier',
  description text NOT NULL DEFAULT 'Exclusive posts, early drops & subscriber badge.',
  monthly_price_kobo bigint NOT NULL DEFAULT 150000 CHECK (monthly_price_kobo BETWEEN 50000 AND 10000000),
  perks jsonb NOT NULL DEFAULT '["Subscriber-only posts", "Supporter badge on replies", "Priority DM attention"]'::jsonb,
  subscribers_count integer NOT NULL DEFAULT 0,
  updated_at timestamptz NOT NULL DEFAULT now()
);

ALTER TABLE public.creator_subscription_plans ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS creator_sub_plans_select_auth ON public.creator_subscription_plans;
CREATE POLICY creator_sub_plans_select_auth ON public.creator_subscription_plans
  FOR SELECT TO authenticated
  USING (enabled = true OR (SELECT auth.uid()) = creator_id);

-- 8. Active Creator Subscriptions
CREATE TABLE IF NOT EXISTS public.creator_subscriptions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  creator_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  subscriber_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  plan_price_kobo bigint NOT NULL CHECK (plan_price_kobo > 0),
  status text NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'expired', 'cancelled')),
  provider text NOT NULL DEFAULT 'wallet' CHECK (provider IN ('wallet', 'paystack')),
  provider_reference text,
  started_at timestamptz NOT NULL DEFAULT now(),
  expires_at timestamptz NOT NULL,
  auto_renew boolean NOT NULL DEFAULT false,
  UNIQUE (creator_id, subscriber_id),
  CHECK (creator_id <> subscriber_id)
);

CREATE INDEX IF NOT EXISTS idx_creator_subs_creator ON public.creator_subscriptions (creator_id, status);
CREATE INDEX IF NOT EXISTS idx_creator_subs_subscriber ON public.creator_subscriptions (subscriber_id, status);

ALTER TABLE public.creator_subscriptions ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS creator_subs_select_participant ON public.creator_subscriptions;
CREATE POLICY creator_subs_select_participant ON public.creator_subscriptions
  FOR SELECT TO authenticated
  USING ((SELECT auth.uid()) = creator_id OR (SELECT auth.uid()) = subscriber_id);

-- 9. Helper: Verify 4-digit Wallet PIN with 5-attempt / 15-min lockout
CREATE OR REPLACE FUNCTION private.assert_wallet_pin(p_user_id uuid, p_pin text)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_rec public.wallet_security_pins%rowtype;
  v_clean text := btrim(coalesce(p_pin, ''));
BEGIN
  IF v_clean !~ '^[0-9]{4}$' THEN
    RAISE EXCEPTION 'Enter your 4-digit Wallet PIN';
  END IF;

  SELECT * INTO v_rec FROM public.wallet_security_pins WHERE user_id = p_user_id FOR UPDATE;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Set a 4-digit Wallet PIN before sending money';
  END IF;

  IF v_rec.locked_until IS NOT NULL AND v_rec.locked_until > now() THEN
    RAISE EXCEPTION 'Wallet PIN locked. Try again in a few minutes.';
  END IF;

  IF extensions.crypt(v_clean, v_rec.pin_hash) <> v_rec.pin_hash THEN
    UPDATE public.wallet_security_pins SET
      failed_attempts = v_rec.failed_attempts + 1,
      locked_until = CASE WHEN v_rec.failed_attempts + 1 >= 5 THEN now() + interval '15 minutes' ELSE NULL END,
      updated_at = now()
    WHERE user_id = p_user_id;
    IF v_rec.failed_attempts + 1 >= 5 THEN
      RAISE EXCEPTION 'Too many wrong attempts. Wallet PIN locked for 15 minutes.';
    END IF;
    RAISE EXCEPTION 'Incorrect Wallet PIN (% attempts left)', 5 - (v_rec.failed_attempts + 1);
  END IF;

  IF v_rec.failed_attempts > 0 OR v_rec.locked_until IS NOT NULL THEN
    UPDATE public.wallet_security_pins SET failed_attempts = 0, locked_until = NULL, updated_at = now()
    WHERE user_id = p_user_id;
  END IF;
END;
$$;

-- Helper: Recalculate active subscribers count for a creator
CREATE OR REPLACE FUNCTION private.refresh_creator_sub_count(p_creator_id uuid)
RETURNS void
LANGUAGE sql
SECURITY DEFINER
SET search_path = ''
AS $$
  UPDATE public.creator_subscription_plans SET
    subscribers_count = (
      SELECT count(*)::integer FROM public.creator_subscriptions
      WHERE creator_id = p_creator_id AND status = 'active' AND expires_at > now()
    ),
    updated_at = now()
  WHERE creator_id = p_creator_id;
$$;

-- 10. User RPCs: Wallet PIN
CREATE OR REPLACE FUNCTION public.get_wallet_pin_status()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_rec public.wallet_security_pins%rowtype;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  SELECT * INTO v_rec FROM public.wallet_security_pins WHERE user_id = v_uid;
  RETURN jsonb_build_object(
    'has_pin', FOUND,
    'locked_until', CASE WHEN FOUND AND v_rec.locked_until > now() THEN v_rec.locked_until ELSE NULL END
  );
END;
$$;

CREATE OR REPLACE FUNCTION public.set_wallet_pin(p_pin text, p_current_pin text DEFAULT NULL)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean text := btrim(coalesce(p_pin, ''));
  v_has boolean := false;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF v_clean !~ '^[0-9]{4}$' THEN
    RAISE EXCEPTION 'Wallet PIN must be exactly 4 digits';
  END IF;

  SELECT EXISTS (SELECT 1 FROM public.wallet_security_pins WHERE user_id = v_uid) INTO v_has;
  IF v_has THEN
    PERFORM private.assert_wallet_pin(v_uid, p_current_pin);
  END IF;

  INSERT INTO public.wallet_security_pins (user_id, pin_hash, failed_attempts, locked_until, updated_at)
  VALUES (v_uid, extensions.crypt(v_clean, extensions.gen_salt('bf')), 0, NULL, now())
  ON CONFLICT (user_id) DO UPDATE SET
    pin_hash = EXCLUDED.pin_hash,
    failed_attempts = 0,
    locked_until = NULL,
    updated_at = now();

  RETURN jsonb_build_object('ok', true, 'has_pin', true);
END;
$$;

-- 11. User RPC: Instant In-App P2P Wallet Transfer (Deadlock-Free + Inline DM Bubble)
CREATE OR REPLACE FUNCTION public.send_wallet_p2p(
  p_recipient_handle text,
  p_amount_kobo bigint,
  p_note text DEFAULT '',
  p_pin text DEFAULT '',
  p_conversation_id uuid DEFAULT NULL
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

  -- Verify 4-digit Wallet PIN
  PERFORM private.assert_wallet_pin(v_uid, p_pin);

  -- Canonical UUID-order row locking prevents deadlocks on simultaneous A->B and B->A transfers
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

  -- Attach inline transfer receipt bubble inside DM conversation
  IF v_conv_id IS NULL THEN
    v_conv_id := public.start_or_get_dm(v_recip.id);
  END IF;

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
      'sender_name', coalesce(nullif(v_sender.display_name, ''), v_sender.handle),
      'recipient_id', v_recip.id,
      'recipient_handle', v_recip.handle,
      'recipient_name', coalesce(nullif(v_recip.display_name, ''), v_recip.handle)
    ),
    'sent'
  ) RETURNING id INTO v_msg_id;

  INSERT INTO public.wallet_p2p_transfers (
    reference, sender_id, recipient_id, amount_kobo, note, conversation_id, message_id
  ) VALUES (
    v_ref, v_uid, v_recip.id, p_amount_kobo, v_note, v_conv_id, v_msg_id
  ) RETURNING id INTO v_tx_id;

  PERFORM private.enqueue_kruz_notification(
    v_recip.id, v_uid, 'message',
    coalesce(nullif(v_sender.display_name, ''), '@' || v_sender.handle) || ' sent you ₦' || to_char(p_amount_kobo / 100.0, 'FM999,999,990.00'),
    coalesce(nullif(v_note, ''), 'Added instantly to your Kruz Cash Wallet.'),
    'chat', NULL, 'kruz_messages', jsonb_build_object('conversation_id', v_conv_id)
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

-- 12. User RPC: Instant Creator Tip from In-App Cash Wallet
CREATE OR REPLACE FUNCTION public.tip_creator_from_wallet(
  p_creator_id uuid,
  p_amount_kobo bigint,
  p_note text DEFAULT '',
  p_post_id uuid DEFAULT NULL,
  p_pin text DEFAULT ''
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
  v_creator public.profiles%rowtype;
  v_avail bigint := 0;
  v_net bigint;
  v_ref text;
  v_note text := left(btrim(coalesce(p_note, '')), 140);
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF p_creator_id IS NULL OR p_creator_id = v_uid THEN RAISE EXCEPTION 'You cannot tip yourself'; END IF;
  IF p_amount_kobo IS NULL OR p_amount_kobo < 20000 OR p_amount_kobo > 50000000 THEN
    RAISE EXCEPTION 'Tip must be between ₦200 and ₦500,000';
  END IF;

  PERFORM private.assert_wallet_pin(v_uid, p_pin);

  PERFORM 1 FROM public.profiles WHERE id = least(v_uid, p_creator_id) FOR UPDATE;
  PERFORM 1 FROM public.profiles WHERE id = greatest(v_uid, p_creator_id) FOR UPDATE;

  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;
  SELECT * INTO v_sender FROM public.profiles WHERE id = v_uid;
  SELECT * INTO v_creator FROM public.profiles WHERE id = p_creator_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'Creator not found'; END IF;

  PERFORM private.mature_user_earnings(v_uid);
  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_avail
  FROM public.creator_earnings_ledger
  WHERE user_id = v_uid AND status = 'available';

  IF p_amount_kobo > v_avail THEN RAISE EXCEPTION 'Insufficient Cash Wallet balance'; END IF;

  v_net := (p_amount_kobo * (10000 - v_cfg.tips_platform_fee_bps)) / 10000;
  v_ref := 'ktip_' || replace(gen_random_uuid()::text, '-', '');

  INSERT INTO public.creator_earnings_ledger (
    user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata
  ) VALUES (
    v_uid, 'tip_sent', -p_amount_kobo, 'available', now(), 'tip_out:' || v_ref,
    'Tipped @' || v_creator.handle,
    coalesce(nullif(v_note, ''), 'Creator tip from Cash Wallet'),
    jsonb_build_object('reference', v_ref, 'creator_id', p_creator_id, 'post_id', p_post_id)
  );

  INSERT INTO public.creator_earnings_ledger (
    user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata
  ) VALUES (
    p_creator_id, 'creator_tip', v_net, 'pending', now() + make_interval(days => v_cfg.hold_days), 'tip_in:' || v_ref,
    'Tip from @' || v_sender.handle,
    'Gross ₦' || to_char(p_amount_kobo / 100.0, 'FM999,999,990.00') || ' · ' || (v_cfg.tips_platform_fee_bps / 100.0) || '% fee',
    jsonb_build_object('reference', v_ref, 'sender_id', v_uid, 'post_id', p_post_id, 'note', v_note)
  );

  PERFORM private.enqueue_kruz_notification(
    p_creator_id, v_uid, 'account',
    coalesce(nullif(v_sender.display_name, ''), '@' || v_sender.handle) || ' tipped you ₦' || to_char(p_amount_kobo / 100.0, 'FM999,999,990.00'),
    coalesce(nullif(v_note, ''), '₦' || to_char(v_net / 100.0, 'FM999,999,990.00') || ' added to your Cash Wallet (pending hold).'),
    'pulse', p_post_id, 'kruz_account', '{}'::jsonb
  );

  RETURN jsonb_build_object('ok', true, 'reference', v_ref, 'net_kobo', v_net, 'new_available_kobo', greatest(0, v_avail - p_amount_kobo));
END;
$$;

-- 13. User RPCs: Creator Subscriptions (Manage Plan, Read Public, Subscribe via Wallet, Rosters)
CREATE OR REPLACE FUNCTION public.upsert_my_creator_subscription_plan(
  p_enabled boolean,
  p_title text,
  p_description text,
  p_monthly_price_kobo bigint,
  p_perks jsonb DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_cfg public.monetization_config%rowtype;
  v_row public.creator_subscription_plans%rowtype;
  v_price bigint := greatest(50000, least(10000000, coalesce(p_monthly_price_kobo, 150000)));
  v_perks jsonb := CASE
    WHEN p_perks IS NOT NULL AND jsonb_typeof(p_perks) = 'array' THEN p_perks
    ELSE '["Subscriber-only posts", "Supporter badge on replies", "Priority DM attention"]'::jsonb
  END;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;
  IF p_enabled AND NOT v_cfg.creator_subscriptions_enabled THEN
    RAISE EXCEPTION 'Creator Subscriptions are temporarily paused';
  END IF;

  INSERT INTO public.creator_subscription_plans (creator_id, enabled, title, description, monthly_price_kobo, perks, updated_at)
  VALUES (
    v_uid,
    coalesce(p_enabled, false),
    coalesce(nullif(left(btrim(p_title), 48), ''), 'Supporter Tier'),
    coalesce(nullif(left(btrim(p_description), 200), ''), 'Exclusive posts, early drops & subscriber badge.'),
    v_price,
    v_perks,
    now()
  )
  ON CONFLICT (creator_id) DO UPDATE SET
    enabled = EXCLUDED.enabled,
    title = EXCLUDED.title,
    description = EXCLUDED.description,
    monthly_price_kobo = EXCLUDED.monthly_price_kobo,
    perks = EXCLUDED.perks,
    updated_at = now()
  RETURNING * INTO v_row;

  RETURN jsonb_build_object('ok', true, 'plan', to_jsonb(v_row));
END;
$$;

CREATE OR REPLACE FUNCTION public.get_creator_monetization_public(p_handle text)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean text := lower(regexp_replace(btrim(coalesce(p_handle, '')), '^@+', ''));
  v_prof public.profiles%rowtype;
  v_enr public.creator_monetization_profiles%rowtype;
  v_plan public.creator_subscription_plans%rowtype;
  v_sub public.creator_subscriptions%rowtype;
  v_has_plan boolean := false;
  v_is_sub boolean := false;
BEGIN
  SELECT * INTO v_prof FROM public.profiles WHERE lower(handle) = v_clean LIMIT 1;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok', false, 'error', 'Profile not found'); END IF;

  SELECT * INTO v_enr FROM public.creator_monetization_profiles WHERE user_id = v_prof.id;
  SELECT * INTO v_plan FROM public.creator_subscription_plans WHERE creator_id = v_prof.id AND enabled = true;
  v_has_plan := FOUND;

  IF v_uid IS NOT NULL THEN
    SELECT * INTO v_sub FROM public.creator_subscriptions
    WHERE creator_id = v_prof.id AND subscriber_id = v_uid AND status = 'active' AND expires_at > now();
    v_is_sub := FOUND;
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'creator_id', v_prof.id,
    'handle', v_prof.handle,
    'tips_enabled', coalesce(v_enr.tips_enabled, true),
    'subscription_plan', CASE WHEN v_has_plan THEN to_jsonb(v_plan) ELSE NULL END,
    'is_subscribed', v_is_sub,
    'expires_at', CASE WHEN v_is_sub THEN v_sub.expires_at ELSE NULL END
  );
END;
$$;

CREATE OR REPLACE FUNCTION public.subscribe_to_creator_from_wallet(
  p_creator_id uuid,
  p_pin text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_cfg public.monetization_config%rowtype;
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

  SELECT * INTO v_plan FROM public.creator_subscription_plans WHERE creator_id = p_creator_id AND enabled = true;
  IF NOT FOUND THEN RAISE EXCEPTION 'This creator does not have an active subscription tier'; END IF;

  PERFORM private.assert_wallet_pin(v_uid, p_pin);

  PERFORM 1 FROM public.profiles WHERE id = least(v_uid, p_creator_id) FOR UPDATE;
  PERFORM 1 FROM public.profiles WHERE id = greatest(v_uid, p_creator_id) FOR UPDATE;

  SELECT * INTO v_sender FROM public.profiles WHERE id = v_uid;
  SELECT * INTO v_creator FROM public.profiles WHERE id = p_creator_id;

  PERFORM private.mature_user_earnings(v_uid);
  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_avail
  FROM public.creator_earnings_ledger
  WHERE user_id = v_uid AND status = 'available';

  IF v_plan.monthly_price_kobo > v_avail THEN
    RAISE EXCEPTION 'Insufficient Cash Wallet balance';
  END IF;

  v_net := (v_plan.monthly_price_kobo * (10000 - v_cfg.subscription_platform_fee_bps)) / 10000;
  v_ref := 'kcsub_' || replace(gen_random_uuid()::text, '-', '');

  INSERT INTO public.creator_earnings_ledger (
    user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata
  ) VALUES (
    v_uid, 'subscription_sent', -v_plan.monthly_price_kobo, 'available', now(), 'csub_out:' || v_ref,
    'Subscribed to @' || v_creator.handle,
    v_plan.title || ' · 30 days',
    jsonb_build_object('reference', v_ref, 'creator_id', p_creator_id)
  );

  INSERT INTO public.creator_earnings_ledger (
    user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata
  ) VALUES (
    p_creator_id, 'subscription_earned', v_net, 'pending', now() + make_interval(days => v_cfg.hold_days), 'csub_in:' || v_ref,
    'New subscriber: @' || v_sender.handle,
    v_plan.title || ' · ' || (v_cfg.subscription_platform_fee_bps / 100.0) || '% fee',
    jsonb_build_object('reference', v_ref, 'subscriber_id', v_uid)
  );

  INSERT INTO public.creator_subscriptions (
    creator_id, subscriber_id, plan_price_kobo, status, provider, provider_reference, started_at, expires_at
  ) VALUES (
    p_creator_id, v_uid, v_plan.monthly_price_kobo, 'active', 'wallet', v_ref, now(), now() + interval '30 days'
  )
  ON CONFLICT (creator_id, subscriber_id) DO UPDATE SET
    plan_price_kobo = EXCLUDED.plan_price_kobo,
    status = 'active',
    provider = 'wallet',
    provider_reference = EXCLUDED.provider_reference,
    expires_at = greatest(public.creator_subscriptions.expires_at, now()) + interval '30 days'
  RETURNING expires_at INTO v_exp;

  PERFORM private.refresh_creator_sub_count(p_creator_id);

  PERFORM private.enqueue_kruz_notification(
    p_creator_id, v_uid, 'account',
    '@' || v_sender.handle || ' subscribed to you!',
    '₦' || to_char(v_net / 100.0, 'FM999,999,990.00') || ' added to your Cash Wallet (pending hold).',
    'pulse', NULL, 'kruz_account', '{}'::jsonb
  );

  RETURN jsonb_build_object('ok', true, 'reference', v_ref, 'expires_at', v_exp, 'new_available_kobo', greatest(0, v_avail - v_plan.monthly_price_kobo));
END;
$$;

CREATE OR REPLACE FUNCTION public.list_my_creator_subscribers()
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT coalesce(jsonb_agg(jsonb_build_object(
    'id', s.id,
    'subscriber_id', s.subscriber_id,
    'handle', p.handle,
    'display_name', p.display_name,
    'avatar_url', p.avatar_url,
    'plan_price_kobo', s.plan_price_kobo,
    'provider', s.provider,
    'expires_at', s.expires_at,
    'started_at', s.started_at
  ) ORDER BY s.started_at DESC), '[]'::jsonb)
  FROM public.creator_subscriptions s
  JOIN public.profiles p ON p.id = s.subscriber_id
  WHERE s.creator_id = (SELECT auth.uid())
    AND s.status = 'active'
    AND s.expires_at > now();
$$;

CREATE OR REPLACE FUNCTION public.list_my_active_subscriptions()
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT coalesce(jsonb_agg(jsonb_build_object(
    'id', s.id,
    'creator_id', s.creator_id,
    'handle', p.handle,
    'display_name', p.display_name,
    'avatar_url', p.avatar_url,
    'plan_price_kobo', s.plan_price_kobo,
    'expires_at', s.expires_at
  ) ORDER BY s.expires_at DESC), '[]'::jsonb)
  FROM public.creator_subscriptions s
  JOIN public.profiles p ON p.id = s.creator_id
  WHERE s.subscriber_id = (SELECT auth.uid())
    AND s.status = 'active'
    AND s.expires_at > now();
$$;

-- 14. User RPC: Pay Kruz Premium / Premium Pro directly from Cash Wallet
CREATE OR REPLACE FUNCTION public.pay_kruz_premium_from_wallet(
  p_plan_id text,
  p_billing_cycle text DEFAULT 'monthly',
  p_pin text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_cycle text := CASE WHEN p_billing_cycle = 'annual' THEN 'annual' ELSE 'monthly' END;
  v_amount bigint;
  v_days integer;
  v_avail bigint := 0;
  v_ref text;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  v_amount := CASE
    WHEN p_plan_id = 'premium' AND v_cycle = 'monthly' THEN 450000
    WHEN p_plan_id = 'premium' AND v_cycle = 'annual' THEN 3780 * 12 * 100
    WHEN p_plan_id = 'premium_pro' AND v_cycle = 'monthly' THEN 1250000
    WHEN p_plan_id = 'premium_pro' AND v_cycle = 'annual' THEN 10500 * 12 * 100
    ELSE NULL
  END;
  IF v_amount IS NULL THEN RAISE EXCEPTION 'Invalid plan selected for Cash Wallet payment'; END IF;
  v_days := CASE WHEN v_cycle = 'annual' THEN 365 ELSE 30 END;

  PERFORM private.assert_wallet_pin(v_uid, p_pin);
  PERFORM 1 FROM public.profiles WHERE id = v_uid FOR UPDATE;
  PERFORM private.mature_user_earnings(v_uid);

  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_avail
  FROM public.creator_earnings_ledger
  WHERE user_id = v_uid AND status = 'available';

  IF v_amount > v_avail THEN RAISE EXCEPTION 'Insufficient Cash Wallet balance'; END IF;

  v_ref := 'kprem_' || replace(gen_random_uuid()::text, '-', '');

  INSERT INTO public.creator_earnings_ledger (
    user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle
  ) VALUES (
    v_uid, 'premium_spent', -v_amount, 'available', now(), 'prem:' || v_ref,
    'Kruz ' || replace(p_plan_id, '_', ' '),
    v_cycle || ' · paid via Cash Wallet'
  );

  UPDATE public.profiles SET
    account_tier = p_plan_id,
    avatar_shape = 'circle',
    verified_since = coalesce(verified_since, now())
  WHERE id = v_uid;

  INSERT INTO public.subscriptions (
    user_id, tier, status, started_at, expires_at, provider, provider_reference, billing_cycle, amount_kobo
  ) VALUES (
    v_uid, p_plan_id, 'active', now(), now() + make_interval(days => v_days),
    'wallet', v_ref, v_cycle, v_amount
  )
  ON CONFLICT (user_id) DO UPDATE SET
    tier = EXCLUDED.tier,
    status = 'active',
    started_at = now(),
    expires_at = greatest(coalesce(public.subscriptions.expires_at, now()), now()) + make_interval(days => v_days),
    provider = 'wallet',
    provider_reference = EXCLUDED.provider_reference,
    billing_cycle = EXCLUDED.billing_cycle,
    amount_kobo = EXCLUDED.amount_kobo;

  RETURN jsonb_build_object('ok', true, 'plan_id', p_plan_id, 'reference', v_ref, 'new_available_kobo', greatest(0, v_avail - v_amount));
END;
$$;

-- 15. Extend get_my_monetization_status() with PIN, DVA, Creator Sub Plan & active subs
CREATE OR REPLACE FUNCTION public.get_my_monetization_status()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_prof public.profiles%rowtype;
  v_cfg public.monetization_config%rowtype;
  v_enr public.creator_monetization_profiles%rowtype;
  v_dva public.user_virtual_accounts%rowtype;
  v_has_dva boolean := false;
  v_plan public.creator_subscription_plans%rowtype;
  v_has_plan boolean := false;
  v_has_pin boolean := false;
  v_avail bigint := 0;
  v_pending bigint := 0;
  v_lifetime bigint := 0;
  v_followers integer := 0;
  v_ver_followers integer := 0;
  v_views_90d bigint := 0;
  v_posts_30d integer := 0;
  v_account_days integer := 0;
  v_is_18_plus boolean := false;
  v_has_bank boolean := false;
  v_is_paid boolean := false;
  v_q_views integer := 0;
  v_ver_views integer := 0;
  v_q_score bigint := 0;
  v_mult integer := 10000;
  v_last_cycle_end timestamptz;
  v_pool_kobo bigint := 0;
  v_total_weight bigint := 0;
  v_est_kobo bigint := 0;
  v_cap_kobo bigint := 0;
  v_t1_ok boolean;
  v_t2_ok boolean;
  v_gates_t1 jsonb;
  v_gates_t2 jsonb;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;

  PERFORM private.mature_user_earnings(v_uid);

  SELECT * INTO v_prof FROM public.profiles WHERE id = v_uid;
  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;
  SELECT * INTO v_enr FROM public.creator_monetization_profiles WHERE user_id = v_uid;
  SELECT * INTO v_dva FROM public.user_virtual_accounts WHERE user_id = v_uid;
  v_has_dva := FOUND;
  SELECT * INTO v_plan FROM public.creator_subscription_plans WHERE creator_id = v_uid;
  v_has_plan := FOUND;
  SELECT EXISTS (SELECT 1 FROM public.wallet_security_pins WHERE user_id = v_uid) INTO v_has_pin;

  SELECT
    coalesce(sum(amount_kobo) FILTER (WHERE status = 'available'), 0)::bigint,
    coalesce(sum(amount_kobo) FILTER (WHERE status = 'pending'), 0)::bigint,
    coalesce(sum(amount_kobo) FILTER (WHERE entry_type IN ('content_reward', 'creator_tip', 'subscription_earned') AND amount_kobo > 0), 0)::bigint
  INTO v_avail, v_pending, v_lifetime
  FROM public.creator_earnings_ledger
  WHERE user_id = v_uid;

  v_followers := coalesce(v_prof.followers_count, 0);
  v_account_days := greatest(0, floor(extract(epoch FROM (now() - coalesce(v_prof.created_at, now()))) / 86400.0)::integer);
  v_is_18_plus := v_prof.dob IS NOT NULL AND v_prof.dob <= ((now() AT TIME ZONE 'UTC')::date - interval '18 years');
  v_is_paid := coalesce(v_prof.account_tier, 'free') IN ('premium', 'premium_pro', 'org_starter', 'org_growth', 'org_scale', 'org_custom');

  SELECT count(*)::integer INTO v_ver_followers
  FROM public.follows f
  JOIN public.profiles fp ON fp.id = f.follower_id
  WHERE f.following_id = v_uid
    AND coalesce(fp.account_tier, 'free') <> 'free';

  SELECT
    greatest(
      coalesce((SELECT count(*)::bigint FROM public.post_qualified_views qv JOIN public.posts po ON po.id = qv.post_id WHERE po.author_id = v_uid AND qv.created_at >= now() - interval '90 days'), 0),
      coalesce((SELECT sum(po.views_count)::bigint FROM public.posts po WHERE po.author_id = v_uid AND po.created_at >= now() - interval '90 days'), 0)
    )
  INTO v_views_90d;

  SELECT count(*)::integer INTO v_posts_30d
  FROM public.posts
  WHERE author_id = v_uid
    AND crosspost_source_id IS NULL
    AND created_at >= now() - interval '30 days';

  SELECT EXISTS (SELECT 1 FROM public.creator_payout_accounts WHERE user_id = v_uid) INTO v_has_bank;

  v_t1_ok := (v_followers >= v_cfg.tips_min_followers)
    AND (v_views_90d >= v_cfg.tips_min_views_90d)
    AND (v_account_days >= v_cfg.tips_min_account_days)
    AND (v_posts_30d >= v_cfg.tips_min_posts_30d)
    AND NOT coalesce(v_prof.is_banned, false);

  v_t2_ok := (v_followers >= v_cfg.rewards_min_followers)
    AND (v_ver_followers >= v_cfg.rewards_min_verified_followers)
    AND (v_views_90d >= v_cfg.rewards_min_views_90d)
    AND (v_account_days >= v_cfg.rewards_min_account_days)
    AND (v_posts_30d >= v_cfg.rewards_min_posts_30d)
    AND ((NOT v_cfg.rewards_require_18_plus) OR v_is_18_plus)
    AND ((NOT v_cfg.rewards_require_paid_tier) OR v_is_paid)
    AND v_has_bank
    AND NOT coalesce(v_prof.is_banned, false);

  v_gates_t1 := jsonb_build_array(
    jsonb_build_object('key', 'followers', 'label', 'Followers', 'current', v_followers, 'target', v_cfg.tips_min_followers, 'met', v_followers >= v_cfg.tips_min_followers),
    jsonb_build_object('key', 'views_90d', 'label', 'Views (90 days)', 'current', v_views_90d, 'target', v_cfg.tips_min_views_90d, 'met', v_views_90d >= v_cfg.tips_min_views_90d),
    jsonb_build_object('key', 'posts_30d', 'label', 'Original posts (30d)', 'current', v_posts_30d, 'target', v_cfg.tips_min_posts_30d, 'met', v_posts_30d >= v_cfg.tips_min_posts_30d),
    jsonb_build_object('key', 'account_days', 'label', 'Account age (days)', 'current', v_account_days, 'target', v_cfg.tips_min_account_days, 'met', v_account_days >= v_cfg.tips_min_account_days)
  );

  v_gates_t2 := jsonb_build_array(
    jsonb_build_object('key', 'paid_tier', 'label', 'Active Premium or Org', 'current', CASE WHEN v_is_paid THEN 1 ELSE 0 END, 'target', 1, 'met', (NOT v_cfg.rewards_require_paid_tier) OR v_is_paid),
    jsonb_build_object('key', 'followers', 'label', 'Followers', 'current', v_followers, 'target', v_cfg.rewards_min_followers, 'met', v_followers >= v_cfg.rewards_min_followers),
    jsonb_build_object('key', 'verified_followers', 'label', 'Verified followers', 'current', v_ver_followers, 'target', v_cfg.rewards_min_verified_followers, 'met', v_ver_followers >= v_cfg.rewards_min_verified_followers),
    jsonb_build_object('key', 'views_90d', 'label', 'Qualified views (90d)', 'current', v_views_90d, 'target', v_cfg.rewards_min_views_90d, 'met', v_views_90d >= v_cfg.rewards_min_views_90d),
    jsonb_build_object('key', 'posts_30d', 'label', 'Original posts (30d)', 'current', v_posts_30d, 'target', v_cfg.rewards_min_posts_30d, 'met', v_posts_30d >= v_cfg.rewards_min_posts_30d),
    jsonb_build_object('key', 'account_days', 'label', 'Account age (days)', 'current', v_account_days, 'target', v_cfg.rewards_min_account_days, 'met', v_account_days >= v_cfg.rewards_min_account_days),
    jsonb_build_object('key', 'age_18', 'label', 'Age 18+', 'current', CASE WHEN v_is_18_plus THEN 1 ELSE 0 END, 'target', 1, 'met', (NOT v_cfg.rewards_require_18_plus) OR v_is_18_plus),
    jsonb_build_object('key', 'bank_linked', 'label', 'Verified bank account', 'current', CASE WHEN v_has_bank THEN 1 ELSE 0 END, 'target', 1, 'met', v_has_bank)
  );

  SELECT max(period_end) INTO v_last_cycle_end FROM public.monetization_cycles WHERE status = 'finalized';
  v_last_cycle_end := coalesce(v_last_cycle_end, now() - interval '14 days');

  SELECT q.qualified_views, q.verified_views, q.quality_score, q.tier_multiplier_bps
  INTO v_q_views, v_ver_views, v_q_score, v_mult
  FROM private.compute_creator_quality_stats(v_uid, v_last_cycle_end, now()) q;

  SELECT coalesce(sum(amount_kobo - fee_kobo), 0)::bigint * v_cfg.rewards_pool_bps / 10000
  INTO v_pool_kobo
  FROM public.payments
  WHERE status = 'success'
    AND purpose IN ('subscription', 'org_verification')
    AND paid_at >= v_last_cycle_end;

  IF v_q_score > 0 AND v_pool_kobo > 0 AND coalesce(v_enr.rewards_enabled, false) THEN
    SELECT coalesce(sum((qs.quality_score * qs.tier_multiplier_bps) / 10000), 0)::bigint
    INTO v_total_weight
    FROM public.creator_monetization_profiles cm
    CROSS JOIN LATERAL private.compute_creator_quality_stats(cm.user_id, v_last_cycle_end, now()) qs
    WHERE cm.rewards_enabled = true AND NOT cm.suspended;

    IF v_total_weight > 0 THEN
      v_cap_kobo := (v_pool_kobo * v_cfg.rewards_per_creator_cap_bps) / 10000;
      v_est_kobo := least((v_pool_kobo * ((v_q_score * v_mult) / 10000)) / v_total_weight, v_cap_kobo);
    END IF;
  END IF;

  RETURN jsonb_build_object(
    'has_pin', v_has_pin,
    'virtual_account', CASE WHEN v_has_dva THEN to_jsonb(v_dva) ELSE NULL END,
    'subscription_plan', CASE WHEN v_has_plan THEN to_jsonb(v_plan) ELSE NULL END,
    'my_subscriptions', coalesce((SELECT public.list_my_active_subscriptions()), '[]'::jsonb),
    'balances', jsonb_build_object(
      'available_kobo', greatest(0, v_avail),
      'pending_kobo', greatest(0, v_pending),
      'lifetime_earned_kobo', greatest(0, v_lifetime),
      'estimated_cycle_kobo', greatest(0, v_est_kobo),
      'current_cycle_pool_kobo', greatest(0, v_pool_kobo),
      'current_cycle_quality_score', greatest(0, v_q_score),
      'current_cycle_qualified_views', v_q_views,
      'current_cycle_verified_views', v_ver_views,
      'tier_multiplier_bps', v_mult
    ),
    'enrollment', jsonb_build_object(
      'tips_enabled', coalesce(v_enr.tips_enabled, false),
      'rewards_enabled', coalesce(v_enr.rewards_enabled, false),
      'suspended', coalesce(v_enr.suspended, false),
      'tier1_eligible', v_t1_ok,
      'tier2_eligible', v_t2_ok
    ),
    'config', to_jsonb(v_cfg),
    'tier1_gates', v_gates_t1,
    'tier2_gates', v_gates_t2,
    'accounts', coalesce((
      SELECT jsonb_agg(jsonb_build_object(
        'id', a.id,
        'bank_code', a.bank_code,
        'bank_name', a.bank_name,
        'account_number', a.account_number,
        'account_name', a.account_name,
        'is_default', a.is_default,
        'verified_at', a.verified_at
      ) ORDER BY a.is_default DESC, a.created_at DESC)
      FROM public.creator_payout_accounts a WHERE a.user_id = v_uid
    ), '[]'::jsonb),
    'payout_requests', coalesce((
      SELECT jsonb_agg(jsonb_build_object(
        'id', r.id,
        'reference', r.reference,
        'amount_kobo', r.amount_kobo,
        'transfer_fee_kobo', r.transfer_fee_kobo,
        'stamp_duty_kobo', r.stamp_duty_kobo,
        'net_kobo', r.net_kobo,
        'status', r.status,
        'failure_reason', r.failure_reason,
        'created_at', r.created_at
      ) ORDER BY r.created_at DESC)
      FROM (SELECT * FROM public.creator_payout_requests WHERE user_id = v_uid ORDER BY created_at DESC LIMIT 30) r
    ), '[]'::jsonb),
    'ledger', coalesce((
      SELECT jsonb_agg(jsonb_build_object(
        'id', l.id,
        'entry_type', l.entry_type,
        'amount_kobo', l.amount_kobo,
        'status', l.status,
        'available_at', l.available_at,
        'title', l.title,
        'subtitle', l.subtitle,
        'created_at', l.created_at
      ) ORDER BY l.created_at DESC)
      FROM (SELECT * FROM public.creator_earnings_ledger WHERE user_id = v_uid ORDER BY created_at DESC LIMIT 80) l
    ), '[]'::jsonb)
  );
END;
$$;

-- 16. Service-Role-Only Fulfillment RPCs (DVA & extended charge fulfillment)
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
SET search_path = ''
AS $$
DECLARE
  v_row public.user_virtual_accounts%rowtype;
BEGIN
  IF coalesce(current_setting('request.jwt.claim.role', true), '') <> 'service_role' THEN
    RAISE EXCEPTION 'Forbidden';
  END IF;

  INSERT INTO public.user_virtual_accounts (
    user_id, customer_code, dva_id, bank_name, bank_slug, account_number, account_name, active, updated_at
  ) VALUES (
    p_user_id, btrim(p_customer_code), p_dva_id, btrim(p_bank_name), btrim(coalesce(p_bank_slug, '')),
    btrim(p_account_number), btrim(p_account_name), true, now()
  )
  ON CONFLICT (user_id) DO UPDATE SET
    customer_code = EXCLUDED.customer_code,
    dva_id = EXCLUDED.dva_id,
    bank_name = EXCLUDED.bank_name,
    bank_slug = EXCLUDED.bank_slug,
    account_number = EXCLUDED.account_number,
    account_name = EXCLUDED.account_name,
    active = true,
    updated_at = now()
  RETURNING * INTO v_row;

  RETURN jsonb_build_object('ok', true, 'virtual_account', to_jsonb(v_row));
END;
$$;

CREATE OR REPLACE FUNCTION public.service_credit_dva_deposit(
  p_account_number text,
  p_reference text,
  p_paystack_tx_id bigint,
  p_amount_kobo bigint,
  p_fee_kobo bigint DEFAULT 0,
  p_sender_name text DEFAULT '',
  p_sender_bank text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_va public.user_virtual_accounts%rowtype;
  v_net bigint := greatest(0, p_amount_kobo - greatest(0, coalesce(p_fee_kobo, 0)));
  v_inserted boolean := false;
BEGIN
  IF coalesce(current_setting('request.jwt.claim.role', true), '') <> 'service_role' THEN
    RAISE EXCEPTION 'Forbidden';
  END IF;
  IF p_amount_kobo IS NULL OR p_amount_kobo <= 0 THEN RAISE EXCEPTION 'Invalid deposit amount'; END IF;

  SELECT * INTO v_va FROM public.user_virtual_accounts WHERE account_number = btrim(p_account_number) AND active = true;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Virtual account not found');
  END IF;

  INSERT INTO public.payments (
    user_id, reference, purpose, billing_cycle, amount_kobo, fee_kobo, currency, status, paystack_tx_id, channel, paid_at, metadata
  ) VALUES (
    v_va.user_id, btrim(p_reference), 'wallet_deposit', 'one_time', p_amount_kobo, greatest(0, coalesce(p_fee_kobo, 0)),
    'NGN', 'success', p_paystack_tx_id, 'dedicated_nuban', now(),
    jsonb_build_object('sender_name', p_sender_name, 'sender_bank', p_sender_bank, 'account_number', p_account_number)
  )
  ON CONFLICT (reference) DO NOTHING
  RETURNING true INTO v_inserted;

  IF NOT coalesce(v_inserted, false) THEN
    RETURN jsonb_build_object('ok', true, 'already_credited', true);
  END IF;

  INSERT INTO public.creator_earnings_ledger (
    user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata
  ) VALUES (
    v_va.user_id, 'wallet_deposit', v_net, 'available', now(), 'dva:' || btrim(p_reference),
    'Bank transfer deposit',
    coalesce(nullif(btrim(p_sender_name), ''), v_va.bank_name) || CASE WHEN coalesce(p_fee_kobo, 0) > 0 THEN ' · Fee ₦' || to_char(p_fee_kobo / 100.0, 'FM999,990.00') ELSE '' END,
    jsonb_build_object('reference', p_reference, 'gross_kobo', p_amount_kobo, 'fee_kobo', coalesce(p_fee_kobo, 0))
  ) ON CONFLICT (source_ref) DO NOTHING;

  PERFORM private.enqueue_kruz_notification(
    v_va.user_id, NULL, 'account',
    'Wallet funded: ₦' || to_char(v_net / 100.0, 'FM999,999,990.00'),
    'Your bank transfer deposit is now available in your Kruz Cash Wallet.',
    'pulse', NULL, 'kruz_account', '{}'::jsonb
  );

  RETURN jsonb_build_object('ok', true, 'credited', true, 'user_id', v_va.user_id, 'net_kobo', v_net);
END;
$$;

CREATE OR REPLACE FUNCTION public.service_fulfill_paystack_charge(
  p_reference text,
  p_paystack_tx_id bigint,
  p_amount_kobo bigint,
  p_currency text,
  p_channel text DEFAULT 'card',
  p_fee_kobo bigint DEFAULT 0
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_pay public.payments%rowtype;
  v_cfg public.monetization_config%rowtype;
  v_is_org boolean;
  v_days integer;
  v_net bigint;
  v_sender_name text;
BEGIN
  IF coalesce(current_setting('request.jwt.claim.role', true), '') <> 'service_role' THEN
    RAISE EXCEPTION 'Forbidden';
  END IF;

  SELECT * INTO v_pay FROM public.payments WHERE reference = p_reference FOR UPDATE;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Payment reference not found');
  END IF;

  IF v_pay.status = 'success' THEN
    RETURN jsonb_build_object('ok', true, 'already_fulfilled', true, 'purpose', v_pay.purpose, 'plan_id', v_pay.plan_id);
  END IF;

  IF upper(coalesce(p_currency, '')) <> 'NGN' OR p_amount_kobo <> v_pay.amount_kobo THEN
    RAISE EXCEPTION 'Payment amount or currency mismatch';
  END IF;

  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;

  UPDATE public.payments SET
    status = 'success',
    paystack_tx_id = p_paystack_tx_id,
    channel = coalesce(p_channel, 'card'),
    fee_kobo = greatest(0, coalesce(p_fee_kobo, 0)),
    paid_at = now()
  WHERE id = v_pay.id
  RETURNING * INTO v_pay;

  IF v_pay.purpose = 'wallet_deposit' THEN
    v_net := greatest(0, v_pay.amount_kobo - greatest(0, coalesce(p_fee_kobo, 0)));
    INSERT INTO public.creator_earnings_ledger (
      user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata
    ) VALUES (
      v_pay.user_id, 'wallet_deposit', v_net, 'available', now(), 'dep:' || v_pay.reference,
      'Wallet deposit (' || replace(coalesce(p_channel, 'bank_transfer'), '_', ' ') || ')',
      'Gross ₦' || to_char(v_pay.amount_kobo / 100.0, 'FM999,999,990.00') || CASE WHEN coalesce(p_fee_kobo, 0) > 0 THEN ' · Fee ₦' || to_char(p_fee_kobo / 100.0, 'FM999,990.00') ELSE '' END,
      jsonb_build_object('payment_reference', v_pay.reference, 'channel', p_channel)
    ) ON CONFLICT (source_ref) DO NOTHING;

    PERFORM private.enqueue_kruz_notification(
      v_pay.user_id, NULL, 'account',
      'Wallet funded: ₦' || to_char(v_net / 100.0, 'FM999,999,990.00'),
      'Your deposit is now available in your Kruz Cash Wallet.',
      'pulse', NULL, 'kruz_account', '{}'::jsonb
    );

  ELSIF v_pay.purpose IN ('subscription', 'org_verification') AND v_pay.plan_id IS NOT NULL THEN
    v_is_org := v_pay.plan_id IN ('org_starter', 'org_growth', 'org_scale', 'org_custom');
    v_days := CASE WHEN v_pay.billing_cycle = 'annual' THEN 365 ELSE 30 END;

    UPDATE public.profiles SET
      account_tier = v_pay.plan_id,
      avatar_shape = CASE WHEN v_is_org THEN 'square' ELSE 'circle' END,
      verified_since = coalesce(verified_since, now())
    WHERE id = v_pay.user_id;

    INSERT INTO public.subscriptions (
      user_id, tier, status, started_at, expires_at, provider, provider_reference, billing_cycle, amount_kobo
    ) VALUES (
      v_pay.user_id, v_pay.plan_id, 'active', now(), now() + make_interval(days => v_days),
      'paystack', v_pay.reference, v_pay.billing_cycle, v_pay.amount_kobo
    )
    ON CONFLICT (user_id) DO UPDATE SET
      tier = EXCLUDED.tier,
      status = 'active',
      started_at = now(),
      expires_at = greatest(coalesce(public.subscriptions.expires_at, now()), now()) + make_interval(days => v_days),
      provider = 'paystack',
      provider_reference = EXCLUDED.provider_reference,
      billing_cycle = EXCLUDED.billing_cycle,
      amount_kobo = EXCLUDED.amount_kobo;

    IF v_pay.verification_request_id IS NOT NULL THEN
      UPDATE public.verification_requests SET
        payment_status = 'paid',
        payment_reference = v_pay.reference
      WHERE id = v_pay.verification_request_id;
    END IF;

    PERFORM private.enqueue_kruz_notification(
      v_pay.user_id, NULL, 'verification',
      'Kruz subscription active',
      'Your ' || replace(v_pay.plan_id, '_', ' ') || ' plan is now active via Paystack.',
      'pulse', NULL, 'kruz_account', '{}'::jsonb
    );

  ELSIF v_pay.purpose = 'creator_tip' AND v_pay.target_creator_id IS NOT NULL THEN
    v_net := (v_pay.amount_kobo * (10000 - v_cfg.tips_platform_fee_bps)) / 10000;
    SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_sender_name FROM public.profiles WHERE id = v_pay.user_id;

    INSERT INTO public.creator_earnings_ledger (
      user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata
    ) VALUES (
      v_pay.target_creator_id, 'creator_tip', v_net, 'pending',
      now() + make_interval(days => v_cfg.hold_days),
      'tip:' || v_pay.reference,
      'Tip from ' || v_sender_name,
      'Gross ₦' || to_char(v_pay.amount_kobo / 100.0, 'FM999,999,990.00') || ' · 5% fee',
      jsonb_build_object('payment_reference', v_pay.reference, 'sender_id', v_pay.user_id)
    ) ON CONFLICT (source_ref) DO NOTHING;

    PERFORM private.enqueue_kruz_notification(
      v_pay.target_creator_id, v_pay.user_id, 'account',
      v_sender_name || ' sent you a tip',
      '₦' || to_char(v_net / 100.0, 'FM999,999,990.00') || ' added to your Cash Wallet (pending hold).',
      'pulse', NULL, 'kruz_account', '{}'::jsonb
    );

  ELSIF v_pay.purpose = 'creator_subscription' AND v_pay.target_creator_id IS NOT NULL THEN
    v_net := (v_pay.amount_kobo * (10000 - v_cfg.subscription_platform_fee_bps)) / 10000;
    SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_sender_name FROM public.profiles WHERE id = v_pay.user_id;

    INSERT INTO public.creator_subscriptions (
      creator_id, subscriber_id, plan_price_kobo, status, provider, provider_reference, started_at, expires_at
    ) VALUES (
      v_pay.target_creator_id, v_pay.user_id, v_pay.amount_kobo, 'active', 'paystack', v_pay.reference, now(), now() + interval '30 days'
    )
    ON CONFLICT (creator_id, subscriber_id) DO UPDATE SET
      plan_price_kobo = EXCLUDED.plan_price_kobo,
      status = 'active',
      provider = 'paystack',
      provider_reference = EXCLUDED.provider_reference,
      expires_at = greatest(public.creator_subscriptions.expires_at, now()) + interval '30 days';

    PERFORM private.refresh_creator_sub_count(v_pay.target_creator_id);

    INSERT INTO public.creator_earnings_ledger (
      user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata
    ) VALUES (
      v_pay.target_creator_id, 'subscription_earned', v_net, 'pending',
      now() + make_interval(days => v_cfg.hold_days),
      'csub:' || v_pay.reference,
      'New subscriber: ' || v_sender_name,
      'Monthly subscription · ' || (v_cfg.subscription_platform_fee_bps / 100.0) || '% fee',
      jsonb_build_object('payment_reference', v_pay.reference, 'subscriber_id', v_pay.user_id)
    ) ON CONFLICT (source_ref) DO NOTHING;

    PERFORM private.enqueue_kruz_notification(
      v_pay.target_creator_id, v_pay.user_id, 'account',
      v_sender_name || ' subscribed to you!',
      '₦' || to_char(v_net / 100.0, 'FM999,999,990.00') || ' added to your Cash Wallet (pending hold).',
      'pulse', NULL, 'kruz_account', '{}'::jsonb
    );
  END IF;

  RETURN jsonb_build_object('ok', true, 'fulfilled', true, 'purpose', v_pay.purpose, 'plan_id', v_pay.plan_id);
END;
$$;

-- 17. Admin RPCs for v42
CREATE OR REPLACE FUNCTION public.admin_list_p2p_transfers(p_limit integer DEFAULT 80)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  RETURN coalesce((
    SELECT jsonb_agg(jsonb_build_object(
      'id', t.id,
      'reference', t.reference,
      'sender_handle', s.handle,
      'recipient_handle', r.handle,
      'amount_kobo', t.amount_kobo,
      'note', t.note,
      'created_at', t.created_at
    ) ORDER BY t.created_at DESC)
    FROM (
      SELECT * FROM public.wallet_p2p_transfers
      ORDER BY created_at DESC
      LIMIT greatest(1, least(coalesce(p_limit, 80), 200))
    ) t
    LEFT JOIN public.profiles s ON s.id = t.sender_id
    LEFT JOIN public.profiles r ON r.id = t.recipient_id
  ), '[]'::jsonb);
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_list_creator_subscriptions(p_limit integer DEFAULT 80)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  RETURN coalesce((
    SELECT jsonb_agg(jsonb_build_object(
      'id', cs.id,
      'creator_handle', c.handle,
      'subscriber_handle', sub.handle,
      'plan_price_kobo', cs.plan_price_kobo,
      'provider', cs.provider,
      'status', cs.status,
      'expires_at', cs.expires_at,
      'started_at', cs.started_at
    ) ORDER BY cs.started_at DESC)
    FROM (
      SELECT * FROM public.creator_subscriptions
      ORDER BY started_at DESC
      LIMIT greatest(1, least(coalesce(p_limit, 80), 200))
    ) cs
    LEFT JOIN public.profiles c ON c.id = cs.creator_id
    LEFT JOIN public.profiles sub ON sub.id = cs.subscriber_id
  ), '[]'::jsonb);
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_update_monetization_config(p_patch jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin uuid := (SELECT auth.uid());
  v_cfg public.monetization_config%rowtype;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;

  UPDATE public.monetization_config SET
    tips_min_followers = coalesce((p_patch ->> 'tips_min_followers')::integer, tips_min_followers),
    tips_min_views_90d = coalesce((p_patch ->> 'tips_min_views_90d')::integer, tips_min_views_90d),
    tips_min_account_days = coalesce((p_patch ->> 'tips_min_account_days')::integer, tips_min_account_days),
    tips_min_posts_30d = coalesce((p_patch ->> 'tips_min_posts_30d')::integer, tips_min_posts_30d),
    tips_platform_fee_bps = greatest(0, least(3000, coalesce((p_patch ->> 'tips_platform_fee_bps')::integer, tips_platform_fee_bps))),
    rewards_min_followers = coalesce((p_patch ->> 'rewards_min_followers')::integer, rewards_min_followers),
    rewards_min_verified_followers = coalesce((p_patch ->> 'rewards_min_verified_followers')::integer, rewards_min_verified_followers),
    rewards_min_views_90d = coalesce((p_patch ->> 'rewards_min_views_90d')::integer, rewards_min_views_90d),
    rewards_min_account_days = coalesce((p_patch ->> 'rewards_min_account_days')::integer, rewards_min_account_days),
    rewards_min_posts_30d = coalesce((p_patch ->> 'rewards_min_posts_30d')::integer, rewards_min_posts_30d),
    rewards_pool_bps = greatest(0, least(8000, coalesce((p_patch ->> 'rewards_pool_bps')::integer, rewards_pool_bps))),
    rewards_per_creator_cap_bps = greatest(100, least(10000, coalesce((p_patch ->> 'rewards_per_creator_cap_bps')::integer, rewards_per_creator_cap_bps))),
    min_withdrawal_kobo = greatest(50000, coalesce((p_patch ->> 'min_withdrawal_kobo')::bigint, min_withdrawal_kobo)),
    auto_payout_max_kobo = greatest(50000, coalesce((p_patch ->> 'auto_payout_max_kobo')::bigint, auto_payout_max_kobo)),
    auto_payouts_enabled = coalesce((p_patch ->> 'auto_payouts_enabled')::boolean, auto_payouts_enabled),
    hold_days = greatest(0, least(30, coalesce((p_patch ->> 'hold_days')::integer, hold_days))),
    wallet_deposits_enabled = coalesce((p_patch ->> 'wallet_deposits_enabled')::boolean, wallet_deposits_enabled),
    p2p_transfers_enabled = coalesce((p_patch ->> 'p2p_transfers_enabled')::boolean, p2p_transfers_enabled),
    creator_subscriptions_enabled = coalesce((p_patch ->> 'creator_subscriptions_enabled')::boolean, creator_subscriptions_enabled),
    subscription_platform_fee_bps = greatest(0, least(3000, coalesce((p_patch ->> 'subscription_platform_fee_bps')::integer, subscription_platform_fee_bps))),
    p2p_min_kobo = greatest(5000, coalesce((p_patch ->> 'p2p_min_kobo')::bigint, p2p_min_kobo)),
    p2p_max_tx_kobo = greatest(10000, coalesce((p_patch ->> 'p2p_max_tx_kobo')::bigint, p2p_max_tx_kobo)),
    p2p_daily_limit_kobo = greatest(10000, coalesce((p_patch ->> 'p2p_daily_limit_kobo')::bigint, p2p_daily_limit_kobo)),
    updated_by = v_admin,
    updated_at = now()
  WHERE id = 1
  RETURNING * INTO v_cfg;

  RETURN jsonb_build_object('ok', true, 'config', to_jsonb(v_cfg));
END;
$$;

-- Strict RPC permissions
REVOKE ALL ON FUNCTION public.get_wallet_pin_status() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_wallet_pin_status() TO authenticated;
REVOKE ALL ON FUNCTION public.set_wallet_pin(text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.set_wallet_pin(text, text) TO authenticated;
REVOKE ALL ON FUNCTION public.send_wallet_p2p(text, bigint, text, text, uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.send_wallet_p2p(text, bigint, text, text, uuid) TO authenticated;
REVOKE ALL ON FUNCTION public.tip_creator_from_wallet(uuid, bigint, text, uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.tip_creator_from_wallet(uuid, bigint, text, uuid, text) TO authenticated;
REVOKE ALL ON FUNCTION public.upsert_my_creator_subscription_plan(boolean, text, text, bigint, jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.upsert_my_creator_subscription_plan(boolean, text, text, bigint, jsonb) TO authenticated;
REVOKE ALL ON FUNCTION public.get_creator_monetization_public(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_creator_monetization_public(text) TO authenticated;
REVOKE ALL ON FUNCTION public.subscribe_to_creator_from_wallet(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.subscribe_to_creator_from_wallet(uuid, text) TO authenticated;
REVOKE ALL ON FUNCTION public.list_my_creator_subscribers() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.list_my_creator_subscribers() TO authenticated;
REVOKE ALL ON FUNCTION public.list_my_active_subscriptions() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.list_my_active_subscriptions() TO authenticated;
REVOKE ALL ON FUNCTION public.pay_kruz_premium_from_wallet(text, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.pay_kruz_premium_from_wallet(text, text, text) TO authenticated;

REVOKE ALL ON FUNCTION public.service_save_virtual_account(uuid, text, bigint, text, text, text, text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.service_save_virtual_account(uuid, text, bigint, text, text, text, text) TO service_role;
REVOKE ALL ON FUNCTION public.service_credit_dva_deposit(text, text, bigint, bigint, bigint, text, text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.service_credit_dva_deposit(text, text, bigint, bigint, bigint, text, text) TO service_role;
REVOKE ALL ON FUNCTION public.service_fulfill_paystack_charge(text, bigint, bigint, text, text, bigint) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.service_fulfill_paystack_charge(text, bigint, bigint, text, text, bigint) TO service_role;

REVOKE ALL ON FUNCTION public.admin_list_p2p_transfers(integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_list_p2p_transfers(integer) TO authenticated;
REVOKE ALL ON FUNCTION public.admin_list_creator_subscriptions(integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_list_creator_subscriptions(integer) TO authenticated;
REVOKE ALL ON FUNCTION public.admin_update_monetization_config(jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_update_monetization_config(jsonb) TO authenticated;
