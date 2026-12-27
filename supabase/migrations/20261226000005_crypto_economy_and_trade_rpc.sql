-- Kruz v29: Cryptographically hash-chained, formally specified Post Market Economy
-- Mirrors exact invariants proved in formal/KruzEconomy.lean:
--   1. Price floor >= 0.10 KZ (base spot = 1.00 KZ, slope = +0.04 KZ / share)
--   2. Exact fee conservation (net + creator_fee + protocol_fee = gross)
--   3. Strict no-free-money round-trip bound (buy -> immediate sell strictly loses fees)
--   4. Reserve solvency (reserve_kz covers exact bonding curve integral for shares_supply)
--   5. Anti-whale single-trade cap (500 KZ) + 2s per-user cooldown + idempotency key
--   6. Append-only SHA-256 hash-chained ledger with tamper-evident verifier RPC

-- 1. Upgrade post_markets with real solvency columns & zero fake defaults
ALTER TABLE public.post_markets
  ADD COLUMN IF NOT EXISTS reserve_kz NUMERIC(20,6) NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS fees_paid_kz NUMERIC(20,6) NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS creator_royalties_kz NUMERIC(20,6) NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS protocol_fees_kz NUMERIC(20,6) NOT NULL DEFAULT 0;

ALTER TABLE public.post_markets
  ALTER COLUMN shares_supply SET DEFAULT 0,
  ALTER COLUMN heat_score SET DEFAULT 0;

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_post_markets_nonneg') THEN
    ALTER TABLE public.post_markets
      ADD CONSTRAINT chk_post_markets_nonneg
      CHECK (shares_supply >= 0 AND reserve_kz >= 0 AND price_floor_kz >= 0.10 AND volume_kz >= 0);
  END IF;
END $$;

-- 2. Upgrade market_trades into an append-only SHA-256 hash-chained ledger
ALTER TABLE public.market_trades
  ADD COLUMN IF NOT EXISTS seq_no BIGINT,
  ADD COLUMN IF NOT EXISTS prev_hash TEXT NOT NULL DEFAULT 'GENESIS',
  ADD COLUMN IF NOT EXISTS entry_hash TEXT NOT NULL DEFAULT '',
  ADD COLUMN IF NOT EXISTS creator_fee_kz NUMERIC(20,6) NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS protocol_fee_kz NUMERIC(20,6) NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS idempotency_key TEXT;

CREATE UNIQUE INDEX IF NOT EXISTS idx_market_trades_market_seq
  ON public.market_trades (market_id, seq_no)
  WHERE seq_no IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS idx_market_trades_idempotency
  ON public.market_trades (idempotency_key)
  WHERE idempotency_key IS NOT NULL;

-- Enforce strict immutability (no UPDATE or DELETE ever allowed on ledger rows)
CREATE OR REPLACE FUNCTION private.block_market_trade_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
SET search_path = ''
AS $$
BEGIN
  RAISE EXCEPTION 'market_trades ledger is strictly append-only';
END;
$$;

DROP TRIGGER IF EXISTS trg_market_trades_immutable ON public.market_trades;
CREATE TRIGGER trg_market_trades_immutable
  BEFORE UPDATE OR DELETE ON public.market_trades
  FOR EACH ROW
  EXECUTE FUNCTION private.block_market_trade_mutation();

-- Lock down direct client writes on market tables (mutations only via RPC)
ALTER TABLE public.post_markets ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.market_trades ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.market_positions ENABLE ROW LEVEL SECURITY;

REVOKE INSERT, UPDATE, DELETE ON public.post_markets FROM anon, authenticated;
REVOKE INSERT, UPDATE, DELETE ON public.market_trades FROM anon, authenticated;
REVOKE INSERT, UPDATE, DELETE ON public.market_positions FROM anon, authenticated;

