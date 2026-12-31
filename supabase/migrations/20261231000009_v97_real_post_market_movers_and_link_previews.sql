-- v97: Real Post Market Movers metrics (X/Zora/Giggles linear bonding curve + true 24h delta & sparkline)
--      + link_preview_json columns on messages & post_comments.

ALTER TABLE public.messages
  ADD COLUMN IF NOT EXISTS link_preview_json jsonb;

ALTER TABLE public.post_comments
  ADD COLUMN IF NOT EXISTS link_preview_json jsonb;

-- Aggregate-only market metrics helper so v_trending_markets remains security_invoker=true
-- while still computing accurate counts/24h delta/sparkline for both anon and authenticated callers.
CREATE OR REPLACE FUNCTION private.market_24h_metrics(p_market_id uuid)
RETURNS TABLE (
  spot_kz numeric,
  market_cap_kz numeric,
  volume_24h_kz numeric,
  trades_24h integer,
  holders_count integer,
  ref_price_24h numeric,
  change_24h_pct numeric,
  sparkline_json jsonb
)
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_supply numeric := 0;
  v_spot numeric := 1.00;
  v_mcap numeric := 0;
  v_vol_24h numeric := 0;
  v_trades_24h integer := 0;
  v_holders integer := 0;
  v_ref numeric := 1.00;
  v_change numeric := 0;
  v_spark jsonb := '[]'::jsonb;
  v_raw_count integer := 0;
  v_cutoff timestamptz := now() - interval '24 hours';
BEGIN
  SELECT COALESCE(m.shares_supply, 0)
    INTO v_supply
  FROM public.post_markets m
  WHERE m.id = p_market_id;

  v_spot := private.kz_spot_price(v_supply);
  v_mcap := ROUND(v_spot * GREATEST(0, v_supply), 2);

  SELECT
    COALESCE(ROUND(SUM(t.kz_amount), 2), 0),
    COUNT(*)::integer
  INTO v_vol_24h, v_trades_24h
  FROM public.market_trades t
  WHERE t.market_id = p_market_id
    AND t.created_at >= v_cutoff;

  SELECT COUNT(*)::integer
    INTO v_holders
  FROM public.market_positions mp
  WHERE mp.market_id = p_market_id
    AND mp.shares > 0.000001;

  SELECT t.spot_after_kz
    INTO v_ref
  FROM public.market_trades t
  WHERE t.market_id = p_market_id
    AND t.created_at <= v_cutoff
    AND t.spot_after_kz IS NOT NULL
    AND t.spot_after_kz > 0
  ORDER BY t.created_at DESC
  LIMIT 1;

  IF v_ref IS NULL OR v_ref <= 0 THEN
    v_ref := 1.00;
  END IF;

  v_change := CASE
    WHEN v_ref > 0 THEN ROUND(((v_spot - v_ref) / v_ref) * 100.0, 1)
    ELSE 0
  END;

  SELECT
    COUNT(*)::integer,
    COALESCE(
      jsonb_agg(ROUND(sub.spot_after_kz, 4) ORDER BY sub.created_at ASC, sub.seq_no ASC NULLS LAST),
      '[]'::jsonb
    )
  INTO v_raw_count, v_spark
  FROM (
    SELECT t.spot_after_kz, t.created_at, t.seq_no
    FROM public.market_trades t
    WHERE t.market_id = p_market_id
      AND t.spot_after_kz IS NOT NULL
    ORDER BY t.created_at DESC, t.seq_no DESC NULLS LAST
    LIMIT 16
  ) sub;

  IF v_raw_count = 1 THEN
    v_spark := jsonb_build_array(1.00) || v_spark;
  END IF;

  RETURN QUERY SELECT
    ROUND(v_spot, 4),
    v_mcap,
    v_vol_24h,
    v_trades_24h,
    v_holders,
    ROUND(v_ref, 4),
    v_change,
    v_spark;
END;
$$;

