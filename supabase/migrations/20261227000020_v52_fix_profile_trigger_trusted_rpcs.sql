-- v52: Fix private.handle_profile_update() silently reverting kz_balance,
-- lifetime_earned_kz, account_tier, verified_since, and affiliated_org updates
-- performed by trusted SECURITY DEFINER RPCs invoked by non-admin users.

CREATE OR REPLACE FUNCTION private.handle_profile_update()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_is_admin boolean := private.is_kruz_admin();
  v_is_service boolean := coalesce(current_setting('request.jwt.claim.role', true), '') = 'service_role'
                          OR (SELECT auth.uid()) IS NULL;
  v_is_trusted_rpc boolean := coalesce(current_setting('app.kruz_trusted_profile_write', true), '') = '1';
  v_clean_org text;
BEGIN
  IF NEW.account_tier NOT IN ('org_starter', 'org_growth', 'org_scale', 'org_custom') THEN
    NEW.avatar_shape := 'circle';
  END IF;

  IF TG_OP = 'INSERT' THEN
    IF NEW.handle IS NOT NULL THEN
      NEW.handle := lower(btrim(NEW.handle));
    END IF;
    v_clean_org := nullif(btrim(coalesce(NEW.affiliated_org, '')), '');
    IF v_clean_org IS NOT NULL AND lower(v_clean_org) <> 'null' THEN
      SELECT p.avatar_url INTO NEW.affiliated_org_avatar_url
      FROM public.profiles p
      WHERE lower(p.handle) = lower(v_clean_org)
         OR lower(p.display_name) = lower(v_clean_org)
      ORDER BY (lower(p.handle) = lower(v_clean_org)) DESC
      LIMIT 1;
    ELSE
      NEW.affiliated_org_avatar_url := NULL;
    END IF;
    NEW.updated_at := now();
    RETURN NEW;
  END IF;

  IF NOT v_is_admin AND NOT v_is_service AND NOT v_is_trusted_rpc THEN
    NEW.account_tier := OLD.account_tier;
    NEW.affiliated_org := OLD.affiliated_org;
    NEW.affiliated_org_avatar_url := OLD.affiliated_org_avatar_url;
    NEW.is_banned := OLD.is_banned;
    NEW.ban_reason := OLD.ban_reason;
    NEW.verified_since := OLD.verified_since;
    NEW.kz_balance := OLD.kz_balance;
    NEW.lifetime_earned_kz := OLD.lifetime_earned_kz;
  END IF;

  v_clean_org := nullif(btrim(coalesce(NEW.affiliated_org, '')), '');
  IF v_clean_org IS NULL OR lower(v_clean_org) = 'null' THEN
    NEW.affiliated_org := NULL;
    NEW.affiliated_org_avatar_url := NULL;
  ELSIF (NEW.affiliated_org IS DISTINCT FROM OLD.affiliated_org)
        OR NEW.affiliated_org_avatar_url IS NULL THEN
    SELECT p.avatar_url INTO NEW.affiliated_org_avatar_url
    FROM public.profiles p
    WHERE lower(p.handle) = lower(v_clean_org)
       OR lower(p.display_name) = lower(v_clean_org)
    ORDER BY (lower(p.handle) = lower(v_clean_org)) DESC
    LIMIT 1;
  END IF;

  IF NEW.handle IS DISTINCT FROM OLD.handle THEN
    NEW.handle := lower(btrim(NEW.handle));
    IF NEW.handle !~ '^[a-z0-9_]{3,24}$' THEN
      RAISE EXCEPTION 'Handle must be 3 to 24 lowercase letters, numbers, or underscores';
    END IF;
    NEW.username_changes_count := coalesce(OLD.username_changes_count, 0) + 1;
  END IF;

  NEW.updated_at := now();
  RETURN NEW;
END;
$function$;