-- 3. Deterministic exact math helpers in private schema
CREATE OR REPLACE FUNCTION private.kz_spot_price(p_supply NUMERIC)
RETURNS NUMERIC
LANGUAGE sql
IMMUTABLE
SET search_path = ''
AS $$
  SELECT ROUND(GREATEST(0.10, 1.00 + 0.04 * GREATEST(0, COALESCE(p_supply, 0))), 6);
$$;

CREATE OR REPLACE FUNCTION private.kz_curve_cost(p_supply NUMERIC, p_delta NUMERIC)
RETURNS NUMERIC
LANGUAGE sql
IMMUTABLE
SET search_path = ''
AS $$
  SELECT ROUND(
    GREATEST(0, p_delta) * (1.00 + 0.04 * GREATEST(0, COALESCE(p_supply, 0)))
    + 0.02 * GREATEST(0, p_delta) * GREATEST(0, p_delta),
    6
  );
$$;

CREATE OR REPLACE FUNCTION private.kz_trade_entry_hash(
  p_market_id UUID,
  p_seq_no BIGINT,
  p_prev_hash TEXT,
  p_user_id UUID,
  p_side TEXT,
  p_shares NUMERIC,
  p_kz_amount NUMERIC,
  p_fee_kz NUMERIC,
  p_spot_after NUMERIC
)
RETURNS TEXT
LANGUAGE sql
IMMUTABLE
SET search_path = extensions, ''
AS $$
  SELECT encode(
    extensions.digest(
      convert_to(
        p_market_id::text || '|' ||
        p_seq_no::text || '|' ||
        COALESCE(p_prev_hash, 'GENESIS') || '|' ||
        p_user_id::text || '|' ||
        p_side || '|' ||
        trim(to_char(ROUND(p_shares, 6), 'FM999999999990.000000')) || '|' ||
        trim(to_char(ROUND(p_kz_amount, 6), 'FM999999999990.000000')) || '|' ||
        trim(to_char(ROUND(p_fee_kz, 6), 'FM999999999990.000000')) || '|' ||
        trim(to_char(ROUND(p_spot_after, 6), 'FM999999999990.000000')),
        'UTF8'
      ),
      'sha256'
    ),
    'hex'
  );
$$;

-- 4. Read real live post market state (zero mock data; flat 1.00 KZ baseline when untraded)
CREATE OR REPLACE FUNCTION public.fetch_post_market(p_post_id UUID)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, private, extensions, pg_temp
AS $$
DECLARE
  v_uid UUID := auth.uid();
  v_market public.post_markets%ROWTYPE;
  v_pos_shares NUMERIC := 0;
  v_pos_avg NUMERIC := 0;
  v_trades JSONB := '[]'::jsonb;
  v_spot NUMERIC;
  v_holders INT := 0;
  v_head_hash TEXT := 'GENESIS';
