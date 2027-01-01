-- ============================================================================
-- v103: Real-time Multiplayer Games (Chess, Tic-Tac-Toe, Connect 4, Checkers)
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.game_sessions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  game_type text NOT NULL CHECK (game_type IN ('chess', 'tictactoe', 'connect4', 'checkers')),
  conversation_id uuid REFERENCES public.conversations(id) ON DELETE SET NULL,
  host_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  guest_id uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  campus text NOT NULL DEFAULT 'ALL',
  status text NOT NULL DEFAULT 'waiting'
    CHECK (status IN ('waiting', 'active', 'finished', 'declined', 'abandoned')),
  board_state jsonb NOT NULL DEFAULT '{}'::jsonb,
  current_turn_user_id uuid,
  winner_id uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  result_reason text,
  move_count integer NOT NULL DEFAULT 0,
  time_control_sec integer NOT NULL DEFAULT 300 CHECK (time_control_sec >= 0 AND time_control_sec <= 3600),
  host_time_ms integer NOT NULL DEFAULT 300000,
  guest_time_ms integer NOT NULL DEFAULT 300000,
  turn_started_at timestamptz,
  draw_offered_by uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.game_moves (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  session_id uuid NOT NULL REFERENCES public.game_sessions(id) ON DELETE CASCADE,
  move_number integer NOT NULL,
  player_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  move_json jsonb NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (session_id, move_number)
);

CREATE TABLE IF NOT EXISTS public.game_player_stats (
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  game_type text NOT NULL CHECK (game_type IN ('chess', 'tictactoe', 'connect4', 'checkers')),
  wins integer NOT NULL DEFAULT 0,
  losses integer NOT NULL DEFAULT 0,
  draws integer NOT NULL DEFAULT 0,
  streak integer NOT NULL DEFAULT 0,
  best_streak integer NOT NULL DEFAULT 0,
  rating integer NOT NULL DEFAULT 1200,
  updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, game_type)
);

CREATE INDEX IF NOT EXISTS idx_game_sessions_open
  ON public.game_sessions (game_type, status, created_at DESC)
  WHERE status = 'waiting' AND guest_id IS NULL;

CREATE INDEX IF NOT EXISTS idx_game_sessions_host ON public.game_sessions (host_id, updated_at DESC);
CREATE INDEX IF NOT EXISTS idx_game_sessions_guest ON public.game_sessions (guest_id, updated_at DESC);
CREATE INDEX IF NOT EXISTS idx_game_sessions_conv ON public.game_sessions (conversation_id) WHERE conversation_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_game_stats_leaderboard ON public.game_player_stats (game_type, rating DESC, wins DESC);

ALTER TABLE public.game_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.game_moves ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.game_player_stats ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "game_sessions_select" ON public.game_sessions;
CREATE POLICY "game_sessions_select" ON public.game_sessions
  FOR SELECT TO authenticated
  USING (
    host_id = (SELECT auth.uid())
    OR guest_id = (SELECT auth.uid())
    OR (status = 'waiting' AND guest_id IS NULL)
    OR (conversation_id IS NOT NULL AND EXISTS (
      SELECT 1 FROM public.conversation_members cm
      WHERE cm.conversation_id = game_sessions.conversation_id
        AND cm.user_id = (SELECT auth.uid())
    ))
  );

DROP POLICY IF EXISTS "game_moves_select" ON public.game_moves;
CREATE POLICY "game_moves_select" ON public.game_moves
  FOR SELECT TO authenticated
  USING (
    EXISTS (
      SELECT 1 FROM public.game_sessions gs
      WHERE gs.id = game_moves.session_id
        AND (
          gs.host_id = (SELECT auth.uid())
          OR gs.guest_id = (SELECT auth.uid())
          OR (gs.conversation_id IS NOT NULL AND EXISTS (
            SELECT 1 FROM public.conversation_members cm
            WHERE cm.conversation_id = gs.conversation_id
              AND cm.user_id = (SELECT auth.uid())
          ))
        )
    )
  );

DROP POLICY IF EXISTS "game_player_stats_select_all" ON public.game_player_stats;
CREATE POLICY "game_player_stats_select_all" ON public.game_player_stats
  FOR SELECT TO anon, authenticated USING (true);

DO $$
BEGIN
  ALTER PUBLICATION supabase_realtime ADD TABLE public.game_sessions;
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

