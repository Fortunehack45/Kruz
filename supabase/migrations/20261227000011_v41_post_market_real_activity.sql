-- v41: Real Post Market holders, trades, and price history RPC (zero mock/demo data)
CREATE OR REPLACE FUNCTION public.get_post_market_activity(p_post_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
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
BEGIN
  IF p_post_id IS NULL THEN
    RETURN jsonb_build_object(
      'has_market', false,
      'shares_supply', 0,
      'volume_kz', 0,
      'holders_count', 0,
      'heat_score', 0,
      'price_floor_kz', 0.10,
      'top_holders_pct', 0,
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
      'volume_kz', 0,
      'holders_count', 0,
      'heat_score', 0,
      'price_floor_kz', 0.10,
      'top_holders_pct', 0,
      'holders', '[]'::jsonb,
      'recent_trades', '[]'::jsonb,
      'price_history', '[]'::jsonb
    );
  END IF;

  v_supply := coalesce(v_market.shares_supply, 0);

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
    'shares_supply', v_supply,
    'volume_kz', coalesce(v_market.volume_kz, 0),
    'holders_count', v_holders_count,
    'heat_score', coalesce(v_market.heat_score, 0),
    'price_floor_kz', coalesce(v_market.price_floor_kz, 0.10),
    'top_holders_pct', v_top_pct,
    'holders', v_holders,
    'recent_trades', v_trades,
    'price_history', v_history
  );
END;
$$;

REVOKE ALL ON FUNCTION public.get_post_market_activity(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_post_market_activity(uuid) TO authenticated;
