-- v106: Fix games leaderboard campus filter, add 'all' overall rankings, player enrichment,
-- deterministic row locking, and rematch game_moves/clock reset bugs.

CREATE INDEX IF NOT EXISTS idx_game_player_stats_type_rating
  ON public.game_player_stats (game_type, rating DESC, wins DESC);

-- 1. Deterministic lock ordering in private.record_game_result to avoid deadlocks.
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
AS $function$
DECLARE
  v_hr integer := 1200;
  v_gr integer := 1200;
  v_first uuid;
  v_second uuid;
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

  v_first := least(p_host_id, p_guest_id);
  v_second := greatest(p_host_id, p_guest_id);

  PERFORM 1 FROM public.game_player_stats
    WHERE user_id = v_first AND game_type = p_game_type FOR UPDATE;
  PERFORM 1 FROM public.game_player_stats
    WHERE user_id = v_second AND game_type = p_game_type FOR UPDATE;

  SELECT rating INTO v_hr FROM public.game_player_stats
    WHERE user_id = p_host_id AND game_type = p_game_type;
  SELECT rating INTO v_gr FROM public.game_player_stats
    WHERE user_id = p_guest_id AND game_type = p_game_type;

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
$function$;

-- 2. Fix restart_game_session: delete old game_moves and reset clocks cleanly.
CREATE OR REPLACE FUNCTION public.restart_game_session(
  p_session_id uuid,
  p_initial_board jsonb
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_row public.game_sessions%ROWTYPE;
  v_reset_ms integer;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required');
  END IF;

  SELECT * INTO v_row
  FROM public.game_sessions
  WHERE id = p_session_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Game session not found');
  END IF;

  IF v_uid <> v_row.host_id AND v_uid IS DISTINCT FROM v_row.guest_id THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Not a player in this game');
  END IF;

  IF v_row.guest_id IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Waiting for an opponent to join');
  END IF;

  DELETE FROM public.game_moves WHERE session_id = p_session_id;

  v_reset_ms := CASE WHEN coalesce(v_row.time_control_sec, 0) > 0 THEN v_row.time_control_sec * 1000 ELSE 0 END;

  UPDATE public.game_sessions
  SET board_state = coalesce(p_initial_board, '{}'::jsonb),
      status = 'active',
      current_turn_user_id = v_row.host_id,
      winner_id = NULL,
      result_reason = NULL,
      draw_offered_by = NULL,
      move_count = 0,
      host_time_ms = v_reset_ms,
      guest_time_ms = v_reset_ms,
      turn_started_at = now(),
      updated_at = now()
  WHERE id = p_session_id
  RETURNING * INTO v_row;

  RETURN jsonb_build_object('ok', true, 'session', public.get_game_session_detail(v_row.id));
END;
$function$;

-- 3. Harden submit_game_move with guest guard and ON CONFLICT safety.
CREATE OR REPLACE FUNCTION public.submit_game_move(
  p_session_id uuid,
  p_move_json jsonb,
  p_next_board jsonb,
  p_next_turn_user_id uuid DEFAULT NULL::uuid,
  p_winner_id uuid DEFAULT NULL::uuid,
  p_result_reason text DEFAULT NULL::text,
  p_is_draw boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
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
  IF v_s.guest_id IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Waiting for opponent to join.');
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
  VALUES (p_session_id, v_move_no, v_uid, coalesce(p_move_json, '{}'::jsonb))
  ON CONFLICT (session_id, move_number)
  DO UPDATE SET player_id = EXCLUDED.player_id, move_json = EXCLUDED.move_json;

  IF v_winner IS NOT NULL OR v_draw THEN
    v_next_status := 'finished';
  END IF;

  UPDATE public.game_sessions
  SET board_state = coalesce(p_next_board, '{}'::jsonb),
      current_turn_user_id = CASE
        WHEN v_next_status = 'finished' THEN NULL
        ELSE coalesce(p_next_turn_user_id, CASE WHEN v_uid = v_s.host_id THEN v_s.guest_id ELSE v_s.host_id END)
      END,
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
$function$;

-- 4. Enriched game session detail with host & guest profiles and per-game ELO ratings.
CREATE OR REPLACE FUNCTION public.get_game_session_detail(p_session_id uuid)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
  SELECT to_jsonb(gs) || jsonb_build_object(
    'host', (
      SELECT jsonb_build_object(
        'id', p.id,
        'handle', p.handle,
        'display_name', p.display_name,
        'avatar_url', p.avatar_url,
        'avatar_shape', CASE WHEN lower(coalesce(p.account_tier, '')) LIKE 'org_%' AND lower(coalesce(p.avatar_shape, 'circle')) = 'square' THEN 'square' ELSE 'circle' END,
        'account_tier', coalesce(p.account_tier, 'free'),
        'campus', coalesce(p.campus, 'ALL'),
        'rating', coalesce((SELECT s.rating FROM public.game_player_stats s WHERE s.user_id = p.id AND s.game_type = gs.game_type), 1200)
      )
      FROM public.profiles p
      WHERE p.id = gs.host_id
    ),
    'guest', (
      SELECT jsonb_build_object(
        'id', p.id,
        'handle', p.handle,
        'display_name', p.display_name,
        'avatar_url', p.avatar_url,
        'avatar_shape', CASE WHEN lower(coalesce(p.account_tier, '')) LIKE 'org_%' AND lower(coalesce(p.avatar_shape, 'circle')) = 'square' THEN 'square' ELSE 'circle' END,
        'account_tier', coalesce(p.account_tier, 'free'),
        'campus', coalesce(p.campus, 'ALL'),
        'rating', coalesce((SELECT s.rating FROM public.game_player_stats s WHERE s.user_id = p.id AND s.game_type = gs.game_type), 1200)
      )
      FROM public.profiles p
      WHERE p.id = gs.guest_id
    )
  )
  FROM public.game_sessions gs
  WHERE gs.id = p_session_id
  LIMIT 1;
$function$;

-- 5. Upgraded leaderboard: campus filter BEFORE limit, supports 'all' overall rankings, rich player badges & ranks.
CREATE OR REPLACE FUNCTION public.list_game_leaderboard(
  p_game_type text DEFAULT 'all',
  p_campus text DEFAULT NULL::text,
  p_limit integer DEFAULT 25
)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
  WITH params AS (
    SELECT
      lower(btrim(coalesce(p_game_type, 'all'))) AS game_type,
      CASE
        WHEN p_campus IS NULL OR btrim(p_campus) = '' OR upper(btrim(p_campus)) = 'ALL' THEN NULL
        ELSE upper(btrim(p_campus))
      END AS campus_filter,
      greatest(1, least(100, coalesce(p_limit, 25))) AS lim,
      (SELECT auth.uid()) AS uid
  ),
  aggregated AS (
    SELECT
      st.user_id,
      CASE
        WHEN pr.game_type = 'all' THEN round(avg(st.rating))::integer
        ELSE max(st.rating)::integer
      END AS rating,
      sum(st.wins)::integer AS wins,
      sum(st.losses)::integer AS losses,
      sum(st.draws)::integer AS draws,
      max(st.streak)::integer AS streak,
      max(st.best_streak)::integer AS best_streak
    FROM public.game_player_stats st
    CROSS JOIN params pr
    WHERE (pr.game_type = 'all' OR st.game_type = pr.game_type)
    GROUP BY st.user_id, pr.game_type
    HAVING sum(st.wins + st.losses + st.draws) > 0
  ),
  filtered AS (
    SELECT
      row_number() OVER (ORDER BY a.rating DESC, a.wins DESC, a.draws DESC, a.losses ASC, a.user_id ASC)::integer AS rank,
      p.id AS user_id,
      p.handle,
      p.display_name,
      p.avatar_url,
      CASE
        WHEN lower(coalesce(p.account_tier, '')) LIKE 'org_%' AND lower(coalesce(p.avatar_shape, 'circle')) = 'square'
          THEN 'square'
        ELSE 'circle'
      END AS avatar_shape,
      coalesce(nullif(upper(btrim(p.campus)), ''), 'ALL') AS campus,
      coalesce(p.account_tier, 'free') AS account_tier,
      p.affiliated_org,
      p.affiliated_org_avatar_url,
      a.wins,
      a.losses,
      a.draws,
      (a.wins + a.losses + a.draws)::integer AS games_played,
      round(100.0 * a.wins / greatest(1, a.wins + a.losses + a.draws))::integer AS win_rate,
      a.streak,
      a.best_streak,
      a.rating,
      (pr.uid IS NOT NULL AND p.id = pr.uid) AS is_me
    FROM aggregated a
    JOIN public.profiles p ON p.id = a.user_id
    CROSS JOIN params pr
    WHERE (pr.campus_filter IS NULL OR upper(coalesce(p.campus, 'ALL')) = pr.campus_filter)
    ORDER BY a.rating DESC, a.wins DESC, a.draws DESC, a.losses ASC, a.user_id ASC
    LIMIT (SELECT lim FROM params)
  )
  SELECT coalesce(
    jsonb_agg(
      jsonb_build_object(
        'rank', f.rank,
        'user_id', f.user_id,
        'handle', f.handle,
        'display_name', f.display_name,
        'avatar_url', f.avatar_url,
        'avatar_shape', f.avatar_shape,
        'campus', f.campus,
        'account_tier', f.account_tier,
        'affiliated_org', f.affiliated_org,
        'affiliated_org_avatar_url', f.affiliated_org_avatar_url,
        'wins', f.wins,
        'losses', f.losses,
        'draws', f.draws,
        'games_played', f.games_played,
        'win_rate', f.win_rate,
        'streak', f.streak,
        'best_streak', f.best_streak,
        'rating', f.rating,
        'is_me', f.is_me
      )
      ORDER BY f.rank ASC
    ),
    '[]'::jsonb
  )
  FROM filtered f;
$function$;

-- 6. Personal arena stats RPC (overall + per-game + global & campus rank).
CREATE OR REPLACE FUNCTION public.get_my_game_stats()
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
  WITH me AS (
    SELECT (SELECT auth.uid()) AS uid
  ),
  my_profile AS (
    SELECT p.id, coalesce(nullif(upper(btrim(p.campus)), ''), 'ALL') AS campus
    FROM public.profiles p
    JOIN me ON me.uid = p.id
  ),
  overall_all AS (
    SELECT
      st.user_id,
      coalesce(nullif(upper(btrim(p.campus)), ''), 'ALL') AS campus,
      round(avg(st.rating))::integer AS rating,
      sum(st.wins)::integer AS wins,
      sum(st.losses)::integer AS losses,
      sum(st.draws)::integer AS draws,
      max(st.streak)::integer AS streak,
      max(st.best_streak)::integer AS best_streak
    FROM public.game_player_stats st
    JOIN public.profiles p ON p.id = st.user_id
    GROUP BY st.user_id, p.campus
    HAVING sum(st.wins + st.losses + st.draws) > 0
  ),
  global_ranked AS (
    SELECT
      oa.*,
      row_number() OVER (ORDER BY oa.rating DESC, oa.wins DESC, oa.draws DESC, oa.losses ASC, oa.user_id ASC)::integer AS global_rank
    FROM overall_all oa
  ),
  campus_ranked AS (
    SELECT
      oa.user_id,
      row_number() OVER (ORDER BY oa.rating DESC, oa.wins DESC, oa.draws DESC, oa.losses ASC, oa.user_id ASC)::integer AS campus_rank
    FROM overall_all oa
    JOIN my_profile mp ON oa.campus = mp.campus
  ),
  my_overall AS (
    SELECT
      gr.rating,
      gr.wins,
      gr.losses,
      gr.draws,
      (gr.wins + gr.losses + gr.draws)::integer AS games_played,
      round(100.0 * gr.wins / greatest(1, gr.wins + gr.losses + gr.draws))::integer AS win_rate,
      gr.streak,
      gr.best_streak,
      gr.global_rank,
      cr.campus_rank
    FROM global_ranked gr
    JOIN me ON me.uid = gr.user_id
    LEFT JOIN campus_ranked cr ON cr.user_id = gr.user_id
  ),
  by_game_obj AS (
    SELECT coalesce(
      jsonb_object_agg(
        st.game_type,
        jsonb_build_object(
          'rating', st.rating,
          'wins', st.wins,
          'losses', st.losses,
          'draws', st.draws,
          'games_played', (st.wins + st.losses + st.draws),
          'win_rate', round(100.0 * st.wins / greatest(1, st.wins + st.losses + st.draws))::integer,
          'streak', st.streak,
          'best_streak', st.best_streak
        )
      ),
      '{}'::jsonb
    ) AS data
    FROM public.game_player_stats st
    JOIN me ON me.uid = st.user_id
  )
  SELECT jsonb_build_object(
    'ok', (SELECT uid IS NOT NULL FROM me),
    'overall', coalesce(
      (SELECT to_jsonb(mo) FROM my_overall mo),
      jsonb_build_object(
        'rating', 1200,
        'wins', 0,
        'losses', 0,
        'draws', 0,
        'games_played', 0,
        'win_rate', 0,
        'streak', 0,
        'best_streak', 0,
        'global_rank', NULL,
        'campus_rank', NULL
      )
    ),
    'by_game', (SELECT data FROM by_game_obj)
  );
$function$;

GRANT EXECUTE ON FUNCTION public.list_game_leaderboard(text, text, integer) TO authenticated, anon;
GRANT EXECUTE ON FUNCTION public.get_my_game_stats() TO authenticated;
GRANT EXECUTE ON FUNCTION public.get_game_session_detail(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.restart_game_session(uuid, jsonb) TO authenticated;
GRANT EXECUTE ON FUNCTION public.submit_game_move(uuid, jsonb, jsonb, uuid, uuid, text, boolean) TO authenticated;