DO $$
BEGIN
  ALTER PUBLICATION supabase_realtime ADD TABLE public.game_moves;
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

-- Helper: update ELO + win/loss/draw stats atomically when a game finishes
CREATE OR REPLACE FUNCTION private.record_game_result(
  p_game_type text,
  p_host_id uuid,
  p_guest_id uuid,
  p_winner_id uuid,
  p_is_draw boolean
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_hr integer := 1200;
  v_gr integer := 1200;
  v_exp_h double precision;
  v_score_h double precision;
  v_delta integer;
BEGIN
  IF p_host_id IS NULL OR p_guest_id IS NULL OR p_host_id = p_guest_id THEN
    RETURN;
  END IF;

  INSERT INTO public.game_player_stats (user_id, game_type)
  VALUES (p_host_id, p_game_type), (p_guest_id, p_game_type)
  ON CONFLICT DO NOTHING;

  SELECT rating INTO v_hr FROM public.game_player_stats WHERE user_id = p_host_id AND game_type = p_game_type FOR UPDATE;
  SELECT rating INTO v_gr FROM public.game_player_stats WHERE user_id = p_guest_id AND game_type = p_game_type FOR UPDATE;

  v_exp_h := 1.0 / (1.0 + power(10.0, (v_gr - v_hr)::double precision / 400.0));
  v_score_h := CASE WHEN p_is_draw THEN 0.5 WHEN p_winner_id = p_host_id THEN 1.0 ELSE 0.0 END;
  v_delta := round(24.0 * (v_score_h - v_exp_h))::integer;

  IF p_is_draw THEN
    UPDATE public.game_player_stats
      SET draws = draws + 1, rating = greatest(100, rating + v_delta), updated_at = now()
      WHERE user_id = p_host_id AND game_type = p_game_type;
    UPDATE public.game_player_stats
      SET draws = draws + 1, rating = greatest(100, rating - v_delta), updated_at = now()
      WHERE user_id = p_guest_id AND game_type = p_game_type;
  ELSIF p_winner_id = p_host_id THEN
    UPDATE public.game_player_stats
      SET wins = wins + 1, streak = streak + 1, best_streak = greatest(best_streak, streak + 1),
          rating = greatest(100, rating + v_delta), updated_at = now()
      WHERE user_id = p_host_id AND game_type = p_game_type;
    UPDATE public.game_player_stats
      SET losses = losses + 1, streak = 0, rating = greatest(100, rating - v_delta), updated_at = now()
      WHERE user_id = p_guest_id AND game_type = p_game_type;
  ELSIF p_winner_id = p_guest_id THEN
    UPDATE public.game_player_stats
      SET losses = losses + 1, streak = 0, rating = greatest(100, rating + v_delta), updated_at = now()
      WHERE user_id = p_host_id AND game_type = p_game_type;
    UPDATE public.game_player_stats
      SET wins = wins + 1, streak = streak + 1, best_streak = greatest(best_streak, streak + 1),
          rating = greatest(100, rating - v_delta), updated_at = now()
      WHERE user_id = p_guest_id AND game_type = p_game_type;
  END IF;
END;
$$;

CREATE OR REPLACE FUNCTION public.create_game_session(
  p_game_type text,
  p_guest_id uuid DEFAULT NULL,
  p_conversation_id uuid DEFAULT NULL,
  p_time_control_sec integer DEFAULT 300,
  p_initial_board jsonb DEFAULT '{}'::jsonb
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_type text := lower(btrim(coalesce(p_game_type, '')));
  v_campus text;
  v_tc integer := greatest(0, least(3600, coalesce(p_time_control_sec, 300)));
  v_session public.game_sessions%ROWTYPE;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required.');
  END IF;
  IF v_type NOT IN ('chess', 'tictactoe', 'connect4', 'checkers') THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Unsupported game type.');
  END IF;
  IF p_guest_id IS NOT NULL AND p_guest_id = v_uid THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Challenge another player.');
  END IF;

  SELECT coalesce(campus, 'ALL') INTO v_campus FROM public.profiles WHERE id = v_uid;

  INSERT INTO public.game_sessions (
    game_type, conversation_id, host_id, guest_id, campus,
    status, board_state, current_turn_user_id,
    time_control_sec, host_time_ms, guest_time_ms
  )
  VALUES (
    v_type,
    p_conversation_id,
    v_uid,
    p_guest_id,
    v_campus,
    'waiting',
    coalesce(p_initial_board, '{}'::jsonb),
    v_uid,
    v_tc,
    CASE WHEN v_tc > 0 THEN v_tc * 1000 ELSE 0 END,
    CASE WHEN v_tc > 0 THEN v_tc * 1000 ELSE 0 END
  )
  RETURNING * INTO v_session;

  IF p_conversation_id IS NOT NULL AND EXISTS (
    SELECT 1 FROM public.conversation_members cm
    WHERE cm.conversation_id = p_conversation_id AND cm.user_id = v_uid
  ) THEN
    INSERT INTO public.messages (conversation_id, sender_id, body, attachment)
    VALUES (
      p_conversation_id,
      v_uid,
      '[KRUZ_GAME:' || v_session.id::text || ':' || v_type || ']',
      jsonb_build_object('kind', 'game_invite', 'session_id', v_session.id, 'game_type', v_type, 'host_id', v_uid)
    );
    UPDATE public.conversations SET updated_at = now() WHERE id = p_conversation_id;
  END IF;

  RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_session));