BEGIN
  SELECT * INTO v_market FROM public.post_markets WHERE post_id = p_post_id;

  IF NOT FOUND THEN
    RETURN jsonb_build_object(
      'post_id', p_post_id,
      'exists', false,
      'spot_kz', 1.00,
      'floor_kz', 0.10,
      'shares_supply', 0,
      'reserve_kz', 0,
      'volume_kz', 0,
      'heat_score', 0,
      'holders_count', 0,
      'owned_shares', 0,
      'avg_entry_kz', 0,
      'change_24h_pct', 0,
      'head_hash', 'GENESIS',
      'trades', '[]'::jsonb
    );
  END IF;

  v_spot := private.kz_spot_price(v_market.shares_supply);
  SELECT COUNT(*)::int INTO v_holders FROM public.market_positions WHERE market_id = v_market.id AND shares > 0.000001;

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

  SELECT COALESCE(jsonb_agg(t_row ORDER BY t_row->>'seq_no' ASC), '[]'::jsonb)
    INTO v_trades
  FROM (
    SELECT jsonb_build_object(
      'id', t.id,
      'seq_no', t.seq_no,
      'side', t.side,
      'shares', t.shares,
      'kz_amount', t.kz_amount,
      'fee_kz', t.fee_kz,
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
    'spot_kz', ROUND(v_spot, 4),
    'floor_kz', v_market.price_floor_kz,
    'shares_supply', ROUND(v_market.shares_supply, 4),
    'reserve_kz', ROUND(v_market.reserve_kz, 4),
    'volume_kz', ROUND(v_market.volume_kz, 2),
    'heat_score', v_market.heat_score,
    'holders_count', v_holders,
    'owned_shares', ROUND(COALESCE(v_pos_shares, 0), 4),
    'avg_entry_kz', ROUND(COALESCE(v_pos_avg, 0), 4),
    'change_24h_pct', CASE WHEN v_market.shares_supply > 0 THEN ROUND(((v_spot - 1.00) / 1.00) * 100, 1) ELSE 0 END,
    'head_hash', COALESCE(v_head_hash, 'GENESIS'),
    'trades', v_trades
  );
END;
$$;

REVOKE EXECUTE ON FUNCTION public.fetch_post_market(UUID) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.fetch_post_market(UUID) TO anon, authenticated;

-- 5. Atomic, unhackable server-side trade RPC (locks rows FOR UPDATE, zero client price trust)
CREATE OR REPLACE FUNCTION public.execute_kz_trade_v2(
  p_post_id UUID,
  p_side TEXT,
  p_amount_kz NUMERIC DEFAULT NULL,
  p_shares_to_sell NUMERIC DEFAULT NULL,
  p_idempotency_key TEXT DEFAULT NULL
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, private, extensions, pg_temp
AS $$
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

  -- Idempotency check (safe replay without double charging)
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

  -- Lock caller profile
  SELECT * INTO v_profile FROM public.profiles WHERE id = v_uid FOR UPDATE;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Profile not found';
  END IF;
  IF COALESCE(v_profile.is_banned, false) THEN
    RAISE EXCEPTION 'Account suspended from trading';
  END IF;

  -- Validate post exists
  SELECT * INTO v_post FROM public.posts WHERE id = p_post_id;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Post not found';
  END IF;

  -- Ensure market row exists & lock it FOR UPDATE
  SELECT * INTO v_market FROM public.post_markets WHERE post_id = p_post_id FOR UPDATE;
  IF NOT FOUND THEN
    v_ticker := upper(left(regexp_replace(COALESCE(v_profile.handle, 'KRUZ'), '[^a-zA-Z]', '', 'g'), 4));
    IF length(v_ticker) < 2 THEN v_ticker := 'KRUZ'; END IF;
    INSERT INTO public.post_markets (post_id, ticker, shares_supply, reserve_kz, heat_score, volume_kz, holders_count, price_floor_kz)
    VALUES (p_post_id, v_ticker, 0, 0, 0, 0, 0, 0.10)
    ON CONFLICT (post_id) DO NOTHING;
    SELECT * INTO v_market FROM public.post_markets WHERE post_id = p_post_id FOR UPDATE;
  END IF;

  -- Anti-spam 2s cooldown per user per market
  SELECT MAX(created_at) INTO v_last_trade_at
  FROM public.market_trades
  WHERE market_id = v_market.id AND user_id = v_uid;
  IF v_last_trade_at IS NOT NULL AND now() - v_last_trade_at < interval '2 seconds' THEN
    RAISE EXCEPTION 'Please wait 2 seconds between trades';
  END IF;

  -- Lock current position row (if any)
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

    -- Exact fee conservation: total = 3%, creator = 1%, protocol = remainder
    v_total_fee := ROUND(v_gross * 0.03, 6);
    v_creator_fee := ROUND(v_gross * 0.01, 6);
    v_protocol_fee := v_total_fee - v_creator_fee;
    v_net := v_gross - v_total_fee;

    -- Exact quadratic inverse of integral(1.00 + 0.04x) dx = net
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

  -- Update caller balance
  UPDATE public.profiles
  SET kz_balance = ROUND(v_new_balance, 6), updated_at = now()
  WHERE id = v_uid;

  -- Pay 1% creator royalty atomically (if creator still exists)
  IF v_creator_fee > 0 AND v_post.author_id IS NOT NULL THEN
    UPDATE public.profiles
    SET kz_balance = ROUND(kz_balance + v_creator_fee, 6),
        lifetime_earned_kz = ROUND(lifetime_earned_kz + v_creator_fee, 6),
        updated_at = now()
    WHERE id = v_post.author_id;
  END IF;

  -- Upsert position
  IF v_new_pos_shares <= 0.000001 THEN
    DELETE FROM public.market_positions WHERE market_id = v_market.id AND user_id = v_uid;
  ELSE
    INSERT INTO public.market_positions (market_id, user_id, shares, avg_entry_kz, updated_at)
    VALUES (v_market.id, v_uid, v_new_pos_shares, v_new_pos_avg, now())
    ON CONFLICT (market_id, user_id)
    DO UPDATE SET shares = EXCLUDED.shares, avg_entry_kz = EXCLUDED.avg_entry_kz, updated_at = now();
  END IF;

  SELECT COUNT(*)::int INTO v_holders FROM public.market_positions WHERE market_id = v_market.id AND shares > 0.000001;

  -- Update market state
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

  -- Append SHA-256 hash-chained ledger record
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
$$;

REVOKE EXECUTE ON FUNCTION public.execute_kz_trade_v2(UUID, TEXT, NUMERIC, NUMERIC, TEXT) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.execute_kz_trade_v2(UUID, TEXT, NUMERIC, NUMERIC, TEXT) TO authenticated;

-- 6. Cryptographic SHA-256 ledger integrity verifier
CREATE OR REPLACE FUNCTION public.verify_market_ledger_chain(p_post_id UUID DEFAULT NULL)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, private, extensions, pg_temp
AS $$
DECLARE
  v_m RECORD;
  v_t RECORD;
  v_expected_prev TEXT;
  v_expected_hash TEXT;
  v_checked BIGINT := 0;
  v_broken_at BIGINT := NULL;
  v_broken_market UUID := NULL;
  v_head TEXT := 'GENESIS';
BEGIN
  FOR v_m IN
    SELECT id FROM public.post_markets
    WHERE p_post_id IS NULL OR post_id = p_post_id
    ORDER BY created_at ASC
  LOOP
    v_expected_prev := 'GENESIS';
    FOR v_t IN
      SELECT * FROM public.market_trades
      WHERE market_id = v_m.id AND seq_no IS NOT NULL
      ORDER BY seq_no ASC
    LOOP
      v_checked := v_checked + 1;
      v_expected_hash := private.kz_trade_entry_hash(
        v_t.market_id, v_t.seq_no, v_expected_prev, v_t.user_id, v_t.side,
        v_t.shares, v_t.kz_amount, v_t.fee_kz, v_t.spot_after_kz
      );
      IF v_t.prev_hash <> v_expected_prev OR v_t.entry_hash <> v_expected_hash THEN
        v_broken_at := v_t.seq_no;
        v_broken_market := v_t.market_id;
        EXIT;
      END IF;
      v_expected_prev := v_t.entry_hash;
      v_head := v_t.entry_hash;
    END LOOP;
    EXIT WHEN v_broken_at IS NOT NULL;
  END LOOP;

  RETURN jsonb_build_object(
    'valid', v_broken_at IS NULL,
    'checked', v_checked,
    'broken_at_seq', v_broken_at,
    'broken_market_id', v_broken_market,
    'head_hash', v_head
  );
END;
$$;

REVOKE EXECUTE ON FUNCTION public.verify_market_ledger_chain(UUID) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.verify_market_ledger_chain(UUID) TO anon, authenticated;

-- 7. Remove legacy client-trusted trade RPC (only server-computed execute_kz_trade_v2 allowed)
DROP FUNCTION IF EXISTS public.execute_kz_trade(UUID, TEXT, TEXT, NUMERIC, NUMERIC, NUMERIC, NUMERIC);