CREATE OR REPLACE FUNCTION public.claim_daily_kz_reward()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare
  v_uid uuid := (select auth.uid());
  v_last date;
  v_streak int;
  v_today date := (now() at time zone 'utc')::date;
  v_rewards numeric[] := array[10, 15, 20, 25, 35, 50, 75];
  v_reward numeric;
  v_new_balance numeric;
begin
  if v_uid is null then raise exception 'Authentication required'; end if;
  select last_daily_claim_date, streak_count into v_last, v_streak from public.profiles where id = v_uid for update;
  if v_last = v_today then
    return jsonb_build_object('ok', false, 'already_claimed', true, 'streak_count', v_streak);
  end if;
  if v_last = v_today - 1 then
    v_streak := coalesce(v_streak, 0) + 1;
  else
    v_streak := 1;
  end if;
  v_reward := v_rewards[((v_streak - 1) % 7) + 1];
  perform set_config('app.kruz_trusted_profile_write', '1', true);
  update public.profiles
    set kz_balance = kz_balance + v_reward,
        lifetime_earned_kz = lifetime_earned_kz + v_reward,
        streak_count = v_streak,
        last_daily_claim_date = v_today,
        updated_at = now()
    where id = v_uid
    returning kz_balance into v_new_balance;
  perform set_config('app.kruz_trusted_profile_write', '0', true);
  insert into public.wallet_transactions (user_id, title, subtitle, amount_kz, category)
  values (v_uid, 'Daily Streak Reward (Day ' || v_streak::text || ')', 'Non-cash Kruz Points bonus', v_reward, 'claims');
  return jsonb_build_object('ok', true, 'reward_kz', v_reward, 'streak_count', v_streak, 'new_balance_kz', v_new_balance);
end;
$function$;