END;
$$;

REVOKE ALL ON FUNCTION public.create_game_session(text, uuid, uuid, integer, jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.create_game_session(text, uuid, uuid, integer, jsonb) TO authenticated;

CREATE OR REPLACE FUNCTION public.accept_game_session(p_session_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_s public.game_sessions%ROWTYPE;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required.');
  END IF;

  SELECT * INTO v_s FROM public.game_sessions WHERE id = p_session_id FOR UPDATE;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Game not found.');
  END IF;
  IF v_s.host_id = v_uid THEN
    RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_s));
  END IF;
  IF v_s.status = 'active' AND v_s.guest_id = v_uid THEN
    RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_s));
  END IF;
  IF v_s.status <> 'waiting' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Game is no longer open.');
  END IF;
  IF v_s.guest_id IS NOT NULL AND v_s.guest_id <> v_uid THEN
    RETURN jsonb_build_object('ok', false, 'error', 'This challenge is for someone else.');
  END IF;

  UPDATE public.game_sessions
  SET guest_id = v_uid,
      status = 'active',
      current_turn_user_id = v_s.host_id,
      turn_started_at = now(),
      updated_at = now()
  WHERE id = p_session_id
  RETURNING * INTO v_s;

  RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_s));
END;
$$;

REVOKE ALL ON FUNCTION public.accept_game_session(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.accept_game_session(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.submit_game_move(
  p_session_id uuid,
  p_move_json jsonb,
  p_next_board jsonb,
  p_next_turn_user_id uuid DEFAULT NULL,
  p_winner_id uuid DEFAULT NULL,
  p_result_reason text DEFAULT NULL,
  p_is_draw boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_s public.game_sessions%ROWTYPE;
  v_elapsed_ms integer := 0;
  v_host_ms integer;
  v_guest_ms integer;
  v_next_status text := 'active';
  v_move_no integer;
  v_winner uuid := p_winner_id;
  v_reason text := p_result_reason;
  v_draw boolean := coalesce(p_is_draw, false);
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required.');
  END IF;

  SELECT * INTO v_s FROM public.game_sessions WHERE id = p_session_id FOR UPDATE;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Game not found.');
  END IF;
  IF v_s.status <> 'active' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Game is not active.');
  END IF;
  IF v_s.current_turn_user_id <> v_uid THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Not your turn.');
  END IF;

  v_host_ms := v_s.host_time_ms;
  v_guest_ms := v_s.guest_time_ms;
  IF v_s.time_control_sec > 0 AND v_s.turn_started_at IS NOT NULL THEN
    v_elapsed_ms := greatest(0, floor(extract(epoch FROM (now() - v_s.turn_started_at)) * 1000)::integer);
    IF v_uid = v_s.host_id THEN
      v_host_ms := greatest(0, v_s.host_time_ms - v_elapsed_ms);
      IF v_host_ms = 0 AND v_winner IS NULL AND NOT v_draw THEN
        v_winner := v_s.guest_id;
        v_reason := 'timeout';
      END IF;
    ELSE
      v_guest_ms := greatest(0, v_s.guest_time_ms - v_elapsed_ms);
      IF v_guest_ms = 0 AND v_winner IS NULL AND NOT v_draw THEN
        v_winner := v_s.host_id;
        v_reason := 'timeout';
      END IF;
    END IF;
  END IF;

  v_move_no := v_s.move_count + 1;
  INSERT INTO public.game_moves (session_id, move_number, player_id, move_json)
  VALUES (p_session_id, v_move_no, v_uid, coalesce(p_move_json, '{}'::jsonb));

  IF v_winner IS NOT NULL OR v_draw THEN
    v_next_status := 'finished';
  END IF;

  UPDATE public.game_sessions
  SET board_state = coalesce(p_next_board, '{}'::jsonb),
      current_turn_user_id = CASE WHEN v_next_status = 'finished' THEN NULL ELSE coalesce(p_next_turn_user_id, CASE WHEN v_uid = v_s.host_id THEN v_s.guest_id ELSE v_s.host_id END) END,
      winner_id = v_winner,
      result_reason = v_reason,
      status = v_next_status,
      move_count = v_move_no,
      host_time_ms = v_host_ms,
      guest_time_ms = v_guest_ms,
      turn_started_at = CASE WHEN v_next_status = 'finished' THEN NULL ELSE now() END,
      draw_offered_by = NULL,
      updated_at = now()
  WHERE id = p_session_id
  RETURNING * INTO v_s;

  IF v_next_status = 'finished' THEN
    PERFORM private.record_game_result(v_s.game_type, v_s.host_id, v_s.guest_id, v_winner, v_draw);
  END IF;

  RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_s));
END;
$$;

REVOKE ALL ON FUNCTION public.submit_game_move(uuid, jsonb, jsonb, uuid, uuid, text, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.submit_game_move(uuid, jsonb, jsonb, uuid, uuid, text, boolean) TO authenticated;

CREATE OR REPLACE FUNCTION public.resign_game_session(p_session_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_s public.game_sessions%ROWTYPE;
  v_winner uuid;
BEGIN
  SELECT * INTO v_s FROM public.game_sessions WHERE id = p_session_id FOR UPDATE;
  IF NOT FOUND OR (v_s.host_id <> v_uid AND v_s.guest_id <> v_uid) THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Game not found.');
  END IF;
  IF v_s.status = 'waiting' THEN
    UPDATE public.game_sessions SET status = 'declined', updated_at = now() WHERE id = p_session_id RETURNING * INTO v_s;
    RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_s));
  END IF;
  IF v_s.status <> 'active' THEN
    RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_s));
  END IF;

  v_winner := CASE WHEN v_uid = v_s.host_id THEN v_s.guest_id ELSE v_s.host_id END;
  UPDATE public.game_sessions
  SET status = 'finished', winner_id = v_winner, result_reason = 'resign',
      current_turn_user_id = NULL, turn_started_at = NULL, updated_at = now()
  WHERE id = p_session_id
  RETURNING * INTO v_s;

  PERFORM private.record_game_result(v_s.game_type, v_s.host_id, v_s.guest_id, v_winner, false);
  RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_s));
