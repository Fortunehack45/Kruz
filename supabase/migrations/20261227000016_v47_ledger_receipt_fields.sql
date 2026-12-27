-- Include source_ref and metadata in get_my_monetization_status() ledger items
-- so clients can render complete, verifiable transaction receipts (PNG & PDF).
CREATE OR REPLACE FUNCTION public.get_my_monetization_status()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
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
  SELECT * INTO v_dva FROM public.user_virtual_accounts WHERE user_id = v_uid; v_has_dva := FOUND;
  SELECT * INTO v_plan FROM public.creator_subscription_plans WHERE creator_id = v_uid; v_has_plan := FOUND;
  SELECT EXISTS (SELECT 1 FROM public.wallet_security_pins WHERE user_id = v_uid) INTO v_has_pin;

  SELECT
    coalesce(sum(amount_kobo) FILTER (WHERE status = 'available'), 0)::bigint,
    coalesce(sum(amount_kobo) FILTER (WHERE status = 'pending'), 0)::bigint,
    coalesce(sum(amount_kobo) FILTER (WHERE entry_type IN ('content_reward', 'creator_tip', 'subscription_earned') AND amount_kobo > 0), 0)::bigint
  INTO v_avail, v_pending, v_lifetime
  FROM public.creator_earnings_ledger WHERE user_id = v_uid;

  v_followers := coalesce(v_prof.followers_count, 0);
  v_account_days := greatest(0, floor(extract(epoch FROM (now() - coalesce(v_prof.created_at, now()))) / 86400.0)::integer);
  v_is_18_plus := v_prof.dob IS NOT NULL AND v_prof.dob <= ((now() AT TIME ZONE 'UTC')::date - interval '18 years');
  v_is_paid := coalesce(v_prof.account_tier, 'free') IN ('premium', 'premium_pro', 'org_starter', 'org_growth', 'org_scale', 'org_custom');

  SELECT count(*)::integer INTO v_ver_followers
  FROM public.follows f
  JOIN public.profiles fp ON fp.id = f.follower_id
  WHERE f.followee_id = v_uid AND coalesce(fp.account_tier, 'free') <> 'free';

  SELECT greatest(
    coalesce((SELECT count(*)::bigint FROM public.post_qualified_views qv JOIN public.posts po ON po.id = qv.post_id WHERE po.author_id = v_uid AND qv.created_at >= now() - interval '90 days'), 0),
    coalesce((SELECT sum(po.views_count)::bigint FROM public.posts po WHERE po.author_id = v_uid AND po.created_at >= now() - interval '90 days'), 0)
  ) INTO v_views_90d;

  SELECT count(*)::integer INTO v_posts_30d FROM public.posts WHERE author_id = v_uid AND crosspost_source_id IS NULL AND created_at >= now() - interval '30 days';
  SELECT EXISTS (SELECT 1 FROM public.creator_payout_accounts WHERE user_id = v_uid) INTO v_has_bank;

  v_t1_ok := (v_followers >= v_cfg.tips_min_followers) AND (v_views_90d >= v_cfg.tips_min_views_90d) AND (v_account_days >= v_cfg.tips_min_account_days) AND (v_posts_30d >= v_cfg.tips_min_posts_30d) AND NOT coalesce(v_prof.is_banned, false);
  v_t2_ok := (v_followers >= v_cfg.rewards_min_followers) AND (v_ver_followers >= v_cfg.rewards_min_verified_followers) AND (v_views_90d >= v_cfg.rewards_min_views_90d) AND (v_account_days >= v_cfg.rewards_min_account_days) AND (v_posts_30d >= v_cfg.rewards_min_posts_30d) AND ((NOT v_cfg.rewards_require_18_plus) OR v_is_18_plus) AND ((NOT v_cfg.rewards_require_paid_tier) OR v_is_paid) AND v_has_bank AND NOT coalesce(v_prof.is_banned, false);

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
  SELECT q.qualified_views, q.verified_views, q.quality_score, q.tier_multiplier_bps INTO v_q_views, v_ver_views, v_q_score, v_mult FROM private.compute_creator_quality_stats(v_uid, v_last_cycle_end, now()) q;
  SELECT coalesce(sum(amount_kobo - fee_kobo), 0)::bigint * v_cfg.rewards_pool_bps / 10000 INTO v_pool_kobo FROM public.payments WHERE status = 'success' AND purpose IN ('subscription', 'org_verification') AND paid_at >= v_last_cycle_end;

  IF v_q_score > 0 AND v_pool_kobo > 0 AND coalesce(v_enr.rewards_enabled, false) THEN
    SELECT coalesce(sum((qs.quality_score * qs.tier_multiplier_bps) / 10000), 0)::bigint INTO v_total_weight
    FROM public.creator_monetization_profiles cm CROSS JOIN LATERAL private.compute_creator_quality_stats(cm.user_id, v_last_cycle_end, now()) qs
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
      'available_kobo', greatest(0, v_avail), 'pending_kobo', greatest(0, v_pending), 'lifetime_earned_kobo', greatest(0, v_lifetime),
      'estimated_cycle_kobo', greatest(0, v_est_kobo), 'current_cycle_pool_kobo', greatest(0, v_pool_kobo),
      'current_cycle_quality_score', greatest(0, v_q_score), 'current_cycle_qualified_views', v_q_views,
      'current_cycle_verified_views', v_ver_views, 'tier_multiplier_bps', v_mult
    ),
    'enrollment', jsonb_build_object('tips_enabled', coalesce(v_enr.tips_enabled, false), 'rewards_enabled', coalesce(v_enr.rewards_enabled, false), 'suspended', coalesce(v_enr.suspended, false), 'tier1_eligible', v_t1_ok, 'tier2_eligible', v_t2_ok),
    'config', to_jsonb(v_cfg), 'tier1_gates', v_gates_t1, 'tier2_gates', v_gates_t2,
    'accounts', coalesce((SELECT jsonb_agg(jsonb_build_object('id', a.id, 'bank_code', a.bank_code, 'bank_name', a.bank_name, 'account_number', a.account_number, 'account_name', a.account_name, 'is_default', a.is_default, 'verified_at', a.verified_at) ORDER BY a.is_default DESC, a.created_at DESC) FROM public.creator_payout_accounts a WHERE a.user_id = v_uid), '[]'::jsonb),
    'payout_requests', coalesce((SELECT jsonb_agg(jsonb_build_object('id', r.id, 'reference', r.reference, 'amount_kobo', r.amount_kobo, 'transfer_fee_kobo', r.transfer_fee_kobo, 'stamp_duty_kobo', r.stamp_duty_kobo, 'net_kobo', r.net_kobo, 'status', r.status, 'failure_reason', r.failure_reason, 'created_at', r.created_at) ORDER BY r.created_at DESC) FROM (SELECT * FROM public.creator_payout_requests WHERE user_id = v_uid ORDER BY created_at DESC LIMIT 30) r), '[]'::jsonb),
    'ledger', coalesce((SELECT jsonb_agg(jsonb_build_object('id', l.id, 'entry_type', l.entry_type, 'amount_kobo', l.amount_kobo, 'status', l.status, 'available_at', l.available_at, 'source_ref', l.source_ref, 'metadata', coalesce(l.metadata, '{}'::jsonb), 'title', l.title, 'subtitle', l.subtitle, 'created_at', l.created_at) ORDER BY l.created_at DESC) FROM (SELECT * FROM public.creator_earnings_ledger WHERE user_id = v_uid ORDER BY created_at DESC LIMIT 80) l), '[]'::jsonb)
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.get_my_monetization_status() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.get_my_monetization_status() TO authenticated, service_role;
