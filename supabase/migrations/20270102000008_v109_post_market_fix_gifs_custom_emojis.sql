-- v109: Post Market bug fixes & unified hub RPC, GIF media_type support, and Discord-style Custom Static & Animated Emojis.

-- =============================================================================
-- 1. POST MARKET FIXES
-- =============================================================================

-- 1a. Update execute_kz_trade_v2: lower minimum buy to 0.10 KZ and return authoritative shares_supply, avg_entry_kz, volume_kz.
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
  v_new_volume NUMERIC;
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
      SELECT * INTO v_market FROM public.post_markets WHERE id = v_existing.market_id;
      SELECT * INTO v_pos FROM public.market_positions WHERE market_id = v_existing.market_id AND user_id = v_uid;
      SELECT * INTO v_profile FROM public.profiles WHERE id = v_uid;
      RETURN jsonb_build_object(
        'replayed', true,
        'trade_id', v_existing.id,
        'market_id', v_existing.market_id,
        'ticker', COALESCE(v_market.ticker, 'KRUZ'),
        'seq_no', v_existing.seq_no,
        'side', v_existing.side,
        'shares', v_existing.shares,
        'shares_supply', ROUND(COALESCE(v_market.shares_supply, 0), 4),
        'volume_kz', ROUND(COALESCE(v_market.volume_kz, 0), 2),
        'kz_amount', v_existing.kz_amount,
        'fee_kz', v_existing.fee_kz,
        'creator_fee_kz', v_existing.creator_fee_kz,
        'protocol_fee_kz', v_existing.protocol_fee_kz,
        'spot_after_kz', v_existing.spot_after_kz,
        'new_balance_kz', ROUND(COALESCE(v_profile.kz_balance, 0), 2),
        'owned_shares', ROUND(COALESCE(v_pos.shares, 0), 4),
        'avg_entry_kz', ROUND(COALESCE(v_pos.avg_entry_kz, 0), 4),
        'holders_count', COALESCE(v_market.holders_count, 0),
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
    IF v_gross < 0.10 THEN
      RAISE EXCEPTION 'Minimum buy is 0.10 KZ';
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
  v_new_volume := ROUND(COALESCE(v_market.volume_kz, 0) + v_gross, 6);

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
    v_new_pos_shares := 0;
    v_new_pos_avg := 0;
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
      volume_kz = v_new_volume,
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
    'shares_supply', ROUND(v_new_supply, 4),
    'volume_kz', ROUND(v_new_volume, 2),
    'kz_amount', ROUND(v_gross, 2),
    'fee_kz', ROUND(v_total_fee, 4),
    'creator_fee_kz', ROUND(v_creator_fee, 4),
    'protocol_fee_kz', ROUND(v_protocol_fee, 4),
    'spot_after_kz', ROUND(v_new_spot, 4),
    'new_balance_kz', ROUND(v_new_balance, 2),
    'owned_shares', ROUND(v_new_pos_shares, 4),
    'avg_entry_kz', ROUND(v_new_pos_avg, 4),
    'holders_count', v_holders,
    'entry_hash', v_entry_hash
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.execute_kz_trade_v2(uuid, text, numeric, numeric, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.execute_kz_trade_v2(uuid, text, numeric, numeric, text) TO authenticated;

-- 1b. Update get_post_market_activity to also return caller's owned_shares, avg_entry_kz, and spot_kz.
CREATE OR REPLACE FUNCTION public.get_post_market_activity(p_post_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_market public.post_markets%rowtype;
  v_author_id uuid;
  v_holders jsonb := '[]'::jsonb;
  v_trades jsonb := '[]'::jsonb;
  v_history jsonb := '[]'::jsonb;
  v_top_pct numeric := 0;
  v_supply numeric := 0;
  v_holders_count integer := 0;
  v_owned_shares numeric := 0;
  v_avg_entry_kz numeric := 0;
  v_spot_kz numeric := 1.00;
BEGIN
  IF p_post_id IS NULL THEN
    RETURN jsonb_build_object(
      'has_market', false,
      'shares_supply', 0,
      'spot_kz', 1.00,
      'volume_kz', 0,
      'creator_royalties_kz', 0,
      'protocol_fees_kz', 0,
      'holders_count', 0,
      'heat_score', 0,
      'price_floor_kz', 0.10,
      'top_holders_pct', 0,
      'owned_shares', 0,
      'avg_entry_kz', 0,
      'holders', '[]'::jsonb,
      'recent_trades', '[]'::jsonb,
      'price_history', '[]'::jsonb
    );
  END IF;

  SELECT author_id INTO v_author_id FROM public.posts WHERE id = p_post_id;
  SELECT * INTO v_market FROM public.post_markets WHERE post_id = p_post_id LIMIT 1;

  IF NOT FOUND THEN
    RETURN jsonb_build_object(
      'has_market', false,
      'shares_supply', 0,
      'spot_kz', 1.00,
      'volume_kz', 0,
      'creator_royalties_kz', 0,
      'protocol_fees_kz', 0,
      'holders_count', 0,
      'heat_score', 0,
      'price_floor_kz', 0.10,
      'top_holders_pct', 0,
      'owned_shares', 0,
      'avg_entry_kz', 0,
      'holders', '[]'::jsonb,
      'recent_trades', '[]'::jsonb,
      'price_history', '[]'::jsonb
    );
  END IF;

  v_supply := coalesce(v_market.shares_supply, 0);
  v_spot_kz := coalesce(private.kz_spot_price(v_supply), 1.00);

  IF v_uid IS NOT NULL THEN
    SELECT coalesce(mp.shares, 0), coalesce(mp.avg_entry_kz, 0)
      INTO v_owned_shares, v_avg_entry_kz
    FROM public.market_positions mp
    WHERE mp.market_id = v_market.id AND mp.user_id = v_uid;
  END IF;

  SELECT count(*)::integer INTO v_holders_count
  FROM public.market_positions mp
  WHERE mp.market_id = v_market.id AND mp.shares > 0;

  IF v_supply > 0 AND v_holders_count > 0 THEN
    SELECT coalesce(jsonb_agg(row_json), '[]'::jsonb), coalesce(round(sum(pct), 1), 0)
    INTO v_holders, v_top_pct
    FROM (
      SELECT
        jsonb_build_object(
          'user_id', mp.user_id,
          'name', coalesce(nullif(btrim(pr.display_name), ''), pr.handle, 'User'),
          'handle', coalesce(pr.handle, 'user'),
          'avatar_url', pr.avatar_url,
          'account_tier', coalesce(pr.account_tier, 'free'),
          'avatar_shape', coalesce(pr.avatar_shape, 'circle'),
          'affiliated_org', pr.affiliated_org,
          'affiliated_org_avatar_url', pr.affiliated_org_avatar_url,
          'shares', round(mp.shares, 4),
          'pct', round(least(100, (mp.shares / v_supply) * 100), 1),
          'is_creator', (v_author_id IS NOT NULL AND mp.user_id = v_author_id),
          'is_you', (v_uid IS NOT NULL AND mp.user_id = v_uid)
        ) AS row_json,
        least(100, (mp.shares / v_supply) * 100) AS pct
      FROM public.market_positions mp
      JOIN public.profiles pr ON pr.id = mp.user_id
      WHERE mp.market_id = v_market.id AND mp.shares > 0
      ORDER BY mp.shares DESC
      LIMIT 5
    ) t;
  END IF;

  SELECT coalesce(jsonb_agg(row_json), '[]'::jsonb)
  INTO v_trades
  FROM (
    SELECT jsonb_build_object(
      'id', mt.id,
      'trader_name', coalesce(nullif(btrim(pr.display_name), ''), pr.handle, 'User'),
      'trader_handle', coalesce(pr.handle, 'user'),
      'trader_avatar_url', pr.avatar_url,
      'trader_tier', coalesce(pr.account_tier, 'free'),
      'trader_shape', coalesce(pr.avatar_shape, 'circle'),
      'side', mt.side,
      'shares', round(mt.shares, 4),
      'kz_amount', round(mt.kz_amount, 2),
      'creator_fee_kz', round(coalesce(mt.creator_fee_kz, 0), 4),
      'protocol_fee_kz', round(coalesce(mt.protocol_fee_kz, 0), 4),
      'spot_after_kz', round(mt.spot_after_kz, 4),
      'created_at', mt.created_at
    ) AS row_json
    FROM public.market_trades mt
    JOIN public.profiles pr ON pr.id = mt.user_id
    WHERE mt.market_id = v_market.id
    ORDER BY mt.created_at DESC
    LIMIT 25
  ) tr;

  SELECT coalesce(jsonb_agg(jsonb_build_object('t', mt.created_at, 'p', round(mt.spot_after_kz, 4)) ORDER BY mt.created_at ASC), '[]'::jsonb)
  INTO v_history
  FROM (
    SELECT created_at, spot_after_kz
    FROM public.market_trades
    WHERE market_id = v_market.id
    ORDER BY created_at DESC
    LIMIT 80
  ) mt;

  RETURN jsonb_build_object(
    'has_market', true,
    'market_id', v_market.id,
    'ticker', v_market.ticker,
    'shares_supply', v_supply,
    'spot_kz', round(v_spot_kz, 4),
    'volume_kz', coalesce(v_market.volume_kz, 0),
    'creator_royalties_kz', round(coalesce(v_market.creator_royalties_kz, 0), 4),
    'protocol_fees_kz', round(coalesce(v_market.protocol_fees_kz, 0), 4),
    'fees_paid_kz', round(coalesce(v_market.fees_paid_kz, 0), 4),
    'holders_count', v_holders_count,
    'heat_score', coalesce(v_market.heat_score, 0),
    'price_floor_kz', coalesce(v_market.price_floor_kz, 0.10),
    'top_holders_pct', v_top_pct,
    'owned_shares', round(coalesce(v_owned_shares, 0), 4),
    'avg_entry_kz', round(coalesce(v_avg_entry_kz, 0), 4),
    'holders', v_holders,
    'recent_trades', v_trades,
    'price_history', v_history
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.get_post_market_activity(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_post_market_activity(uuid) TO authenticated;

-- 1c. Unified Post Market Hub RPC returning BOTH active markets AND recent published posts with caller's positions.
CREATE OR REPLACE FUNCTION public.list_post_markets_hub(p_limit int DEFAULT 40)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private', 'extensions', 'pg_temp'
AS $function$
DECLARE
  v_uid uuid := auth.uid();
  v_lim int := LEAST(100, GREATEST(5, COALESCE(p_limit, 40)));
  v_kz numeric := 0;
  v_markets jsonb := '[]'::jsonb;
BEGIN
  IF v_uid IS NOT NULL THEN
    SELECT COALESCE(kz_balance, 0) INTO v_kz FROM public.profiles WHERE id = v_uid;
  END IF;

  SELECT COALESCE(jsonb_agg(item), '[]'::jsonb)
    INTO v_markets
  FROM (
    SELECT jsonb_build_object(
      'post_id', p.id,
      'market_id', m.id,
      'has_market', (m.id IS NOT NULL),
      'ticker', COALESCE(m.ticker, upper(left(regexp_replace(COALESCE(pr.handle, 'KRUZ'), '[^a-zA-Z0-9]', '', 'g'), 5))),
      'post_snippet', COALESCE(nullif(btrim(p.title), ''), nullif(btrim(p.body), ''), ''),
      'post_kind', COALESCE(p.kind, 'pulse'),
      'media_json', COALESCE(p.media_json, '[]'::jsonb),
      'campus', COALESCE(p.campus, 'ALL'),
      'views_count', COALESCE(p.views_count, 0),
      'created_at', COALESCE(p.published_at, p.created_at),
      'author_id', pr.id,
      'author_handle', COALESCE(pr.handle, 'user'),
      'author_name', COALESCE(nullif(btrim(pr.display_name), ''), pr.handle, 'Creator'),
      'author_avatar_url', pr.avatar_url,
      'author_tier', COALESCE(pr.account_tier, 'free'),
      'author_avatar_shape', COALESCE(pr.avatar_shape, 'circle'),
      'affiliated_org', pr.affiliated_org,
      'affiliated_org_avatar_url', pr.affiliated_org_avatar_url,
      'shares_supply', ROUND(COALESCE(m.shares_supply, 0), 4),
      'spot_kz', ROUND(COALESCE(mm.spot_kz, private.kz_spot_price(COALESCE(m.shares_supply, 0))), 4),
      'market_cap_kz', ROUND(COALESCE(mm.market_cap_kz, 0), 2),
      'volume_kz', ROUND(COALESCE(m.volume_kz, 0), 2),
      'volume_24h_kz', ROUND(COALESCE(mm.volume_24h_kz, 0), 2),
      'trades_24h', COALESCE(mm.trades_24h, 0),
      'holders_count', COALESCE(mm.holders_count, 0),
      'heat_score', COALESCE(m.heat_score, 0),
      'price_floor_kz', COALESCE(m.price_floor_kz, 0.10),
      'change_24h_pct', COALESCE(mm.change_24h_pct, 0),
      'sparkline_json', COALESCE(mm.sparkline_json, '[]'::jsonb),
      'owned_shares', ROUND(COALESCE(mp.shares, 0), 4),
      'avg_entry_kz', ROUND(COALESCE(mp.avg_entry_kz, 0), 4)
    ) AS item
    FROM public.posts p
    JOIN public.profiles pr ON pr.id = p.author_id
    LEFT JOIN public.post_markets m ON m.post_id = p.id
    LEFT JOIN LATERAL private.market_24h_metrics(m.id) mm ON (m.id IS NOT NULL)
    LEFT JOIN public.market_positions mp ON (mp.market_id = m.id AND mp.user_id = v_uid)
    WHERE p.deleted_at IS NULL
      AND p.status = 'published'
      AND (p.scheduled_for IS NULL OR p.scheduled_for <= now())
      AND COALESCE(p.anonymous_mask, false) = false
      AND COALESCE(pr.is_banned, false) = false
      AND COALESCE(pr.account_status, 'active') <> 'suspended'
    ORDER BY
      (COALESCE(mp.shares, 0) > 0) DESC,
      (COALESCE(m.volume_kz, 0) > 0) DESC,
      COALESCE(mm.volume_24h_kz, 0) DESC,
      (COALESCE(mm.holders_count, 0) > 0) DESC,
      COALESCE(p.published_at, p.created_at) DESC
    LIMIT v_lim
  ) sub;

  RETURN jsonb_build_object(
    'kz_balance', ROUND(COALESCE(v_kz, 0), 2),
    'markets', v_markets
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.list_post_markets_hub(int) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.list_post_markets_hub(int) TO authenticated;

-- =============================================================================
-- 2. DISCORD-STYLE CUSTOM STATIC & ANIMATED EMOJIS
-- =============================================================================

CREATE TABLE IF NOT EXISTS public.custom_emojis (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  creator_id UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  shortcode TEXT NOT NULL CHECK (shortcode ~ '^[a-z0-9_]{2,32}$'),
  image_url TEXT NOT NULL,
  format TEXT NOT NULL DEFAULT 'png' CHECK (format IN ('png', 'webp', 'gif')),
  is_animated BOOLEAN NOT NULL DEFAULT false,
  visibility TEXT NOT NULL DEFAULT 'public' CHECK (visibility IN ('public', 'private')),
  community_slug TEXT NULL,
  usage_count INTEGER NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_custom_emojis_creator_shortcode
  ON public.custom_emojis (creator_id, shortcode);
CREATE INDEX IF NOT EXISTS idx_custom_emojis_public_popular
  ON public.custom_emojis (usage_count DESC, created_at DESC)
  WHERE visibility = 'public';
CREATE INDEX IF NOT EXISTS idx_custom_emojis_creator
  ON public.custom_emojis (creator_id, created_at DESC);

CREATE TABLE IF NOT EXISTS public.user_saved_emojis (
  user_id UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  emoji_id UUID NOT NULL REFERENCES public.custom_emojis(id) ON DELETE CASCADE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, emoji_id)
);

CREATE INDEX IF NOT EXISTS idx_user_saved_emojis_user
  ON public.user_saved_emojis (user_id, created_at DESC);

ALTER TABLE public.custom_emojis ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_saved_emojis ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS custom_emojis_select ON public.custom_emojis;
CREATE POLICY custom_emojis_select ON public.custom_emojis
  FOR SELECT TO authenticated
  USING (visibility = 'public' OR creator_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS custom_emojis_insert_own ON public.custom_emojis;
CREATE POLICY custom_emojis_insert_own ON public.custom_emojis
  FOR INSERT TO authenticated
  WITH CHECK (creator_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS custom_emojis_update_own ON public.custom_emojis;
CREATE POLICY custom_emojis_update_own ON public.custom_emojis
  FOR UPDATE TO authenticated
  USING (creator_id = (SELECT auth.uid()))
  WITH CHECK (creator_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS custom_emojis_delete_own ON public.custom_emojis;
CREATE POLICY custom_emojis_delete_own ON public.custom_emojis
  FOR DELETE TO authenticated
  USING (creator_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS user_saved_emojis_select_own ON public.user_saved_emojis;
CREATE POLICY user_saved_emojis_select_own ON public.user_saved_emojis
  FOR SELECT TO authenticated
  USING (user_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS user_saved_emojis_insert_own ON public.user_saved_emojis;
CREATE POLICY user_saved_emojis_insert_own ON public.user_saved_emojis
  FOR INSERT TO authenticated
  WITH CHECK (user_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS user_saved_emojis_delete_own ON public.user_saved_emojis;
CREATE POLICY user_saved_emojis_delete_own ON public.user_saved_emojis
  FOR DELETE TO authenticated
  USING (user_id = (SELECT auth.uid()));

GRANT SELECT, INSERT, UPDATE, DELETE ON public.custom_emojis TO authenticated;
GRANT SELECT, INSERT, DELETE ON public.user_saved_emojis TO authenticated;

-- RPC: list_custom_emojis
CREATE OR REPLACE FUNCTION public.list_custom_emojis(
  p_query text DEFAULT NULL,
  p_limit int DEFAULT 120
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
DECLARE
  v_uid uuid := auth.uid();
  v_q text := lower(btrim(COALESCE(p_query, '')));
  v_lim int := LEAST(200, GREATEST(10, COALESCE(p_limit, 120)));
  v_mine jsonb := '[]'::jsonb;
  v_saved jsonb := '[]'::jsonb;
  v_community jsonb := '[]'::jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT COALESCE(jsonb_agg(row_obj), '[]'::jsonb) INTO v_mine
  FROM (
    SELECT jsonb_build_object(
      'id', e.id,
      'creator_id', e.creator_id,
      'creator_handle', COALESCE(pr.handle, 'user'),
      'creator_name', COALESCE(nullif(btrim(pr.display_name), ''), pr.handle, 'Creator'),
      'creator_avatar_url', pr.avatar_url,
      'shortcode', e.shortcode,
      'image_url', e.image_url,
      'format', e.format,
      'is_animated', e.is_animated,
      'visibility', e.visibility,
      'community_slug', e.community_slug,
      'usage_count', e.usage_count,
      'created_at', e.created_at,
      'is_mine', true,
      'is_saved', EXISTS (SELECT 1 FROM public.user_saved_emojis s WHERE s.user_id = v_uid AND s.emoji_id = e.id)
    ) AS row_obj
    FROM public.custom_emojis e
    JOIN public.profiles pr ON pr.id = e.creator_id
    WHERE e.creator_id = v_uid
      AND (v_q = '' OR e.shortcode LIKE '%' || v_q || '%')
    ORDER BY e.created_at DESC
    LIMIT v_lim
  ) m;

  SELECT COALESCE(jsonb_agg(row_obj), '[]'::jsonb) INTO v_saved
  FROM (
    SELECT jsonb_build_object(
      'id', e.id,
      'creator_id', e.creator_id,
      'creator_handle', COALESCE(pr.handle, 'user'),
      'creator_name', COALESCE(nullif(btrim(pr.display_name), ''), pr.handle, 'Creator'),
      'creator_avatar_url', pr.avatar_url,
      'shortcode', e.shortcode,
      'image_url', e.image_url,
      'format', e.format,
      'is_animated', e.is_animated,
      'visibility', e.visibility,
      'community_slug', e.community_slug,
      'usage_count', e.usage_count,
      'created_at', e.created_at,
      'is_mine', (e.creator_id = v_uid),
      'is_saved', true
    ) AS row_obj
    FROM public.user_saved_emojis s
    JOIN public.custom_emojis e ON e.id = s.emoji_id
    JOIN public.profiles pr ON pr.id = e.creator_id
    WHERE s.user_id = v_uid
      AND (e.visibility = 'public' OR e.creator_id = v_uid)
      AND (v_q = '' OR e.shortcode LIKE '%' || v_q || '%')
    ORDER BY s.created_at DESC
    LIMIT v_lim
  ) sv;

  SELECT COALESCE(jsonb_agg(row_obj), '[]'::jsonb) INTO v_community
  FROM (
    SELECT jsonb_build_object(
      'id', e.id,
      'creator_id', e.creator_id,
      'creator_handle', COALESCE(pr.handle, 'user'),
      'creator_name', COALESCE(nullif(btrim(pr.display_name), ''), pr.handle, 'Creator'),
      'creator_avatar_url', pr.avatar_url,
      'shortcode', e.shortcode,
      'image_url', e.image_url,
      'format', e.format,
      'is_animated', e.is_animated,
      'visibility', e.visibility,
      'community_slug', e.community_slug,
      'usage_count', e.usage_count,
      'created_at', e.created_at,
      'is_mine', (e.creator_id = v_uid),
      'is_saved', EXISTS (SELECT 1 FROM public.user_saved_emojis s WHERE s.user_id = v_uid AND s.emoji_id = e.id)
    ) AS row_obj
    FROM public.custom_emojis e
    JOIN public.profiles pr ON pr.id = e.creator_id
    WHERE e.visibility = 'public'
      AND (v_q = '' OR e.shortcode LIKE '%' || v_q || '%')
    ORDER BY e.usage_count DESC, e.created_at DESC
    LIMIT v_lim
  ) cm;

  RETURN jsonb_build_object(
    'mine', v_mine,
    'saved', v_saved,
    'community', v_community
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.list_custom_emojis(text, int) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.list_custom_emojis(text, int) TO authenticated;

-- RPC: create_custom_emoji
CREATE OR REPLACE FUNCTION public.create_custom_emoji(
  p_id uuid,
  p_shortcode text,
  p_image_url text,
  p_format text DEFAULT 'png',
  p_is_animated boolean DEFAULT false,
  p_visibility text DEFAULT 'public',
  p_community_slug text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
DECLARE
  v_uid uuid := auth.uid();
  v_code text := lower(regexp_replace(COALESCE(p_shortcode, ''), '[^a-zA-Z0-9_]', '', 'g'));
  v_fmt text := lower(btrim(COALESCE(p_format, 'png')));
  v_vis text := lower(btrim(COALESCE(p_visibility, 'public')));
  v_url text := btrim(COALESCE(p_image_url, ''));
  v_count int;
  v_row public.custom_emojis%ROWTYPE;
  v_handle text;
  v_name text;
  v_avatar text;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  IF length(v_code) < 2 OR length(v_code) > 32 THEN
    RAISE EXCEPTION 'Emoji name must be 2 to 32 letters, numbers, or underscores';
  END IF;
  IF v_fmt NOT IN ('png', 'webp', 'gif') THEN
    RAISE EXCEPTION 'Invalid emoji format';
  END IF;
  IF v_vis NOT IN ('public', 'private') THEN
    v_vis := 'public';
  END IF;
  IF v_url = '' OR v_url NOT LIKE 'https://%' THEN
    RAISE EXCEPTION 'Invalid emoji image URL';
  END IF;

  SELECT COUNT(*)::int INTO v_count FROM public.custom_emojis WHERE creator_id = v_uid;
  IF v_count >= 100 THEN
    RAISE EXCEPTION 'You have reached the limit of 100 custom emojis';
  END IF;

  IF EXISTS (SELECT 1 FROM public.custom_emojis WHERE creator_id = v_uid AND shortcode = v_code) THEN
    RAISE EXCEPTION 'You already have an emoji named :%:', v_code;
  END IF;

  INSERT INTO public.custom_emojis (
    id, creator_id, shortcode, image_url, format, is_animated, visibility, community_slug
  ) VALUES (
    COALESCE(p_id, gen_random_uuid()),
    v_uid,
    v_code,
    v_url,
    v_fmt,
    COALESCE(p_is_animated, false),
    v_vis,
    NULLIF(btrim(COALESCE(p_community_slug, '')), '')
  )
  RETURNING * INTO v_row;

  SELECT COALESCE(handle, 'user'), COALESCE(nullif(btrim(display_name), ''), handle, 'Creator'), avatar_url
    INTO v_handle, v_name, v_avatar
  FROM public.profiles WHERE id = v_uid;

  RETURN jsonb_build_object(
    'id', v_row.id,
    'creator_id', v_row.creator_id,
    'creator_handle', v_handle,
    'creator_name', v_name,
    'creator_avatar_url', v_avatar,
    'shortcode', v_row.shortcode,
    'image_url', v_row.image_url,
    'format', v_row.format,
    'is_animated', v_row.is_animated,
    'visibility', v_row.visibility,
    'community_slug', v_row.community_slug,
    'usage_count', v_row.usage_count,
    'created_at', v_row.created_at,
    'is_mine', true,
    'is_saved', false
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.create_custom_emoji(uuid, text, text, text, boolean, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.create_custom_emoji(uuid, text, text, text, boolean, text, text) TO authenticated;

-- RPC: delete_custom_emoji
CREATE OR REPLACE FUNCTION public.delete_custom_emoji(p_emoji_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
DECLARE
  v_uid uuid := auth.uid();
  v_deleted uuid;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  DELETE FROM public.custom_emojis
  WHERE id = p_emoji_id AND creator_id = v_uid
  RETURNING id INTO v_deleted;
  IF v_deleted IS NULL THEN
    RAISE EXCEPTION 'Emoji not found or not owned by you';
  END IF;
  RETURN jsonb_build_object('ok', true, 'id', v_deleted);
END;
$function$;

REVOKE ALL ON FUNCTION public.delete_custom_emoji(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.delete_custom_emoji(uuid) TO authenticated;

-- RPC: toggle_save_custom_emoji
CREATE OR REPLACE FUNCTION public.toggle_save_custom_emoji(p_emoji_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
DECLARE
  v_uid uuid := auth.uid();
  v_exists boolean := false;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  IF NOT EXISTS (
    SELECT 1 FROM public.custom_emojis
    WHERE id = p_emoji_id AND (visibility = 'public' OR creator_id = v_uid)
  ) THEN
    RAISE EXCEPTION 'Emoji not found';
  END IF;

  SELECT EXISTS (
    SELECT 1 FROM public.user_saved_emojis WHERE user_id = v_uid AND emoji_id = p_emoji_id
  ) INTO v_exists;

  IF v_exists THEN
    DELETE FROM public.user_saved_emojis WHERE user_id = v_uid AND emoji_id = p_emoji_id;
    RETURN jsonb_build_object('saved', false, 'emoji_id', p_emoji_id);
  ELSE
    INSERT INTO public.user_saved_emojis (user_id, emoji_id) VALUES (v_uid, p_emoji_id)
    ON CONFLICT DO NOTHING;
    RETURN jsonb_build_object('saved', true, 'emoji_id', p_emoji_id);
  END IF;
END;
$function$;

REVOKE ALL ON FUNCTION public.toggle_save_custom_emoji(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.toggle_save_custom_emoji(uuid) TO authenticated;

-- RPC: increment_custom_emoji_usage
CREATE OR REPLACE FUNCTION public.increment_custom_emoji_usage(p_emoji_ids uuid[])
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
DECLARE
  v_uid uuid := auth.uid();
  v_cnt int := 0;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  IF p_emoji_ids IS NULL OR array_length(p_emoji_ids, 1) IS NULL THEN
    RETURN jsonb_build_object('ok', true, 'updated', 0);
  END IF;
  UPDATE public.custom_emojis
  SET usage_count = usage_count + 1
  WHERE id = ANY(p_emoji_ids[1:20])
    AND (visibility = 'public' OR creator_id = v_uid);
  GET DIAGNOSTICS v_cnt = ROW_COUNT;
  RETURN jsonb_build_object('ok', true, 'updated', v_cnt);
END;
$function$;

REVOKE ALL ON FUNCTION public.increment_custom_emoji_usage(uuid[]) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.increment_custom_emoji_usage(uuid[]) TO authenticated;

-- RPC: get_custom_emojis_by_ids
CREATE OR REPLACE FUNCTION public.get_custom_emojis_by_ids(p_ids uuid[])
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
DECLARE
  v_uid uuid := auth.uid();
  v_items jsonb := '[]'::jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  IF p_ids IS NULL OR array_length(p_ids, 1) IS NULL THEN
    RETURN '[]'::jsonb;
  END IF;
  SELECT COALESCE(jsonb_agg(jsonb_build_object(
    'id', e.id,
    'creator_id', e.creator_id,
    'creator_handle', COALESCE(pr.handle, 'user'),
    'creator_name', COALESCE(nullif(btrim(pr.display_name), ''), pr.handle, 'Creator'),
    'creator_avatar_url', pr.avatar_url,
    'shortcode', e.shortcode,
    'image_url', e.image_url,
    'format', e.format,
    'is_animated', e.is_animated,
    'visibility', e.visibility,
    'community_slug', e.community_slug,
    'usage_count', e.usage_count,
    'created_at', e.created_at,
    'is_mine', (e.creator_id = v_uid),
    'is_saved', EXISTS (SELECT 1 FROM public.user_saved_emojis s WHERE s.user_id = v_uid AND s.emoji_id = e.id)
  )), '[]'::jsonb)
    INTO v_items
  FROM public.custom_emojis e
  JOIN public.profiles pr ON pr.id = e.creator_id
  WHERE e.id = ANY(p_ids[1:50])
    AND (e.visibility = 'public' OR e.creator_id = v_uid);
  RETURN v_items;
END;
$function$;

REVOKE ALL ON FUNCTION public.get_custom_emojis_by_ids(uuid[]) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_custom_emojis_by_ids(uuid[]) TO authenticated;

-- =============================================================================
-- 3. REALTIME MESSAGES REPLICA IDENTITY & AUTO READ-RECEIPT TRIGGER
-- =============================================================================
ALTER TABLE public.messages REPLICA IDENTITY FULL;

CREATE OR REPLACE FUNCTION private.fn_messages_mark_prior_seen()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
DECLARE
  v_req_status text;
  v_send_receipts boolean := false;
BEGIN
  IF NEW.sender_id IS NULL OR NEW.conversation_id IS NULL THEN
    RETURN NEW;
  END IF;
  IF coalesce(NEW.media_type, '') = 'system' THEN
    RETURN NEW;
  END IF;

  SELECT coalesce(cm.request_status, 'accepted')
    INTO v_req_status
    FROM public.conversation_members cm
   WHERE cm.conversation_id = NEW.conversation_id
     AND cm.user_id = NEW.sender_id;

  IF NOT FOUND THEN
    RETURN NEW;
  END IF;

  UPDATE public.conversation_members
     SET unread_count = 0, last_read_at = now()
   WHERE conversation_id = NEW.conversation_id
     AND user_id = NEW.sender_id;

  IF v_req_status = 'pending' THEN
    SELECT coalesce(dm_read_receipts_in_requests, false)
      INTO v_send_receipts
      FROM public.profiles
     WHERE id = NEW.sender_id;
    IF NOT v_send_receipts THEN
      RETURN NEW;
    END IF;
  END IF;

  INSERT INTO public.message_reads (message_id, conversation_id, user_id, read_at)
  SELECT m.id, m.conversation_id, NEW.sender_id, now()
  FROM (
    SELECT id, conversation_id
    FROM public.messages
    WHERE conversation_id = NEW.conversation_id
      AND sender_id <> NEW.sender_id
      AND unsent_at IS NULL
      AND created_at <= NEW.created_at
    ORDER BY created_at DESC
    LIMIT 120
  ) m
  ON CONFLICT (message_id, user_id) DO NOTHING;

  UPDATE public.messages
     SET status = 'seen'
   WHERE conversation_id = NEW.conversation_id
     AND sender_id <> NEW.sender_id
     AND coalesce(status, 'sent') <> 'seen'
     AND unsent_at IS NULL
     AND created_at <= NEW.created_at;

  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_messages_mark_prior_seen ON public.messages;
CREATE TRIGGER trg_messages_mark_prior_seen
  AFTER INSERT ON public.messages
  FOR EACH ROW
  EXECUTE FUNCTION private.fn_messages_mark_prior_seen();