END;
$$;

REVOKE ALL ON FUNCTION public.resign_game_session(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.resign_game_session(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.offer_or_respond_draw(p_session_id uuid, p_action text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_act text := lower(btrim(coalesce(p_action, '')));
  v_s public.game_sessions%ROWTYPE;
BEGIN
  SELECT * INTO v_s FROM public.game_sessions WHERE id = p_session_id FOR UPDATE;
  IF NOT FOUND OR v_s.status <> 'active' OR (v_s.host_id <> v_uid AND v_s.guest_id <> v_uid) THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Game not active.');
  END IF;

  IF v_act = 'offer' THEN
    UPDATE public.game_sessions SET draw_offered_by = v_uid, updated_at = now() WHERE id = p_session_id RETURNING * INTO v_s;
  ELSIF v_act = 'accept' AND v_s.draw_offered_by IS NOT NULL AND v_s.draw_offered_by <> v_uid THEN
    UPDATE public.game_sessions
    SET status = 'finished', winner_id = NULL, result_reason = 'draw',
        current_turn_user_id = NULL, turn_started_at = NULL, draw_offered_by = NULL, updated_at = now()
    WHERE id = p_session_id
    RETURNING * INTO v_s;
    PERFORM private.record_game_result(v_s.game_type, v_s.host_id, v_s.guest_id, NULL, true);
  ELSIF v_act = 'decline' THEN
    UPDATE public.game_sessions SET draw_offered_by = NULL, updated_at = now() WHERE id = p_session_id RETURNING * INTO v_s;
  END IF;

  RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_s));
END;
$$;

REVOKE ALL ON FUNCTION public.offer_or_respond_draw(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.offer_or_respond_draw(uuid, text) TO authenticated;

CREATE OR REPLACE FUNCTION public.list_my_games(p_limit integer DEFAULT 30)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $$
  WITH uid AS (SELECT (SELECT auth.uid()) AS id)
  SELECT coalesce(
    jsonb_agg(
      to_jsonb(gs) || jsonb_build_object(
        'host', (SELECT jsonb_build_object('id', p.id, 'handle', p.handle, 'display_name', p.display_name, 'avatar_url', p.avatar_url, 'campus', coalesce(p.campus, 'ALL'), 'account_tier', p.account_tier) FROM public.profiles p WHERE p.id = gs.host_id),
        'guest', (SELECT jsonb_build_object('id', p.id, 'handle', p.handle, 'display_name', p.display_name, 'avatar_url', p.avatar_url, 'campus', coalesce(p.campus, 'ALL'), 'account_tier', p.account_tier) FROM public.profiles p WHERE p.id = gs.guest_id)
      )
      ORDER BY gs.updated_at DESC
    ),
    '[]'::jsonb
  )
  FROM (
    SELECT * FROM public.game_sessions gs
    CROSS JOIN uid u
    WHERE gs.host_id = u.id OR gs.guest_id = u.id
    ORDER BY gs.updated_at DESC
    LIMIT greatest(1, least(50, coalesce(p_limit, 30)))
  ) gs;
$$;

REVOKE ALL ON FUNCTION public.list_my_games(integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.list_my_games(integer) TO authenticated;

CREATE OR REPLACE FUNCTION public.list_open_campus_games(p_game_type text DEFAULT NULL, p_campus text DEFAULT NULL)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $$
  SELECT coalesce(
    jsonb_agg(
      to_jsonb(gs) || jsonb_build_object(
        'host', (SELECT jsonb_build_object('id', p.id, 'handle', p.handle, 'display_name', p.display_name, 'avatar_url', p.avatar_url, 'campus', coalesce(p.campus, 'ALL'), 'account_tier', p.account_tier) FROM public.profiles p WHERE p.id = gs.host_id)
      )
      ORDER BY gs.created_at DESC
    ),
    '[]'::jsonb
  )
  FROM (
    SELECT * FROM public.game_sessions
    WHERE status = 'waiting'
      AND guest_id IS NULL
      AND (p_game_type IS NULL OR game_type = lower(p_game_type))
      AND (p_campus IS NULL OR upper(p_campus) = 'ALL' OR upper(campus) = upper(p_campus))
    ORDER BY created_at DESC
    LIMIT 30
  ) gs;
$$;

REVOKE ALL ON FUNCTION public.list_open_campus_games(text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.list_open_campus_games(text, text) TO authenticated;

CREATE OR REPLACE FUNCTION public.list_game_leaderboard(p_game_type text, p_campus text DEFAULT NULL, p_limit integer DEFAULT 25)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path TO ''
AS $$
  SELECT coalesce(
    jsonb_agg(
      jsonb_build_object(
        'user_id', p.id,
        'handle', p.handle,
        'display_name', p.display_name,
        'avatar_url', p.avatar_url,
        'campus', coalesce(p.campus, 'ALL'),
        'account_tier', p.account_tier,
        'wins', st.wins,
        'losses', st.losses,
        'draws', st.draws,
        'streak', st.streak,
        'best_streak', st.best_streak,
        'rating', st.rating
      )
      ORDER BY st.rating DESC, st.wins DESC
    ),
    '[]'::jsonb
  )
  FROM (
    SELECT * FROM public.game_player_stats
    WHERE game_type = lower(coalesce(p_game_type, 'chess'))
    ORDER BY rating DESC, wins DESC
    LIMIT greatest(1, least(50, coalesce(p_limit, 25)))
  ) st
  JOIN public.profiles p ON p.id = st.user_id
  WHERE (p_campus IS NULL OR upper(p_campus) = 'ALL' OR upper(coalesce(p.campus, 'ALL')) = upper(p_campus));
$$;

REVOKE ALL ON FUNCTION public.list_game_leaderboard(text, text, integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_game_leaderboard(text, text, integer) TO anon, authenticated;