REVOKE ALL ON FUNCTION private.market_24h_metrics(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION private.market_24h_metrics(uuid) TO anon, authenticated, service_role;

DROP VIEW IF EXISTS public.v_trending_markets;

CREATE VIEW public.v_trending_markets
WITH (security_invoker = true) AS
SELECT
  m.id,
  m.post_id,
  m.ticker,
  m.shares_supply,
  m.heat_score,
  m.volume_kz,
  COALESCE(mm.holders_count, 0) AS holders_count,
  m.price_floor_kz,
  m.created_at,
  m.updated_at,
  p.body AS post_snippet,
  p.media_json,
  p.campus,
  p.views_count,
  pr.handle AS author_handle,
  pr.display_name AS author_name,
  pr.avatar_url AS author_avatar_url,
  pr.account_tier AS author_tier,
  pr.affiliated_org,
  COALESCE(mm.spot_kz, private.kz_spot_price(m.shares_supply)) AS spot_kz,
  COALESCE(mm.market_cap_kz, 0) AS market_cap_kz,
  COALESCE(mm.volume_24h_kz, 0) AS volume_24h_kz,
  COALESCE(mm.trades_24h, 0) AS trades_24h,
  COALESCE(mm.change_24h_pct, 0) AS change_24h_pct,
  COALESCE(mm.sparkline_json, '[]'::jsonb) AS sparkline_json
FROM public.post_markets m
JOIN public.posts p ON p.id = m.post_id
JOIN public.profiles pr ON pr.id = p.author_id
LEFT JOIN LATERAL private.market_24h_metrics(m.id) mm ON true
WHERE p.deleted_at IS NULL
  AND p.status = 'published'::text
  AND (p.scheduled_for IS NULL OR p.scheduled_for <= now())
  AND COALESCE(pr.is_banned, false) = false
  AND COALESCE(pr.account_status, 'active'::text) <> 'suspended'::text
ORDER BY
  COALESCE(mm.volume_24h_kz, 0) DESC,
  (COALESCE(m.shares_supply, 0) > 0) DESC,
  ABS(COALESCE(mm.change_24h_pct, 0)) DESC,
  COALESCE(m.volume_kz, 0) DESC,
  m.created_at DESC;

GRANT SELECT ON public.v_trending_markets TO anon, authenticated;

-- Upgrade fetch_post_market to compute true 24h change, 24h volume, trades_24h, market_cap_kz, and live holders_count.
CREATE OR REPLACE FUNCTION public.fetch_post_market(p_post_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private', 'extensions', 'pg_temp'
AS $function$
DECLARE
  v_uid UUID := auth.uid();
  v_market public.post_markets%ROWTYPE;
  v_pos_shares NUMERIC := 0;
  v_pos_avg NUMERIC := 0;
  v_trades JSONB := '[]'::jsonb;
  v_spot NUMERIC;
  v_holders INT := 0;
  v_head_hash TEXT := 'GENESIS';
  v_mcap NUMERIC := 0;
  v_vol_24h NUMERIC := 0;
  v_trades_24h INT := 0;
  v_change_24h NUMERIC := 0;
  v_spark JSONB := '[]'::jsonb;
BEGIN
  SELECT * INTO v_market FROM public.post_markets WHERE post_id = p_post_id;

  IF NOT FOUND THEN
    RETURN jsonb_build_object(
      'post_id', p_post_id,
      'exists', false,
      'spot_kz', 1.00,
      'market_cap_kz', 0,
      'floor_kz', 0.10,
      'shares_supply', 0,
      'reserve_kz', 0,
      'volume_kz', 0,
      'volume_24h_kz', 0,
      'trades_24h', 0,
      'creator_royalties_kz', 0,
      'protocol_fees_kz', 0,
      'fees_paid_kz', 0,
      'heat_score', 0,
      'holders_count', 0,
      'owned_shares', 0,
      'avg_entry_kz', 0,
      'change_24h_pct', 0,
      'sparkline_json', '[]'::jsonb,
      'head_hash', 'GENESIS',
      'trades', '[]'::jsonb
    );
  END IF;

  SELECT
    mm.spot_kz,
    mm.market_cap_kz,
    mm.volume_24h_kz,
    mm.trades_24h,
    mm.holders_count,
    mm.change_24h_pct,
    mm.sparkline_json
  INTO
    v_spot,
    v_mcap,
    v_vol_24h,
    v_trades_24h,
    v_holders,
    v_change_24h,
    v_spark
  FROM private.market_24h_metrics(v_market.id) mm;

  IF v_uid IS NOT NULL THEN
    SELECT COALESCE(shares, 0), COALESCE(avg_entry_kz, 0)
      INTO v_pos_shares, v_pos_avg
    FROM public.market_positions
    WHERE market_id = v_market.id AND user_id = v_uid;
  END IF;

  SELECT COALESCE(entry_hash, 'GENESIS') INTO v_head_hash
  FROM public.market_trades
  WHERE market_id = v_market.id AND seq_no IS NOT NULL
  ORDER BY seq_no DESC
  LIMIT 1;

  SELECT COALESCE(jsonb_agg(t_row ORDER BY (t_row->>'seq_no')::bigint ASC), '[]'::jsonb)
    INTO v_trades
  FROM (
    SELECT jsonb_build_object(
      'id', t.id,
      'seq_no', t.seq_no,
      'side', t.side,
      'shares', t.shares,
      'kz_amount', t.kz_amount,
      'fee_kz', t.fee_kz,
      'creator_fee_kz', t.creator_fee_kz,
      'protocol_fee_kz', t.protocol_fee_kz,
      'spot_after_kz', t.spot_after_kz,
      'entry_hash', t.entry_hash,
      'created_at', t.created_at
    ) AS t_row
    FROM public.market_trades t
    WHERE t.market_id = v_market.id
    ORDER BY t.created_at DESC
    LIMIT 30
  ) sub;

  RETURN jsonb_build_object(
    'post_id', p_post_id,
    'market_id', v_market.id,
    'exists', true,
    'ticker', v_market.ticker,
    'spot_kz', ROUND(COALESCE(v_spot, private.kz_spot_price(v_market.shares_supply)), 4),
    'market_cap_kz', COALESCE(v_mcap, 0),
    'floor_kz', v_market.price_floor_kz,
    'shares_supply', ROUND(v_market.shares_supply, 4),
    'reserve_kz', ROUND(v_market.reserve_kz, 4),
    'volume_kz', ROUND(v_market.volume_kz, 2),
    'volume_24h_kz', COALESCE(v_vol_24h, 0),
    'trades_24h', COALESCE(v_trades_24h, 0),
    'creator_royalties_kz', ROUND(COALESCE(v_market.creator_royalties_kz, 0), 4),
    'protocol_fees_kz', ROUND(COALESCE(v_market.protocol_fees_kz, 0), 4),
    'fees_paid_kz', ROUND(COALESCE(v_market.fees_paid_kz, 0), 4),
    'heat_score', v_market.heat_score,
    'holders_count', COALESCE(v_holders, 0),
    'owned_shares', ROUND(COALESCE(v_pos_shares, 0), 4),
    'avg_entry_kz', ROUND(COALESCE(v_pos_avg, 0), 4),
    'change_24h_pct', COALESCE(v_change_24h, 0),
    'sparkline_json', COALESCE(v_spark, '[]'::jsonb),
    'head_hash', COALESCE(v_head_hash, 'GENESIS'),
    'trades', v_trades
  );
END;
$function$;
