-- v41: Paystack NGN Payments, Dual Wallet (Cash NGN kobo ledger + KZ Points),
-- Creator Payout Accounts, Monetization Milestones, Qualified Views, & Pool-Based Reward Cycles.
-- All NGN monetary amounts are strictly BIGINT kobo (100 kobo = 1.00 NGN).
-- Strictly separated from non-cash profiles.kz_balance.

-- 1. Inbound Paystack Payments
CREATE TABLE IF NOT EXISTS public.payments (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  reference text NOT NULL UNIQUE,
  purpose text NOT NULL CHECK (purpose IN ('subscription', 'org_verification', 'creator_tip')),
  plan_id text,
  billing_cycle text NOT NULL DEFAULT 'monthly' CHECK (billing_cycle IN ('monthly', 'annual', 'one_time')),
  target_creator_id uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  verification_request_id uuid REFERENCES public.verification_requests(id) ON DELETE SET NULL,
  amount_kobo bigint NOT NULL CHECK (amount_kobo > 0),
  fee_kobo bigint NOT NULL DEFAULT 0 CHECK (fee_kobo >= 0),
  currency text NOT NULL DEFAULT 'NGN' CHECK (currency = 'NGN'),
  status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'success', 'failed', 'refunded')),
  paystack_tx_id bigint,
  channel text,
  metadata jsonb NOT NULL DEFAULT '{}'::jsonb,
  paid_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_payments_user_created ON public.payments (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_payments_status_created ON public.payments (status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_payments_target_creator ON public.payments (target_creator_id) WHERE target_creator_id IS NOT NULL;

ALTER TABLE public.payments ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS payments_select_own ON public.payments;
CREATE POLICY payments_select_own ON public.payments
  FOR SELECT TO authenticated
  USING ((SELECT auth.uid()) = user_id);

-- 2. Extend existing subscriptions & verification_requests tables
ALTER TABLE public.subscriptions
  ADD COLUMN IF NOT EXISTS provider text NOT NULL DEFAULT 'kruz',
  ADD COLUMN IF NOT EXISTS provider_reference text,
  ADD COLUMN IF NOT EXISTS billing_cycle text NOT NULL DEFAULT 'monthly',
  ADD COLUMN IF NOT EXISTS amount_kobo bigint NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS auto_renew boolean NOT NULL DEFAULT false;

ALTER TABLE public.verification_requests
  ADD COLUMN IF NOT EXISTS payment_status text NOT NULL DEFAULT 'unpaid',
  ADD COLUMN IF NOT EXISTS payment_reference text;

-- 3. Creator Payout Bank Accounts (Nigerian NUBAN + Paystack recipient_code)
CREATE TABLE IF NOT EXISTS public.creator_payout_accounts (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  bank_code text NOT NULL,
  bank_name text NOT NULL,
  account_number text NOT NULL CHECK (account_number ~ '^[0-9]{10}$'),
  account_name text NOT NULL,
  recipient_code text NOT NULL,
  is_default boolean NOT NULL DEFAULT true,
  verified_at timestamptz NOT NULL DEFAULT now(),
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (user_id, bank_code, account_number)
);

CREATE INDEX IF NOT EXISTS idx_payout_accounts_user ON public.creator_payout_accounts (user_id);

ALTER TABLE public.creator_payout_accounts ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS payout_accounts_select_own ON public.creator_payout_accounts;
CREATE POLICY payout_accounts_select_own ON public.creator_payout_accounts
  FOR SELECT TO authenticated
  USING ((SELECT auth.uid()) = user_id);
DROP POLICY IF EXISTS payout_accounts_delete_own ON public.creator_payout_accounts;
CREATE POLICY payout_accounts_delete_own ON public.creator_payout_accounts
  FOR DELETE TO authenticated
  USING ((SELECT auth.uid()) = user_id);

-- 4. Monetization Reward Cycles (declared before ledger FK)
CREATE TABLE IF NOT EXISTS public.monetization_cycles (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  label text NOT NULL,
  period_start timestamptz NOT NULL,
  period_end timestamptz NOT NULL,
  pool_kobo bigint NOT NULL CHECK (pool_kobo >= 0),
  distributed_kobo bigint NOT NULL DEFAULT 0 CHECK (distributed_kobo >= 0),
  total_quality_weight bigint NOT NULL DEFAULT 0,
  eligible_creators_count integer NOT NULL DEFAULT 0,
  status text NOT NULL DEFAULT 'finalized' CHECK (status IN ('open', 'finalized')),
  finalized_by uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  finalized_at timestamptz NOT NULL DEFAULT now(),
  CHECK (distributed_kobo <= pool_kobo)
);

ALTER TABLE public.monetization_cycles ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS monetization_cycles_select_auth ON public.monetization_cycles;
CREATE POLICY monetization_cycles_select_auth ON public.monetization_cycles
  FOR SELECT TO authenticated
  USING (status = 'finalized');

CREATE TABLE IF NOT EXISTS public.monetization_cycle_allocations (
  cycle_id uuid NOT NULL REFERENCES public.monetization_cycles(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  qualified_views integer NOT NULL DEFAULT 0,
  verified_views integer NOT NULL DEFAULT 0,
  quality_score bigint NOT NULL DEFAULT 0,
  tier_multiplier_bps integer NOT NULL DEFAULT 10000,
  payout_kobo bigint NOT NULL DEFAULT 0 CHECK (payout_kobo >= 0),
  PRIMARY KEY (cycle_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_cycle_allocations_user ON public.monetization_cycle_allocations (user_id);

ALTER TABLE public.monetization_cycle_allocations ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS cycle_allocations_select_own ON public.monetization_cycle_allocations;
CREATE POLICY cycle_allocations_select_own ON public.monetization_cycle_allocations
  FOR SELECT TO authenticated
  USING ((SELECT auth.uid()) = user_id);

-- 5. Append-only Creator Earnings Ledger (strictly integer kobo)
CREATE TABLE IF NOT EXISTS public.creator_earnings_ledger (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  entry_type text NOT NULL CHECK (entry_type IN ('content_reward', 'creator_tip', 'withdrawal_hold', 'withdrawal_refund', 'admin_adjustment')),
  amount_kobo bigint NOT NULL,
  status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'available', 'settled')),
  available_at timestamptz NOT NULL DEFAULT now(),
  source_ref text NOT NULL UNIQUE,
  cycle_id uuid REFERENCES public.monetization_cycles(id) ON DELETE SET NULL,
  title text NOT NULL,
  subtitle text NOT NULL DEFAULT '',
  metadata jsonb NOT NULL DEFAULT '{}'::jsonb,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_earnings_ledger_user_created ON public.creator_earnings_ledger (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_earnings_ledger_pending_mature ON public.creator_earnings_ledger (user_id, available_at) WHERE status = 'pending';

ALTER TABLE public.creator_earnings_ledger ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS earnings_ledger_select_own ON public.creator_earnings_ledger;
CREATE POLICY earnings_ledger_select_own ON public.creator_earnings_ledger
  FOR SELECT TO authenticated
  USING ((SELECT auth.uid()) = user_id);

-- 6. Creator Bank Withdrawal Requests
CREATE TABLE IF NOT EXISTS public.creator_payout_requests (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  payout_account_id uuid NOT NULL REFERENCES public.creator_payout_accounts(id) ON DELETE RESTRICT,
  reference text NOT NULL UNIQUE,
  amount_kobo bigint NOT NULL CHECK (amount_kobo > 0),
  transfer_fee_kobo bigint NOT NULL CHECK (transfer_fee_kobo >= 0),
  stamp_duty_kobo bigint NOT NULL CHECK (stamp_duty_kobo >= 0),
  net_kobo bigint NOT NULL CHECK (net_kobo > 0),
  status text NOT NULL DEFAULT 'pending_review' CHECK (status IN ('pending_review', 'processing', 'success', 'failed', 'reversed', 'rejected')),
  paystack_transfer_code text,
  reviewed_by uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  reviewed_at timestamptz,
  failure_reason text NOT NULL DEFAULT '',
  created_at timestamptz NOT NULL DEFAULT now(),
  CHECK (net_kobo + transfer_fee_kobo + stamp_duty_kobo = amount_kobo)
);

CREATE INDEX IF NOT EXISTS idx_payout_requests_user_created ON public.creator_payout_requests (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_payout_requests_status_created ON public.creator_payout_requests (status, created_at DESC);

ALTER TABLE public.creator_payout_requests ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS payout_requests_select_own ON public.creator_payout_requests;
CREATE POLICY payout_requests_select_own ON public.creator_payout_requests
  FOR SELECT TO authenticated
  USING ((SELECT auth.uid()) = user_id);

-- 7. Live-Tunable Monetization Milestones & Rules Singleton
CREATE TABLE IF NOT EXISTS public.monetization_config (
  id integer PRIMARY KEY CHECK (id = 1),
  tips_min_followers integer NOT NULL DEFAULT 100,
  tips_min_views_90d integer NOT NULL DEFAULT 5000,
  tips_min_account_days integer NOT NULL DEFAULT 14,
  tips_min_posts_30d integer NOT NULL DEFAULT 5,
  tips_platform_fee_bps integer NOT NULL DEFAULT 500 CHECK (tips_platform_fee_bps BETWEEN 0 AND 3000),
  rewards_min_followers integer NOT NULL DEFAULT 500,
  rewards_min_verified_followers integer NOT NULL DEFAULT 25,
  rewards_min_views_90d integer NOT NULL DEFAULT 50000,
  rewards_min_account_days integer NOT NULL DEFAULT 30,
  rewards_min_posts_30d integer NOT NULL DEFAULT 10,
  rewards_require_18_plus boolean NOT NULL DEFAULT true,
  rewards_require_paid_tier boolean NOT NULL DEFAULT true,
  rewards_pool_bps integer NOT NULL DEFAULT 4000 CHECK (rewards_pool_bps BETWEEN 0 AND 8000),
  rewards_per_creator_cap_bps integer NOT NULL DEFAULT 1500 CHECK (rewards_per_creator_cap_bps BETWEEN 100 AND 10000),
  min_withdrawal_kobo bigint NOT NULL DEFAULT 200000 CHECK (min_withdrawal_kobo >= 50000),
  auto_payout_max_kobo bigint NOT NULL DEFAULT 2500000,
  auto_payouts_enabled boolean NOT NULL DEFAULT false,
  hold_days integer NOT NULL DEFAULT 7 CHECK (hold_days BETWEEN 0 AND 30),
  daily_withdrawal_limit_kobo bigint NOT NULL DEFAULT 50000000,
  updated_by uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  updated_at timestamptz NOT NULL DEFAULT now()
);

INSERT INTO public.monetization_config (id) VALUES (1) ON CONFLICT (id) DO NOTHING;

ALTER TABLE public.monetization_config ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS monetization_config_select_auth ON public.monetization_config;
CREATE POLICY monetization_config_select_auth ON public.monetization_config
  FOR SELECT TO authenticated
  USING (true);

-- 8. Creator Enrollment Profiles
CREATE TABLE IF NOT EXISTS public.creator_monetization_profiles (
  user_id uuid PRIMARY KEY REFERENCES public.profiles(id) ON DELETE CASCADE,
  tips_enabled boolean NOT NULL DEFAULT false,
  rewards_enabled boolean NOT NULL DEFAULT false,
  enrolled_at timestamptz,
  suspended boolean NOT NULL DEFAULT false,
  suspension_reason text NOT NULL DEFAULT '',
  updated_at timestamptz NOT NULL DEFAULT now()
);

ALTER TABLE public.creator_monetization_profiles ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS creator_monetization_select_own ON public.creator_monetization_profiles;
CREATE POLICY creator_monetization_select_own ON public.creator_monetization_profiles
  FOR SELECT TO authenticated
  USING ((SELECT auth.uid()) = user_id);

-- 9. Deduplicated Qualified Post Views (1 per viewer per post per UTC day)
CREATE TABLE IF NOT EXISTS public.post_qualified_views (
  post_id uuid NOT NULL REFERENCES public.posts(id) ON DELETE CASCADE,
  viewer_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  view_day date NOT NULL DEFAULT ((now() AT TIME ZONE 'UTC')::date),
  viewer_tier text NOT NULL DEFAULT 'free',
  dwell_ms integer NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (post_id, viewer_id, view_day)
);

CREATE INDEX IF NOT EXISTS idx_qualified_views_day_post ON public.post_qualified_views (view_day DESC, post_id);

ALTER TABLE public.post_qualified_views ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS qualified_views_select_own ON public.post_qualified_views;
CREATE POLICY qualified_views_select_own ON public.post_qualified_views
  FOR SELECT TO authenticated
  USING ((SELECT auth.uid()) = viewer_id);

-- Helper: exact Paystack Nigeria transfer fee + NTA stamp duty in kobo (matches KruzMonetization.lean)
CREATE OR REPLACE FUNCTION private.calc_withdrawal_fees_kobo(p_amount_kobo bigint)
RETURNS TABLE(transfer_fee_kobo bigint, stamp_duty_kobo bigint, net_kobo bigint)
LANGUAGE sql
IMMUTABLE
SET search_path = ''
AS $$
  SELECT
    CASE
      WHEN p_amount_kobo <= 500000 THEN 1000::bigint
      WHEN p_amount_kobo <= 5000000 THEN 2500::bigint
      ELSE 5000::bigint
    END AS transfer_fee_kobo,
    CASE
      WHEN p_amount_kobo >= 1000000 THEN 5000::bigint
      ELSE 0::bigint
    END AS stamp_duty_kobo,
    p_amount_kobo
      - CASE
          WHEN p_amount_kobo <= 500000 THEN 1000::bigint
          WHEN p_amount_kobo <= 5000000 THEN 2500::bigint
          ELSE 5000::bigint
        END
      - CASE
          WHEN p_amount_kobo >= 1000000 THEN 5000::bigint
          ELSE 0::bigint
        END AS net_kobo;
$$;

-- Helper: compute real creator quality score over a window from live Kruz tables
CREATE OR REPLACE FUNCTION private.compute_creator_quality_stats(
  p_user_id uuid,
  p_start timestamptz,
  p_end timestamptz
)
RETURNS TABLE(
  qualified_views integer,
  verified_views integer,
  quality_score bigint,
  tier_multiplier_bps integer
)
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_tier text := 'free';
  v_q_views integer := 0;
  v_ver_views integer := 0;
  v_view_pts bigint := 0;
  v_eng_pts bigint := 0;
  v_reply_pts bigint := 0;
  v_mult integer := 10000;
BEGIN
  SELECT coalesce(account_tier, 'free') INTO v_tier FROM public.profiles WHERE id = p_user_id;
  v_mult := CASE
    WHEN v_tier IN ('premium_pro', 'org_starter', 'org_growth', 'org_scale', 'org_custom') THEN 12500
    ELSE 10000
  END;

  -- Deduplicated views on user's original posts in window
  SELECT
    count(*)::integer,
    count(*) FILTER (WHERE qv.viewer_tier <> 'free')::integer,
    coalesce(sum(
      CASE
        WHEN qv.viewer_tier IN ('premium_pro', 'org_starter', 'org_growth', 'org_scale', 'org_custom') THEN 8
        WHEN qv.viewer_tier <> 'free' THEN 5
        ELSE 1
      END * CASE WHEN po.kind = 'reel' THEN 125 ELSE 100 END / 100
    ), 0)::bigint
  INTO v_q_views, v_ver_views, v_view_pts
  FROM public.post_qualified_views qv
  JOIN public.posts po ON po.id = qv.post_id
  WHERE po.author_id = p_user_id
    AND po.crosspost_source_id IS NULL
    AND qv.created_at >= p_start
    AND qv.created_at <= p_end;

  -- Non-self engagements (Bookmarks > Reposts > Likes), weighted by viewer tier
  SELECT coalesce(sum(
    CASE pe.kind
      WHEN 'bookmark' THEN CASE WHEN vp.account_tier <> 'free' THEN 20 ELSE 12 END
      WHEN 'repost' THEN CASE WHEN vp.account_tier <> 'free' THEN 15 ELSE 8 END
      WHEN 'like' THEN CASE WHEN vp.account_tier <> 'free' THEN 6 ELSE 3 END
      ELSE 0
    END
  ), 0)::bigint
  INTO v_eng_pts
  FROM public.post_engagements pe
  JOIN public.posts po ON po.id = pe.post_id
  JOIN public.profiles vp ON vp.id = pe.user_id
  WHERE po.author_id = p_user_id
    AND po.crosspost_source_id IS NULL
    AND pe.user_id <> p_user_id
    AND pe.created_at >= p_start
    AND pe.created_at <= p_end;

  -- Meaningful non-self replies/comments (>= 12 chars)
  SELECT coalesce(sum(
    CASE WHEN vp.account_tier <> 'free' THEN 18 ELSE 10 END
  ), 0)::bigint
  INTO v_reply_pts
  FROM public.post_comments pc
  JOIN public.posts po ON po.id = pc.post_id
  JOIN public.profiles vp ON vp.id = pc.author_id
  WHERE po.author_id = p_user_id
    AND po.crosspost_source_id IS NULL
    AND pc.author_id <> p_user_id
    AND char_length(btrim(coalesce(pc.body, ''))) >= 12
    AND pc.created_at >= p_start
    AND pc.created_at <= p_end;

  RETURN QUERY SELECT v_q_views, v_ver_views, (v_view_pts + v_eng_pts + v_reply_pts), v_mult;
END;
$$;

-- Helper: mature elapsed pending ledger entries for a user
CREATE OR REPLACE FUNCTION private.mature_user_earnings(p_user_id uuid)
RETURNS void
LANGUAGE sql
SECURITY DEFINER
SET search_path = ''
AS $$
  UPDATE public.creator_earnings_ledger
  SET status = 'available'
  WHERE user_id = p_user_id
    AND status = 'pending'
    AND available_at <= now();
$$;

-- 10. Public User RPCs
CREATE OR REPLACE FUNCTION public.record_qualified_post_view(
  p_post_id uuid,
  p_dwell_ms integer DEFAULT 3000
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_author uuid;
  v_tier text;
  v_banned boolean;
  v_inserted boolean := false;
BEGIN
  IF v_uid IS NULL OR p_post_id IS NULL THEN
    RETURN jsonb_build_object('ok', false);
  END IF;

  SELECT author_id INTO v_author FROM public.posts WHERE id = p_post_id;
  IF NOT FOUND OR v_author = v_uid THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'self_or_missing');
  END IF;

  SELECT coalesce(account_tier, 'free'), coalesce(is_banned, false)
  INTO v_tier, v_banned
  FROM public.profiles WHERE id = v_uid;

  IF v_banned THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'banned');
  END IF;

  INSERT INTO public.post_qualified_views (post_id, viewer_id, view_day, viewer_tier, dwell_ms)
  VALUES (p_post_id, v_uid, (now() AT TIME ZONE 'UTC')::date, v_tier, greatest(0, least(coalesce(p_dwell_ms, 0), 600000)))
  ON CONFLICT (post_id, viewer_id, view_day) DO NOTHING
  RETURNING true INTO v_inserted;

  IF coalesce(v_inserted, false) THEN
    UPDATE public.posts SET views_count = views_count + 1 WHERE id = p_post_id;
  END IF;

  RETURN jsonb_build_object('ok', true, 'recorded', coalesce(v_inserted, false));
END;
$$;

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

  SELECT
    coalesce(sum(amount_kobo) FILTER (WHERE status = 'available'), 0)::bigint,
    coalesce(sum(amount_kobo) FILTER (WHERE status = 'pending'), 0)::bigint,
    coalesce(sum(amount_kobo) FILTER (WHERE entry_type IN ('content_reward', 'creator_tip') AND amount_kobo > 0), 0)::bigint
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
      FROM (SELECT * FROM public.creator_earnings_ledger WHERE user_id = v_uid ORDER BY created_at DESC LIMIT 60) l
    ), '[]'::jsonb)
  );
END;
$$;

CREATE OR REPLACE FUNCTION public.enroll_creator_monetization(p_program text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_status jsonb;
  v_ok boolean;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF p_program NOT IN ('tips', 'rewards') THEN RAISE EXCEPTION 'Invalid program'; END IF;

  v_status := public.get_my_monetization_status();
  v_ok := CASE
    WHEN p_program = 'tips' THEN coalesce((v_status -> 'enrollment' ->> 'tier1_eligible')::boolean, false)
    ELSE coalesce((v_status -> 'enrollment' ->> 'tier2_eligible')::boolean, false)
  END;

  IF NOT v_ok THEN
    RAISE EXCEPTION 'Complete all milestone requirements before activating %', p_program;
  END IF;

  INSERT INTO public.creator_monetization_profiles (user_id, tips_enabled, rewards_enabled, enrolled_at, updated_at)
  VALUES (
    v_uid,
    p_program = 'tips',
    p_program = 'rewards',
    now(),
    now()
  )
  ON CONFLICT (user_id) DO UPDATE SET
    tips_enabled = CASE WHEN p_program = 'tips' THEN true ELSE creator_monetization_profiles.tips_enabled END,
    rewards_enabled = CASE WHEN p_program = 'rewards' THEN true ELSE creator_monetization_profiles.rewards_enabled END,
    enrolled_at = coalesce(creator_monetization_profiles.enrolled_at, now()),
    updated_at = now();

  RETURN jsonb_build_object('ok', true, 'program', p_program);
END;
$$;

CREATE OR REPLACE FUNCTION public.request_creator_withdrawal(
  p_payout_account_id uuid,
  p_amount_kobo bigint
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_cfg public.monetization_config%rowtype;
  v_acct public.creator_payout_accounts%rowtype;
  v_avail bigint := 0;
  v_today_sum bigint := 0;
  v_fee bigint;
  v_stamp bigint;
  v_net bigint;
  v_has_prior_ok boolean := false;
  v_init_status text := 'pending_review';
  v_ref text;
  v_req public.creator_payout_requests%rowtype;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF p_amount_kobo IS NULL OR p_amount_kobo <= 0 THEN RAISE EXCEPTION 'Enter a valid withdrawal amount'; END IF;

  -- Serialize concurrent withdrawals per user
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

  SELECT EXISTS (
    SELECT 1 FROM public.creator_payout_requests WHERE user_id = v_uid AND status = 'success'
  ) INTO v_has_prior_ok;

  IF v_cfg.auto_payouts_enabled AND v_has_prior_ok AND p_amount_kobo <= v_cfg.auto_payout_max_kobo THEN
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
$$;

-- 11. Service-Role-Only Fulfillment RPCs (called exclusively by Railway backend with service_role key)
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
SET search_path = ''
AS $$
DECLARE
  v_row public.creator_payout_accounts%rowtype;
BEGIN
  IF coalesce(current_setting('request.jwt.claim.role', true), '') <> 'service_role' THEN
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
$$;

CREATE OR REPLACE FUNCTION public.service_create_pending_payment(
  p_user_id uuid,
  p_reference text,
  p_purpose text,
  p_plan_id text,
  p_billing_cycle text,
  p_amount_kobo bigint,
  p_target_creator_id uuid DEFAULT NULL,
  p_verification_request_id uuid DEFAULT NULL,
  p_metadata jsonb DEFAULT '{}'::jsonb
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_row public.payments%rowtype;
BEGIN
  IF coalesce(current_setting('request.jwt.claim.role', true), '') <> 'service_role' THEN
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
  v_tip_net bigint;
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

  IF v_pay.purpose IN ('subscription', 'org_verification') AND v_pay.plan_id IS NOT NULL THEN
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
    v_tip_net := (v_pay.amount_kobo * (10000 - v_cfg.tips_platform_fee_bps)) / 10000;
    SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_sender_name FROM public.profiles WHERE id = v_pay.user_id;

    INSERT INTO public.creator_earnings_ledger (
      user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata
    ) VALUES (
      v_pay.target_creator_id, 'creator_tip', v_tip_net, 'pending',
      now() + make_interval(days => v_cfg.hold_days),
      'tip:' || v_pay.reference,
      'Tip from ' || v_sender_name,
      'Gross ₦' || to_char(v_pay.amount_kobo / 100.0, 'FM999,999,990.00') || ' · 5% fee',
      jsonb_build_object('payment_reference', v_pay.reference, 'sender_id', v_pay.user_id)
    ) ON CONFLICT (source_ref) DO NOTHING;

    PERFORM private.enqueue_kruz_notification(
      v_pay.target_creator_id, v_pay.user_id, 'account',
      v_sender_name || ' sent you a tip',
      '₦' || to_char(v_tip_net / 100.0, 'FM999,999,990.00') || ' added to your Cash Wallet (pending hold).',
      'pulse', NULL, 'kruz_account', '{}'::jsonb
    );
  END IF;

  RETURN jsonb_build_object('ok', true, 'fulfilled', true, 'purpose', v_pay.purpose, 'plan_id', v_pay.plan_id);
END;
$$;

CREATE OR REPLACE FUNCTION public.service_finalize_paystack_transfer(
  p_reference text,
  p_status text,
  p_transfer_code text DEFAULT NULL,
  p_failure_reason text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_req public.creator_payout_requests%rowtype;
BEGIN
  IF coalesce(current_setting('request.jwt.claim.role', true), '') <> 'service_role' THEN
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
$$;

-- 12. Admin RPCs (strictly allowlisted via private.is_kruz_admin())
CREATE OR REPLACE FUNCTION public.admin_list_payments(
  p_status text DEFAULT NULL,
  p_limit integer DEFAULT 80
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  RETURN coalesce((
    SELECT jsonb_agg(jsonb_build_object(
      'id', pay.id,
      'reference', pay.reference,
      'user_id', pay.user_id,
      'handle', pr.handle,
      'display_name', pr.display_name,
      'purpose', pay.purpose,
      'plan_id', pay.plan_id,
      'billing_cycle', pay.billing_cycle,
      'amount_kobo', pay.amount_kobo,
      'fee_kobo', pay.fee_kobo,
      'status', pay.status,
      'channel', pay.channel,
      'paid_at', pay.paid_at,
      'created_at', pay.created_at
    ) ORDER BY pay.created_at DESC)
    FROM (
      SELECT * FROM public.payments
      WHERE (p_status IS NULL OR status = p_status)
      ORDER BY created_at DESC
      LIMIT greatest(1, least(coalesce(p_limit, 80), 200))
    ) pay
    LEFT JOIN public.profiles pr ON pr.id = pay.user_id
  ), '[]'::jsonb);
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_list_payouts(
  p_status text DEFAULT NULL,
  p_limit integer DEFAULT 80
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  RETURN coalesce((
    SELECT jsonb_agg(jsonb_build_object(
      'id', r.id,
      'reference', r.reference,
      'user_id', r.user_id,
      'handle', pr.handle,
      'display_name', pr.display_name,
      'bank_name', a.bank_name,
      'account_number', a.account_number,
      'account_name', a.account_name,
      'recipient_code', a.recipient_code,
      'amount_kobo', r.amount_kobo,
      'transfer_fee_kobo', r.transfer_fee_kobo,
      'stamp_duty_kobo', r.stamp_duty_kobo,
      'net_kobo', r.net_kobo,
      'status', r.status,
      'paystack_transfer_code', r.paystack_transfer_code,
      'failure_reason', r.failure_reason,
      'created_at', r.created_at
    ) ORDER BY r.created_at DESC)
    FROM (
      SELECT * FROM public.creator_payout_requests
      WHERE (p_status IS NULL OR status = p_status)
      ORDER BY created_at DESC
      LIMIT greatest(1, least(coalesce(p_limit, 80), 200))
    ) r
    JOIN public.profiles pr ON pr.id = r.user_id
    JOIN public.creator_payout_accounts a ON a.id = r.payout_account_id
  ), '[]'::jsonb);
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_decide_payout(
  p_request_id uuid,
  p_decision text,
  p_reason text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin uuid := (SELECT auth.uid());
  v_req public.creator_payout_requests%rowtype;
  v_acct public.creator_payout_accounts%rowtype;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  IF p_decision NOT IN ('approve', 'reject') THEN RAISE EXCEPTION 'Invalid decision'; END IF;

  SELECT * INTO v_req FROM public.creator_payout_requests WHERE id = p_request_id FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'Payout request not found'; END IF;
  IF v_req.status <> 'pending_review' THEN
    RAISE EXCEPTION 'Payout request is already %', v_req.status;
  END IF;

  SELECT * INTO v_acct FROM public.creator_payout_accounts WHERE id = v_req.payout_account_id;

  IF p_decision = 'approve' THEN
    UPDATE public.creator_payout_requests SET
      status = 'processing',
      reviewed_by = v_admin,
      reviewed_at = now()
    WHERE id = v_req.id
    RETURNING * INTO v_req;
  ELSE
    UPDATE public.creator_payout_requests SET
      status = 'rejected',
      reviewed_by = v_admin,
      reviewed_at = now(),
      failure_reason = left(coalesce(p_reason, 'Rejected by admin'), 240)
    WHERE id = v_req.id
    RETURNING * INTO v_req;

    INSERT INTO public.creator_earnings_ledger (
      user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle
    ) VALUES (
      v_req.user_id, 'withdrawal_refund', v_req.amount_kobo, 'available', now(), 'refund:' || v_req.reference,
      'Withdrawal rejected', coalesce(nullif(btrim(p_reason), ''), 'Refunded by admin')
    ) ON CONFLICT (source_ref) DO NOTHING;

    PERFORM private.enqueue_kruz_notification(
      v_req.user_id, NULL, 'account',
      'Withdrawal rejected',
      '₦' || to_char(v_req.amount_kobo / 100.0, 'FM999,999,990.00') || ' returned to your Cash Wallet.',
      'pulse', NULL, 'kruz_account', '{}'::jsonb
    );
  END IF;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    v_admin, coalesce(private.current_admin_email(), ''),
    'payout_' || p_decision, 'payout_request', v_req.id::text,
    jsonb_build_object('user_id', v_req.user_id, 'reference', v_req.reference, 'amount_kobo', v_req.amount_kobo, 'net_kobo', v_req.net_kobo, 'reason', p_reason)
  );

  RETURN jsonb_build_object(
    'ok', true,
    'request', to_jsonb(v_req),
    'reference', v_req.reference,
    'net_kobo', v_req.net_kobo,
    'recipient_code', v_acct.recipient_code,
    'reason', 'Kruz Creator Payout ' || v_req.reference
  );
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
    updated_by = v_admin,
    updated_at = now()
  WHERE id = 1
  RETURNING * INTO v_cfg;

  RETURN jsonb_build_object('ok', true, 'config', to_jsonb(v_cfg));
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_preview_monetization_cycle(
  p_days integer DEFAULT 14,
  p_pool_kobo bigint DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_cfg public.monetization_config%rowtype;
  v_start timestamptz := now() - make_interval(days => greatest(1, least(coalesce(p_days, 14), 90)));
  v_end timestamptz := now();
  v_pool bigint;
  v_total_weight bigint := 0;
  v_cap bigint;
  v_items jsonb;
  v_dist bigint := 0;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;

  IF p_pool_kobo IS NOT NULL AND p_pool_kobo >= 0 THEN
    v_pool := p_pool_kobo;
  ELSE
    SELECT (coalesce(sum(amount_kobo - fee_kobo), 0)::bigint * v_cfg.rewards_pool_bps) / 10000
    INTO v_pool
    FROM public.payments
    WHERE status = 'success' AND purpose IN ('subscription', 'org_verification') AND paid_at >= v_start;
  END IF;

  v_cap := (v_pool * v_cfg.rewards_per_creator_cap_bps) / 10000;

  WITH scored AS (
    SELECT
      cm.user_id,
      pr.handle,
      pr.display_name,
      qs.qualified_views,
      qs.verified_views,
      qs.quality_score,
      qs.tier_multiplier_bps,
      ((qs.quality_score * qs.tier_multiplier_bps) / 10000)::bigint AS weighted_score
    FROM public.creator_monetization_profiles cm
    JOIN public.profiles pr ON pr.id = cm.user_id
    CROSS JOIN LATERAL private.compute_creator_quality_stats(cm.user_id, v_start, v_end) qs
    WHERE cm.rewards_enabled = true AND NOT cm.suspended AND NOT coalesce(pr.is_banned, false)
      AND qs.quality_score > 0
  ),
  totals AS (
    SELECT coalesce(sum(weighted_score), 0)::bigint AS tw FROM scored
  ),
  allocs AS (
    SELECT
      s.*,
      CASE WHEN t.tw > 0 THEN least((v_pool * s.weighted_score) / t.tw, v_cap) ELSE 0::bigint END AS payout_kobo
    FROM scored s CROSS JOIN totals t
  )
  SELECT
    coalesce((SELECT sum(weighted_score)::bigint FROM scored), 0),
    coalesce((SELECT sum(payout_kobo)::bigint FROM allocs), 0),
    coalesce((SELECT jsonb_agg(jsonb_build_object(
      'user_id', user_id,
      'handle', handle,
      'display_name', display_name,
      'qualified_views', qualified_views,
      'verified_views', verified_views,
      'quality_score', quality_score,
      'tier_multiplier_bps', tier_multiplier_bps,
      'payout_kobo', payout_kobo
    ) ORDER BY payout_kobo DESC) FROM allocs), '[]'::jsonb)
  INTO v_total_weight, v_dist, v_items;

  RETURN jsonb_build_object(
    'ok', true,
    'period_start', v_start,
    'period_end', v_end,
    'pool_kobo', v_pool,
    'distributed_kobo', v_dist,
    'cap_per_creator_kobo', v_cap,
    'total_quality_weight', v_total_weight,
    'creators', v_items
  );
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_finalize_monetization_cycle(
  p_label text,
  p_days integer DEFAULT 14,
  p_pool_kobo bigint DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin uuid := (SELECT auth.uid());
  v_cfg public.monetization_config%rowtype;
  v_preview jsonb;
  v_cycle_id uuid;
  v_pool bigint;
  v_dist bigint;
  v_tw bigint;
  v_item jsonb;
  v_count integer := 0;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;

  v_preview := public.admin_preview_monetization_cycle(p_days, p_pool_kobo);
  v_pool := (v_preview ->> 'pool_kobo')::bigint;
  v_dist := (v_preview ->> 'distributed_kobo')::bigint;
  v_tw := (v_preview ->> 'total_quality_weight')::bigint;

  IF v_dist > v_pool THEN RAISE EXCEPTION 'Pool solvency invariant violated'; END IF;

  INSERT INTO public.monetization_cycles (
    label, period_start, period_end, pool_kobo, distributed_kobo, total_quality_weight,
    eligible_creators_count, status, finalized_by, finalized_at
  ) VALUES (
    coalesce(nullif(btrim(p_label), ''), 'Cycle ' || to_char(now(), 'YYYY-MM-DD')),
    (v_preview ->> 'period_start')::timestamptz,
    (v_preview ->> 'period_end')::timestamptz,
    v_pool, v_dist, v_tw,
    jsonb_array_length(v_preview -> 'creators'),
    'finalized', v_admin, now()
  ) RETURNING id INTO v_cycle_id;

  FOR v_item IN SELECT * FROM jsonb_array_elements(v_preview -> 'creators') LOOP
    IF (v_item ->> 'payout_kobo')::bigint > 0 THEN
      v_count := v_count + 1;
      INSERT INTO public.monetization_cycle_allocations (
        cycle_id, user_id, qualified_views, verified_views, quality_score, tier_multiplier_bps, payout_kobo
      ) VALUES (
        v_cycle_id,
        (v_item ->> 'user_id')::uuid,
        (v_item ->> 'qualified_views')::integer,
        (v_item ->> 'verified_views')::integer,
        (v_item ->> 'quality_score')::bigint,
        (v_item ->> 'tier_multiplier_bps')::integer,
        (v_item ->> 'payout_kobo')::bigint
      );

      INSERT INTO public.creator_earnings_ledger (
        user_id, entry_type, amount_kobo, status, available_at, source_ref, cycle_id, title, subtitle
      ) VALUES (
        (v_item ->> 'user_id')::uuid,
        'content_reward',
        (v_item ->> 'payout_kobo')::bigint,
        'pending',
        now() + make_interval(days => v_cfg.hold_days),
        'cycle:' || v_cycle_id::text || ':' || (v_item ->> 'user_id'),
        'Content Rewards (' || coalesce(nullif(btrim(p_label), ''), 'Cycle') || ')',
        'Quality score ' || (v_item ->> 'quality_score') || ' · ' || v_cfg.hold_days || '-day hold'
      );

      PERFORM private.enqueue_kruz_notification(
        (v_item ->> 'user_id')::uuid, NULL, 'account',
        'Creator Rewards credited',
        '₦' || to_char(((v_item ->> 'payout_kobo')::bigint) / 100.0, 'FM999,999,990.00') || ' added to your Cash Wallet (pending hold).',
        'pulse', NULL, 'kruz_account', '{}'::jsonb
      );
    END IF;
  END LOOP;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    v_admin, coalesce(private.current_admin_email(), ''),
    'monetization_cycle_finalized', 'monetization_cycle', v_cycle_id::text,
    jsonb_build_object('pool_kobo', v_pool, 'distributed_kobo', v_dist, 'creators_paid', v_count)
  );

  RETURN jsonb_build_object('ok', true, 'cycle_id', v_cycle_id, 'pool_kobo', v_pool, 'distributed_kobo', v_dist, 'creators_paid', v_count);
END;
$$;

-- Strict function permissions (never leave SECURITY DEFINER executable by PUBLIC/anon!)
REVOKE ALL ON FUNCTION public.record_qualified_post_view(uuid, integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.record_qualified_post_view(uuid, integer) TO authenticated;
REVOKE ALL ON FUNCTION public.get_my_monetization_status() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_my_monetization_status() TO authenticated;
REVOKE ALL ON FUNCTION public.enroll_creator_monetization(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.enroll_creator_monetization(text) TO authenticated;
REVOKE ALL ON FUNCTION public.request_creator_withdrawal(uuid, bigint) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.request_creator_withdrawal(uuid, bigint) TO authenticated;

REVOKE ALL ON FUNCTION public.service_save_payout_account(uuid, text, text, text, text, text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.service_save_payout_account(uuid, text, text, text, text, text) TO service_role;
REVOKE ALL ON FUNCTION public.service_create_pending_payment(uuid, text, text, text, text, bigint, uuid, uuid, jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.service_create_pending_payment(uuid, text, text, text, text, bigint, uuid, uuid, jsonb) TO service_role;
REVOKE ALL ON FUNCTION public.service_fulfill_paystack_charge(text, bigint, bigint, text, text, bigint) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.service_fulfill_paystack_charge(text, bigint, bigint, text, text, bigint) TO service_role;
REVOKE ALL ON FUNCTION public.service_finalize_paystack_transfer(text, text, text, text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.service_finalize_paystack_transfer(text, text, text, text) TO service_role;

REVOKE ALL ON FUNCTION public.admin_list_payments(text, integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_list_payments(text, integer) TO authenticated;
REVOKE ALL ON FUNCTION public.admin_list_payouts(text, integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_list_payouts(text, integer) TO authenticated;
REVOKE ALL ON FUNCTION public.admin_decide_payout(uuid, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_decide_payout(uuid, text, text) TO authenticated;
REVOKE ALL ON FUNCTION public.admin_update_monetization_config(jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_update_monetization_config(jsonb) TO authenticated;
REVOKE ALL ON FUNCTION public.admin_preview_monetization_cycle(integer, bigint) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_preview_monetization_cycle(integer, bigint) TO authenticated;
REVOKE ALL ON FUNCTION public.admin_finalize_monetization_cycle(text, integer, bigint) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_finalize_monetization_cycle(text, integer, bigint) TO authenticated;