CREATE OR REPLACE FUNCTION public.execute_kz_trade_v2(p_post_id uuid, p_side text, p_amount_kz numeric DEFAULT NULL::numeric, p_shares_to_sell numeric DEFAULT NULL::numeric, p_idempotency_key text DEFAULT NULL::text)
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

  SELECT * INTO v_market FROM public.post_markets WHERE post_id = p_post_id FOR UPDATE;
  IF NOT FOUND THEN
    v_ticker := upper(left(regexp_replace(COALESCE(v_profile.handle, 'KRUZ'), '[^a-zA-Z]', '', 'g'), 4));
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

  RETURN jsonb_build_object(
    'replayed', false,
    'trade_id', v_trade_id,
    'market_id', v_market.id,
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

CREATE OR REPLACE FUNCTION public.pay_kruz_premium_from_wallet(p_plan_id text, p_billing_cycle text DEFAULT 'monthly'::text, p_pin text DEFAULT ''::text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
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
  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_avail FROM public.creator_earnings_ledger WHERE user_id = v_uid AND status = 'available';
  IF v_amount > v_avail THEN RAISE EXCEPTION 'Insufficient Cash Wallet balance'; END IF;

  v_ref := 'kprem_' || replace(gen_random_uuid()::text, '-', '');
  INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle)
  VALUES (v_uid, 'premium_spent', -v_amount, 'available', now(), 'prem:' || v_ref,
    'Kruz ' || replace(p_plan_id, '_', ' '), v_cycle || ' · paid via Cash Wallet');

  PERFORM set_config('app.kruz_trusted_profile_write', '1', true);
  UPDATE public.profiles SET account_tier = p_plan_id, avatar_shape = 'circle', verified_since = coalesce(verified_since, now()) WHERE id = v_uid;
  PERFORM set_config('app.kruz_trusted_profile_write', '0', true);

  INSERT INTO public.subscriptions (user_id, tier, status, started_at, expires_at, provider, provider_reference, billing_cycle, amount_kobo)
  VALUES (v_uid, p_plan_id, 'active', now(), now() + make_interval(days => v_days), 'wallet', v_ref, v_cycle, v_amount)
  ON CONFLICT (user_id) DO UPDATE SET
    tier = EXCLUDED.tier, status = 'active', started_at = now(),
    expires_at = greatest(coalesce(public.subscriptions.expires_at, now()), now()) + make_interval(days => v_days),
    provider = 'wallet', provider_reference = EXCLUDED.provider_reference, billing_cycle = EXCLUDED.billing_cycle, amount_kobo = EXCLUDED.amount_kobo;

  RETURN jsonb_build_object('ok', true, 'plan_id', p_plan_id, 'reference', v_ref, 'new_available_kobo', greatest(0, v_avail - v_amount));
END;
$function$;

CREATE OR REPLACE FUNCTION public.respond_org_affiliate_invite(p_org_id uuid, p_accept boolean)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare
  v_uid uuid := (select auth.uid());
  v_aff record;
  v_org_avatar text;
begin
  if v_uid is null then raise exception 'Authentication required'; end if;
  select * into v_aff from public.organization_affiliations
  where org_id = p_org_id and member_id = v_uid limit 1;
  if not found then raise exception 'Affiliation invite not found'; end if;

  if p_accept then
    select avatar_url into v_org_avatar from public.profiles where id = p_org_id;
    update public.organization_affiliations set status = 'accepted' where id = v_aff.id;
    perform set_config('app.kruz_trusted_profile_write', '1', true);
    update public.profiles
    set affiliated_org = v_aff.org_name,
        affiliated_org_avatar_url = v_org_avatar
    where id = v_uid;
    perform set_config('app.kruz_trusted_profile_write', '0', true);
    return jsonb_build_object('ok', true, 'status', 'accepted', 'org_name', v_aff.org_name, 'org_avatar_url', v_org_avatar);
  else
    delete from public.organization_affiliations where id = v_aff.id;
    return jsonb_build_object('ok', true, 'status', 'declined');
  end if;
end;
$function$;

CREATE OR REPLACE FUNCTION public.remove_org_affiliate(p_handle text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare
  v_org_id uuid := (select auth.uid());
  v_clean text := lower(btrim(regexp_replace(coalesce(p_handle, ''), '^@', '')));
  v_member_id uuid;
  v_org_name text;
begin
  if v_org_id is null then raise exception 'Authentication required'; end if;
  select display_name into v_org_name from public.profiles where id = v_org_id;
  select id into v_member_id from public.profiles where lower(handle) = v_clean limit 1;
  if v_member_id is null then raise exception 'User not found'; end if;

  delete from public.organization_affiliations where org_id = v_org_id and member_id = v_member_id;
  perform set_config('app.kruz_trusted_profile_write', '1', true);
  update public.profiles set affiliated_org = null where id = v_member_id and affiliated_org = v_org_name;
  perform set_config('app.kruz_trusted_profile_write', '0', true);
  return jsonb_build_object('ok', true, 'handle', v_clean);
end;
$function$;

CREATE OR REPLACE FUNCTION public.sync_org_affiliate_avatars()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
begin
  if new.avatar_url is distinct from old.avatar_url then
    perform set_config('app.kruz_trusted_profile_write', '1', true);
    update public.profiles
    set affiliated_org_avatar_url = new.avatar_url
    where lower(coalesce(affiliated_org, '')) in (lower(coalesce(new.display_name, '')), lower(coalesce(new.handle, '')))
      and coalesce(affiliated_org, '') <> '';
    perform set_config('app.kruz_trusted_profile_write', '0', true);
  end if;
  return new;
end;
$function$;

-- Backfill @therealadeoye's missing 10.00 KZ from their recorded Day 1 claim row
UPDATE public.profiles
SET kz_balance = kz_balance + 10.00,
    lifetime_earned_kz = lifetime_earned_kz + 10.00
WHERE id = '2c92885b-860f-46b9-95d7-7684b4eba915'
  AND kz_balance = 0.00
  AND EXISTS (
    SELECT 1 FROM public.wallet_transactions
    WHERE user_id = '2c92885b-860f-46b9-95d7-7684b4eba915'
      AND category = 'claims'
      AND amount_kz = 10.00
  );
