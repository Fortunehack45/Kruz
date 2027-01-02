-- v108: Fix user_reports_status_check for admin resolve flow + enable full-room game spectating & strict player seat lock

-- 1. Allow 'resolved' alongside existing statuses on public.user_reports
ALTER TABLE public.user_reports DROP CONSTRAINT IF EXISTS user_reports_status_check;
ALTER TABLE public.user_reports ADD CONSTRAINT user_reports_status_check
  CHECK (status IN ('open', 'reviewed', 'resolved', 'dismissed', 'actioned'));

-- 2. Allow authenticated users to read/spectate non-DM game rooms (even when full/active)
DROP POLICY IF EXISTS game_sessions_select ON public.game_sessions;
CREATE POLICY game_sessions_select ON public.game_sessions FOR SELECT TO authenticated
USING (
  host_id = (SELECT auth.uid())
  OR guest_id = (SELECT auth.uid())
  OR conversation_id IS NULL
  OR EXISTS (
    SELECT 1 FROM public.conversation_members cm
    WHERE cm.conversation_id = game_sessions.conversation_id
      AND cm.user_id = (SELECT auth.uid())
  )
);

-- 3. Strict player-seat lock on accept_game_session with spectator fallback info
CREATE OR REPLACE FUNCTION public.accept_game_session(p_session_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_s public.game_sessions%ROWTYPE;
  v_actor_name text;
  v_label text;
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
  IF (v_s.guest_id IS NOT NULL AND v_s.guest_id <> v_uid) OR v_s.status <> 'waiting' THEN
    RETURN jsonb_build_object(
      'ok', false,
      'full', true,
      'can_spectate', (v_s.conversation_id IS NULL),
      'error', 'Room is full — you can spectate live instead.',
      'session', CASE WHEN v_s.conversation_id IS NULL THEN to_jsonb(v_s) ELSE NULL END
    );
  END IF;

  UPDATE public.game_sessions
  SET guest_id = v_uid,
      status = 'active',
      current_turn_user_id = v_s.host_id,
      turn_started_at = now(),
      updated_at = now()
  WHERE id = p_session_id
  RETURNING * INTO v_s;

  SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name FROM public.profiles WHERE id = v_uid;
  v_label := private.game_type_label(v_s.game_type);
  PERFORM private.enqueue_kruz_notification(
    v_s.host_id,
    v_uid,
    'game',
    v_actor_name || ' joined your ' || v_label || ' match',
    'Game on — it is your turn to move!',
    'games',
    NULL,
    'kruz_social_v2',
    jsonb_build_object(
      'session_id', v_s.id,
      'game_session_id', v_s.id,
      'game_type', v_s.game_type,
      'game_event', 'accepted'
    )
  );

  RETURN jsonb_build_object('ok', true, 'session', to_jsonb(v_s));
END;
$function$;

REVOKE ALL ON FUNCTION public.accept_game_session(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.accept_game_session(uuid) TO authenticated;

-- 4. Update get_game_session_detail with DM privacy guard & is_full flag
CREATE OR REPLACE FUNCTION public.get_game_session_detail(p_session_id uuid)
RETURNS jsonb
LANGUAGE sql
STABLE SECURITY DEFINER
SET search_path TO ''
AS $function$
  SELECT to_jsonb(gs) || jsonb_build_object(
    'is_full', (gs.guest_id IS NOT NULL),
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
    AND (
      gs.conversation_id IS NULL
      OR gs.host_id = (SELECT auth.uid())
      OR gs.guest_id = (SELECT auth.uid())
      OR EXISTS (
        SELECT 1 FROM public.conversation_members cm
        WHERE cm.conversation_id = gs.conversation_id
          AND cm.user_id = (SELECT auth.uid())
      )
    )
  LIMIT 1;
$function$;

REVOKE ALL ON FUNCTION public.get_game_session_detail(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_game_session_detail(uuid) TO authenticated;

-- 5. List active full non-DM rooms for live spectating
CREATE OR REPLACE FUNCTION public.list_live_campus_games(
  p_game_type text DEFAULT NULL,
  p_campus text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE sql
STABLE SECURITY DEFINER
SET search_path TO ''
AS $function$
  SELECT coalesce(
    jsonb_agg(
      to_jsonb(gs) || jsonb_build_object(
        'is_full', true,
        'host', (
          SELECT jsonb_build_object(
            'id', p.id,
            'handle', p.handle,
            'display_name', p.display_name,
            'avatar_url', p.avatar_url,
            'avatar_shape', CASE WHEN lower(coalesce(p.account_tier, '')) LIKE 'org_%' AND lower(coalesce(p.avatar_shape, 'circle')) = 'square' THEN 'square' ELSE 'circle' END,
            'campus', coalesce(p.campus, 'ALL'),
            'account_tier', coalesce(p.account_tier, 'free')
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
            'campus', coalesce(p.campus, 'ALL'),
            'account_tier', coalesce(p.account_tier, 'free')
          )
          FROM public.profiles p
          WHERE p.id = gs.guest_id
        )
      )
      ORDER BY gs.updated_at DESC
    ),
    '[]'::jsonb
  )
  FROM (
    SELECT * FROM public.game_sessions
    WHERE status = 'active'
      AND guest_id IS NOT NULL
      AND conversation_id IS NULL
      AND (p_game_type IS NULL OR game_type = lower(p_game_type))
      AND (p_campus IS NULL OR upper(p_campus) = 'ALL' OR upper(campus) = upper(p_campus))
    ORDER BY updated_at DESC
    LIMIT 25
  ) gs;
$function$;

REVOKE ALL ON FUNCTION public.list_live_campus_games(text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.list_live_campus_games(text, text) TO authenticated;
