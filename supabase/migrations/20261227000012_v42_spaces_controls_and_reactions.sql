-- v42: Live Spaces moderation controls, real-time chat, raised hands, and floating emoji reactions

CREATE TABLE IF NOT EXISTS public.space_messages (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  space_id uuid NOT NULL REFERENCES public.audio_spaces(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  body text NOT NULL CHECK (char_length(btrim(body)) BETWEEN 1 AND 300),
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_space_messages_space_created
  ON public.space_messages (space_id, created_at DESC);

ALTER TABLE public.space_messages ENABLE ROW LEVEL SECURITY;
GRANT SELECT ON public.space_messages TO anon, authenticated;
GRANT INSERT, DELETE ON public.space_messages TO authenticated;

DROP POLICY IF EXISTS space_messages_select_all ON public.space_messages;
CREATE POLICY space_messages_select_all ON public.space_messages
  FOR SELECT TO anon, authenticated
  USING (true);

DROP POLICY IF EXISTS space_messages_insert_own ON public.space_messages;
CREATE POLICY space_messages_insert_own ON public.space_messages
  FOR INSERT TO authenticated
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS space_messages_delete_own ON public.space_messages;
CREATE POLICY space_messages_delete_own ON public.space_messages
  FOR DELETE TO authenticated
  USING ((SELECT auth.uid()) = user_id);

CREATE TABLE IF NOT EXISTS public.space_reactions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  space_id uuid NOT NULL REFERENCES public.audio_spaces(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  emoji text NOT NULL CHECK (emoji IN ('🔥', '😂', '👏', '💯', '❤️', '🙌', '😮')),
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_space_reactions_space_created
  ON public.space_reactions (space_id, created_at DESC);

ALTER TABLE public.space_reactions ENABLE ROW LEVEL SECURITY;
GRANT SELECT ON public.space_reactions TO anon, authenticated;
GRANT INSERT ON public.space_reactions TO authenticated;

DROP POLICY IF EXISTS space_reactions_select_all ON public.space_reactions;
CREATE POLICY space_reactions_select_all ON public.space_reactions
  FOR SELECT TO anon, authenticated
  USING (true);

DROP POLICY IF EXISTS space_reactions_insert_own ON public.space_reactions;
CREATE POLICY space_reactions_insert_own ON public.space_reactions
  FOR INSERT TO authenticated
  WITH CHECK ((SELECT auth.uid()) = user_id);

-- Complete live Space room state: participants (real profiles & frames), chat, recent reactions
CREATE OR REPLACE FUNCTION public.get_space_room_state(p_space_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_space public.audio_spaces%rowtype;
  v_participants jsonb := '[]'::jsonb;
  v_messages jsonb := '[]'::jsonb;
  v_reactions jsonb := '[]'::jsonb;
  v_listeners integer := 0;
BEGIN
  IF p_space_id IS NULL THEN
    RETURN jsonb_build_object(
      'ok', false,
      'participants', '[]'::jsonb,
      'messages', '[]'::jsonb,
      'reactions', '[]'::jsonb
    );
  END IF;

  SELECT * INTO v_space FROM public.audio_spaces WHERE id = p_space_id;
  IF NOT FOUND THEN
    RETURN jsonb_build_object(
      'ok', false,
      'participants', '[]'::jsonb,
      'messages', '[]'::jsonb,
      'reactions', '[]'::jsonb
    );
  END IF;

  -- Ensure host always has an active participant row while Space is live
  IF v_space.status = 'live' AND v_space.host_id IS NOT NULL THEN
    INSERT INTO public.space_participants (space_id, user_id, role, is_muted, hand_raised, joined_at, left_at)
    VALUES (p_space_id, v_space.host_id, 'host', false, false, coalesce(v_space.started_at, now()), NULL)
    ON CONFLICT (space_id, user_id) DO NOTHING;
  END IF;

  SELECT coalesce(jsonb_agg(row_json ORDER BY role_rank ASC, joined_at ASC), '[]'::jsonb), count(*)::integer
  INTO v_participants, v_listeners
  FROM (
    SELECT
      jsonb_build_object(
        'user_id', sp.user_id,
        'name', coalesce(nullif(btrim(pr.display_name), ''), pr.handle, 'User'),
        'handle', coalesce(pr.handle, 'user'),
        'avatar_url', pr.avatar_url,
        'account_tier', coalesce(pr.account_tier, 'free'),
        'avatar_shape', coalesce(pr.avatar_shape, 'circle'),
        'affiliated_org', pr.affiliated_org,
        'affiliated_org_avatar_url', pr.affiliated_org_avatar_url,
        'role', CASE WHEN sp.user_id = v_space.host_id THEN 'host' ELSE sp.role END,
        'is_muted', sp.is_muted,
        'hand_raised', sp.hand_raised,
        'speaking', (sp.role IN ('host', 'cohost', 'speaker') OR sp.user_id = v_space.host_id) AND NOT sp.is_muted
      ) AS row_json,
      CASE
        WHEN sp.user_id = v_space.host_id THEN 0
        WHEN sp.role = 'cohost' THEN 1
        WHEN sp.role = 'speaker' THEN 2
        WHEN sp.hand_raised THEN 3
        ELSE 4
      END AS role_rank,
      sp.joined_at
    FROM public.space_participants sp
    JOIN public.profiles pr ON pr.id = sp.user_id
    WHERE sp.space_id = p_space_id AND sp.left_at IS NULL
  ) p;

  SELECT coalesce(jsonb_agg(row_json ORDER BY created_at ASC), '[]'::jsonb)
  INTO v_messages
  FROM (
    SELECT
      jsonb_build_object(
        'id', sm.id,
        'user_id', sm.user_id,
        'name', coalesce(nullif(btrim(pr.display_name), ''), pr.handle, 'User'),
        'handle', coalesce(pr.handle, 'user'),
        'avatar_url', pr.avatar_url,
        'account_tier', coalesce(pr.account_tier, 'free'),
        'avatar_shape', coalesce(pr.avatar_shape, 'circle'),
        'body', sm.body,
        'created_at', sm.created_at
      ) AS row_json,
      sm.created_at
    FROM public.space_messages sm
    JOIN public.profiles pr ON pr.id = sm.user_id
    WHERE sm.space_id = p_space_id
    ORDER BY sm.created_at DESC
    LIMIT 60
  ) m;

  SELECT coalesce(jsonb_agg(row_json ORDER BY created_at ASC), '[]'::jsonb)
  INTO v_reactions
  FROM (
    SELECT
      jsonb_build_object(
        'id', sr.id,
        'user_id', sr.user_id,
        'emoji', sr.emoji,
        'created_at', sr.created_at
      ) AS row_json,
      sr.created_at
    FROM public.space_reactions sr
    WHERE sr.space_id = p_space_id
      AND sr.created_at > now() - interval '20 seconds'
    ORDER BY sr.created_at DESC
    LIMIT 40
  ) r;

  RETURN jsonb_build_object(
    'ok', true,
    'status', v_space.status,
    'host_id', v_space.host_id,
    'listeners_count', GREATEST(v_listeners, CASE WHEN v_space.status = 'live' THEN 1 ELSE 0 END),
    'participants', v_participants,
    'messages', v_messages,
    'reactions', v_reactions
  );
END;
$$;

-- Self mute/unmute (for host/cohost/speaker) or host/cohost force-mute a speaker
CREATE OR REPLACE FUNCTION public.set_space_mute(
  p_space_id uuid,
  p_muted boolean,
  p_target_user_id uuid DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_space public.audio_spaces%rowtype;
  v_target uuid;
  v_actor_role text;
  v_target_role text;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_space FROM public.audio_spaces WHERE id = p_space_id;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Space not found';
  END IF;

  v_target := coalesce(p_target_user_id, v_uid);

  IF v_target = v_uid THEN
    UPDATE public.space_participants
    SET is_muted = coalesce(p_muted, true),
        left_at = NULL
    WHERE space_id = p_space_id AND user_id = v_uid;

    IF NOT FOUND AND v_space.host_id = v_uid THEN
      INSERT INTO public.space_participants (space_id, user_id, role, is_muted, hand_raised, joined_at, left_at)
      VALUES (p_space_id, v_uid, 'host', coalesce(p_muted, true), false, now(), NULL);
    END IF;
  ELSE
    SELECT CASE WHEN v_space.host_id = v_uid THEN 'host' ELSE role END
    INTO v_actor_role
    FROM public.space_participants
    WHERE space_id = p_space_id AND user_id = v_uid AND left_at IS NULL;

    IF coalesce(v_actor_role, 'listener') NOT IN ('host', 'cohost') THEN
      RAISE EXCEPTION 'Only host or co-host can mute other speakers';
    END IF;

    SELECT role INTO v_target_role
    FROM public.space_participants
    WHERE space_id = p_space_id AND user_id = v_target AND left_at IS NULL;

    IF v_target = v_space.host_id THEN
      RAISE EXCEPTION 'Cannot mute the host';
    END IF;

    -- Hosts/co-hosts can only force-mute (not remotely unmute someone's mic)
    UPDATE public.space_participants
    SET is_muted = true
    WHERE space_id = p_space_id AND user_id = v_target;
  END IF;

  RETURN jsonb_build_object('ok', true, 'space_id', p_space_id, 'user_id', v_target, 'is_muted', CASE WHEN v_target <> v_uid THEN true ELSE coalesce(p_muted, true) END);
END;
$$;

-- Raise / lower hand to request speaking opportunity
CREATE OR REPLACE FUNCTION public.toggle_space_hand(
  p_space_id uuid,
  p_raised boolean
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_space public.audio_spaces%rowtype;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_space FROM public.audio_spaces WHERE id = p_space_id;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Space not found';
  END IF;

  INSERT INTO public.space_participants (space_id, user_id, role, is_muted, hand_raised, joined_at, left_at)
  VALUES (
    p_space_id,
    v_uid,
    CASE WHEN v_space.host_id = v_uid THEN 'host' ELSE 'listener' END,
    true,
    coalesce(p_raised, false),
    now(),
    NULL
  )
  ON CONFLICT (space_id, user_id) DO UPDATE
    SET hand_raised = coalesce(p_raised, false),
        left_at = NULL;

  RETURN jsonb_build_object('ok', true, 'space_id', p_space_id, 'hand_raised', coalesce(p_raised, false));
END;
$$;

-- Host & Co-host moderation: approve/invite speaker, move to listener, mute, mute_all, decline_hand, make_cohost, remove
CREATE OR REPLACE FUNCTION public.moderate_space_participant(
  p_space_id uuid,
  p_target_user_id uuid,
  p_action text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_space public.audio_spaces%rowtype;
  v_actor_role text;
  v_count integer;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_space FROM public.audio_spaces WHERE id = p_space_id;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Space not found';
  END IF;

  SELECT CASE WHEN v_space.host_id = v_uid THEN 'host' ELSE role END
  INTO v_actor_role
  FROM public.space_participants
  WHERE space_id = p_space_id AND user_id = v_uid AND left_at IS NULL;

  IF v_actor_role IS NULL AND v_space.host_id = v_uid THEN
    v_actor_role := 'host';
  END IF;

  IF coalesce(v_actor_role, 'listener') NOT IN ('host', 'cohost') THEN
    RAISE EXCEPTION 'Only host or co-host can manage speakers';
  END IF;

  IF p_action = 'mute_all' THEN
    UPDATE public.space_participants
    SET is_muted = true
    WHERE space_id = p_space_id
      AND left_at IS NULL
      AND user_id <> v_space.host_id
      AND role IN ('cohost', 'speaker');
    RETURN jsonb_build_object('ok', true, 'action', 'mute_all');
  END IF;

  IF p_target_user_id IS NULL THEN
    RAISE EXCEPTION 'Target participant required';
  END IF;

  IF p_target_user_id = v_space.host_id AND p_action IN ('remove', 'move_to_listener', 'mute') THEN
    RAISE EXCEPTION 'Cannot moderate the host';
  END IF;

  CASE p_action
    WHEN 'approve_speaker', 'invite_speaker' THEN
      UPDATE public.space_participants
      SET role = CASE WHEN role = 'cohost' THEN 'cohost' ELSE 'speaker' END,
          hand_raised = false,
          is_muted = true,
          left_at = NULL
      WHERE space_id = p_space_id AND user_id = p_target_user_id;
    WHEN 'move_to_listener' THEN
      UPDATE public.space_participants
      SET role = 'listener',
          hand_raised = false,
          is_muted = true
      WHERE space_id = p_space_id AND user_id = p_target_user_id;
    WHEN 'decline_hand' THEN
      UPDATE public.space_participants
      SET hand_raised = false
      WHERE space_id = p_space_id AND user_id = p_target_user_id;
    WHEN 'mute' THEN
      UPDATE public.space_participants
      SET is_muted = true
      WHERE space_id = p_space_id AND user_id = p_target_user_id;
    WHEN 'make_cohost' THEN
      IF v_actor_role <> 'host' THEN
        RAISE EXCEPTION 'Only the host can promote co-hosts';
      END IF;
      UPDATE public.space_participants
      SET role = 'cohost',
          hand_raised = false,
          left_at = NULL
      WHERE space_id = p_space_id AND user_id = p_target_user_id;
    WHEN 'remove' THEN
      UPDATE public.space_participants
      SET left_at = now(),
          hand_raised = false,
          is_muted = true
      WHERE space_id = p_space_id AND user_id = p_target_user_id;
      SELECT count(*)::integer INTO v_count
      FROM public.space_participants
      WHERE space_id = p_space_id AND left_at IS NULL;
      UPDATE public.audio_spaces
      SET listeners_count = GREATEST(v_count, 1)
      WHERE id = p_space_id;
    ELSE
      RAISE EXCEPTION 'Unsupported action: %', p_action;
  END CASE;

  RETURN jsonb_build_object('ok', true, 'action', p_action, 'user_id', p_target_user_id);
END;
$$;

CREATE OR REPLACE FUNCTION public.send_space_message(p_space_id uuid, p_body text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean text := left(btrim(coalesce(p_body, '')), 300);
  v_row public.space_messages%rowtype;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  IF char_length(v_clean) < 1 THEN
    RAISE EXCEPTION 'Message cannot be empty';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM public.audio_spaces WHERE id = p_space_id) THEN
    RAISE EXCEPTION 'Space not found';
  END IF;

  INSERT INTO public.space_messages (space_id, user_id, body)
  VALUES (p_space_id, v_uid, v_clean)
  RETURNING * INTO v_row;

  RETURN jsonb_build_object('ok', true, 'id', v_row.id, 'body', v_row.body, 'created_at', v_row.created_at);
END;
$$;

CREATE OR REPLACE FUNCTION public.send_space_reaction(p_space_id uuid, p_emoji text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_row public.space_reactions%rowtype;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  IF p_emoji NOT IN ('🔥', '😂', '👏', '💯', '❤️', '🙌', '😮') THEN
    RAISE EXCEPTION 'Unsupported reaction emoji';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM public.audio_spaces WHERE id = p_space_id) THEN
    RAISE EXCEPTION 'Space not found';
  END IF;

  INSERT INTO public.space_reactions (space_id, user_id, emoji)
  VALUES (p_space_id, v_uid, p_emoji)
  RETURNING * INTO v_row;

  RETURN jsonb_build_object('ok', true, 'id', v_row.id, 'emoji', v_row.emoji, 'user_id', v_uid, 'created_at', v_row.created_at);
END;
$$;

REVOKE ALL ON FUNCTION public.get_space_room_state(uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.set_space_mute(uuid, boolean, uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.toggle_space_hand(uuid, boolean) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.moderate_space_participant(uuid, uuid, text) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.send_space_message(uuid, text) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.send_space_reaction(uuid, text) FROM PUBLIC, anon;

GRANT EXECUTE ON FUNCTION public.get_space_room_state(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.set_space_mute(uuid, boolean, uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.toggle_space_hand(uuid, boolean) TO authenticated;
GRANT EXECUTE ON FUNCTION public.moderate_space_participant(uuid, uuid, text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.send_space_message(uuid, text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.send_space_reaction(uuid, text) TO authenticated;
