-- v61: Vibe Match E2E (R5), Calls E2E + Silent Dismiss Push (R5), and All 8 Transaction Push Notifications (R6)
-- Strictly additive migration (never modifies v58..v60).

-- ============================================================================
-- 1. Vibe Match E2E Schema, RLS, Realtime & Atomic Pairing RPCs (R5)
-- ============================================================================

ALTER TABLE public.vibe_queue
  ADD COLUMN IF NOT EXISTS user_id uuid REFERENCES public.profiles(id) ON DELETE CASCADE,
  ADD COLUMN IF NOT EXISTS mode text NOT NULL DEFAULT 'video',
  ADD COLUMN IF NOT EXISTS campus text NOT NULL DEFAULT 'ALL',
  ADD COLUMN IF NOT EXISTS topic text NOT NULL DEFAULT 'Any',
  ADD COLUMN IF NOT EXISTS verified_only boolean NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS updated_at timestamptz NOT NULL DEFAULT now(),
  ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();

-- Deduplicate any legacy duplicate queue rows per user before enforcing unique user_id
DELETE FROM public.vibe_queue q
USING public.vibe_queue q2
WHERE q.user_id = q2.user_id
  AND (
    q.updated_at < q2.updated_at
    OR (q.updated_at = q2.updated_at AND q.ctid < q2.ctid)
  );

CREATE UNIQUE INDEX IF NOT EXISTS idx_vibe_queue_user_unique
  ON public.vibe_queue (user_id);

CREATE INDEX IF NOT EXISTS idx_vibe_queue_match_lookup
  ON public.vibe_queue (mode, updated_at DESC);

ALTER TABLE public.vibe_queue ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS vibe_queue_select_own ON public.vibe_queue;
CREATE POLICY vibe_queue_select_own
  ON public.vibe_queue FOR SELECT
  TO authenticated
  USING (user_id = (SELECT auth.uid()));

ALTER TABLE public.vibe_sessions
  ADD COLUMN IF NOT EXISTS user_a uuid REFERENCES public.profiles(id) ON DELETE CASCADE,
  ADD COLUMN IF NOT EXISTS user_b uuid REFERENCES public.profiles(id) ON DELETE CASCADE,
  ADD COLUMN IF NOT EXISTS mode text NOT NULL DEFAULT 'video',
  ADD COLUMN IF NOT EXISTS campus text NOT NULL DEFAULT 'ALL',
  ADD COLUMN IF NOT EXISTS topic text NOT NULL DEFAULT 'Any',
  ADD COLUMN IF NOT EXISTS room_key text,
  ADD COLUMN IF NOT EXISTS status text NOT NULL DEFAULT 'active',
  ADD COLUMN IF NOT EXISTS ended_at timestamptz,
  ADD COLUMN IF NOT EXISTS end_reason text,
  ADD COLUMN IF NOT EXISTS ended_by uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();

DO $$
DECLARE r record;
BEGIN
  FOR r IN
    SELECT conname
      FROM pg_constraint
     WHERE conrelid = 'public.vibe_sessions'::regclass
       AND contype = 'c'
       AND pg_get_constraintdef(oid) ~* '\mstatus\M'
  LOOP
    EXECUTE format('ALTER TABLE public.vibe_sessions DROP CONSTRAINT IF EXISTS %I', r.conname);
  END LOOP;
END $$;

ALTER TABLE public.vibe_sessions
  ADD CONSTRAINT vibe_sessions_status_check
  CHECK (status IN ('active', 'ended', 'skipped', 'reported'));

UPDATE public.vibe_sessions
   SET room_key = 'vibe:' || replace(id::text, '-', '')
 WHERE room_key IS NULL OR btrim(room_key) = '';

CREATE INDEX IF NOT EXISTS idx_vibe_sessions_user_a_status
  ON public.vibe_sessions (user_a, status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_vibe_sessions_user_b_status
  ON public.vibe_sessions (user_b, status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_vibe_sessions_room_key
  ON public.vibe_sessions (room_key)
  WHERE room_key IS NOT NULL;

ALTER TABLE public.vibe_sessions ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS vibe_sessions_select_participant ON public.vibe_sessions;
CREATE POLICY vibe_sessions_select_participant
  ON public.vibe_sessions FOR SELECT
  TO authenticated
  USING (
    user_a = (SELECT auth.uid())
    OR user_b = (SELECT auth.uid())
  );

GRANT SELECT ON public.vibe_sessions TO authenticated;

CREATE TABLE IF NOT EXISTS public.vibe_messages (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  session_id uuid NOT NULL REFERENCES public.vibe_sessions(id) ON DELETE CASCADE,
  sender_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  body text NOT NULL CHECK (char_length(btrim(body)) BETWEEN 1 AND 400),
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_vibe_messages_session_created
  ON public.vibe_messages (session_id, created_at ASC);

ALTER TABLE public.vibe_messages ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS vibe_messages_select_participant ON public.vibe_messages;
CREATE POLICY vibe_messages_select_participant
  ON public.vibe_messages FOR SELECT
  TO authenticated
  USING (
    EXISTS (
      SELECT 1
        FROM public.vibe_sessions s
       WHERE s.id = vibe_messages.session_id
         AND (s.user_a = (SELECT auth.uid()) OR s.user_b = (SELECT auth.uid()))
    )
  );

DROP POLICY IF EXISTS vibe_messages_insert_participant ON public.vibe_messages;
CREATE POLICY vibe_messages_insert_participant
  ON public.vibe_messages FOR INSERT
  TO authenticated
  WITH CHECK (
    sender_id = (SELECT auth.uid())
    AND EXISTS (
      SELECT 1
        FROM public.vibe_sessions s
       WHERE s.id = vibe_messages.session_id
         AND s.status = 'active'
         AND (s.user_a = (SELECT auth.uid()) OR s.user_b = (SELECT auth.uid()))
    )
  );

GRANT SELECT, INSERT ON public.vibe_messages TO authenticated;

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_publication WHERE pubname = 'supabase_realtime') THEN
    IF NOT EXISTS (
      SELECT 1 FROM pg_publication_tables
       WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'vibe_sessions'
    ) THEN
      ALTER PUBLICATION supabase_realtime ADD TABLE public.vibe_sessions;
    END IF;
    IF NOT EXISTS (
      SELECT 1 FROM pg_publication_tables
       WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'vibe_messages'
    ) THEN
      ALTER PUBLICATION supabase_realtime ADD TABLE public.vibe_messages;
    END IF;
  END IF;
END $$;

-- Drop legacy 3-arg overload to prevent PostgREST PGRST203 ambiguity
DROP FUNCTION IF EXISTS public.join_vibe_queue(text, text, text);
DROP FUNCTION IF EXISTS public.join_vibe_queue(text, text, text, boolean);

CREATE OR REPLACE FUNCTION public.join_vibe_queue(
  p_mode text,
  p_campus text DEFAULT 'ALL',
  p_topic text DEFAULT 'Any',
  p_verified_only boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_me public.profiles%rowtype;
  v_mode text := CASE WHEN lower(btrim(coalesce(p_mode, 'video'))) = 'voice' THEN 'voice' ELSE 'video' END;
  v_raw_campus text := btrim(coalesce(p_campus, 'ALL'));
  v_campus text;
  v_topic text := coalesce(nullif(btrim(coalesce(p_topic, '')), ''), 'Any');
  v_verified_only boolean := coalesce(p_verified_only, false);
  v_cand record;
  v_session_id uuid;
  v_room_key text;
  v_peer_json jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  v_campus := CASE
    WHEN v_raw_campus = '' OR lower(v_raw_campus) IN ('all', 'all regions') THEN 'ALL'
    ELSE v_raw_campus
  END;

  SELECT * INTO v_me FROM public.profiles WHERE id = v_uid;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Profile not found';
  END IF;
  IF coalesce(v_me.is_banned, false) THEN
    RAISE EXCEPTION 'Account is not eligible for VibeMatch';
  END IF;

  -- Enforce 60-second queue TTL and remove caller's own prior queue row
  DELETE FROM public.vibe_queue
   WHERE updated_at <= now() - interval '60 seconds'
      OR user_id = v_uid;

  -- Atomically find & lock a compatible waiting peer (skip locked rows to prevent double-pairing)
  SELECT
    q.user_id,
    pr.display_name,
    pr.handle,
    pr.avatar_url,
    pr.campus AS peer_campus,
    pr.department,
    pr.academic_level,
    pr.account_tier,
    pr.affiliated_org,
    pr.affiliated_org_avatar_url
    INTO v_cand
    FROM public.vibe_queue q
    JOIN public.profiles pr ON pr.id = q.user_id
   WHERE q.user_id <> v_uid
     AND q.updated_at > now() - interval '60 seconds'
     AND q.mode = v_mode
     AND coalesce(pr.is_banned, false) = false
     AND (upper(v_campus) = 'ALL' OR upper(q.campus) = 'ALL' OR upper(q.campus) = upper(v_campus))
     AND (lower(v_topic) = 'any' OR lower(q.topic) = 'any' OR lower(q.topic) = lower(v_topic))
     AND (NOT v_verified_only OR coalesce(pr.account_tier, 'free') <> 'free')
     AND (NOT coalesce(q.verified_only, false) OR coalesce(v_me.account_tier, 'free') <> 'free')
     AND NOT EXISTS (
       SELECT 1
         FROM public.user_blocks ub
        WHERE (ub.blocker_id = v_uid AND ub.blocked_id = q.user_id)
           OR (ub.blocker_id = q.user_id AND ub.blocked_id = v_uid)
     )
   ORDER BY
     (upper(q.campus) = upper(v_campus)) DESC,
     (lower(q.topic) = lower(v_topic)) DESC,
     q.updated_at ASC
   FOR UPDATE OF q SKIP LOCKED
   LIMIT 1;

  IF FOUND THEN
    DELETE FROM public.vibe_queue WHERE user_id IN (v_uid, v_cand.user_id);

    v_session_id := gen_random_uuid();
    v_room_key := 'vibe:' || replace(v_session_id::text, '-', '');

    INSERT INTO public.vibe_sessions (
      id, user_a, user_b, mode, campus, topic, room_key, status, created_at
    )
    VALUES (
      v_session_id, v_cand.user_id, v_uid, v_mode, v_campus, v_topic, v_room_key, 'active', now()
    );

    v_peer_json := jsonb_build_object(
      'id', v_cand.user_id,
      'display_name', coalesce(nullif(v_cand.display_name, ''), v_cand.handle, 'Kruz User'),
      'handle', coalesce(v_cand.handle, 'kruz_user'),
      'avatar_url', v_cand.avatar_url,
      'campus', coalesce(v_cand.peer_campus, 'ALL'),
      'department', v_cand.department,
      'academic_level', v_cand.academic_level,
      'account_tier', coalesce(v_cand.account_tier, 'free'),
      'affiliated_org', v_cand.affiliated_org,
      'affiliated_org_avatar_url', v_cand.affiliated_org_avatar_url
    );

    RETURN jsonb_build_object(
      'ok', true,
      'matched', true,
      'session_id', v_session_id,
      'room_key', v_room_key,
      'mode', v_mode,
      'campus', v_campus,
      'topic', v_topic,
      'peer', v_peer_json
    );
  END IF;

  INSERT INTO public.vibe_queue (user_id, mode, campus, topic, verified_only, updated_at, created_at)
  VALUES (v_uid, v_mode, v_campus, v_topic, v_verified_only, now(), now())
  ON CONFLICT (user_id) DO UPDATE SET
    mode = EXCLUDED.mode,
    campus = EXCLUDED.campus,
    topic = EXCLUDED.topic,
    verified_only = EXCLUDED.verified_only,
    updated_at = now();

  RETURN jsonb_build_object(
    'ok', true,
    'matched', false,
    'queued', true,
    'mode', v_mode,
    'campus', v_campus,
    'topic', v_topic
  );
END;
$$;

REVOKE ALL ON FUNCTION public.join_vibe_queue(text, text, text, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.join_vibe_queue(text, text, text, boolean) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.heartbeat_vibe_queue()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  UPDATE public.vibe_queue
     SET updated_at = now()
   WHERE user_id = v_uid;

  RETURN jsonb_build_object('ok', true, 'active', FOUND);
END;
$$;

REVOKE ALL ON FUNCTION public.heartbeat_vibe_queue() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.heartbeat_vibe_queue() TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.leave_vibe_queue()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  DELETE FROM public.vibe_queue
   WHERE user_id = v_uid;

  RETURN jsonb_build_object('ok', true);
END;
$$;

REVOKE ALL ON FUNCTION public.leave_vibe_queue() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.leave_vibe_queue() TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.get_vibe_session_details(p_session_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_sess public.vibe_sessions%rowtype;
  v_peer_id uuid;
  v_peer public.profiles%rowtype;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_sess
    FROM public.vibe_sessions
   WHERE id = p_session_id
     AND (user_a = v_uid OR user_b = v_uid);
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Vibe session not found';
  END IF;

  v_peer_id := CASE WHEN v_sess.user_a = v_uid THEN v_sess.user_b ELSE v_sess.user_a END;
  SELECT * INTO v_peer FROM public.profiles WHERE id = v_peer_id;

  RETURN jsonb_build_object(
    'ok', true,
    'session_id', v_sess.id,
    'room_key', coalesce(v_sess.room_key, 'vibe:' || replace(v_sess.id::text, '-', '')),
    'mode', v_sess.mode,
    'campus', v_sess.campus,
    'topic', v_sess.topic,
    'status', v_sess.status,
    'peer', jsonb_build_object(
      'id', v_peer.id,
      'display_name', coalesce(nullif(v_peer.display_name, ''), v_peer.handle, 'Kruz User'),
      'handle', coalesce(v_peer.handle, 'kruz_user'),
      'avatar_url', v_peer.avatar_url,
      'campus', coalesce(v_peer.campus, 'ALL'),
      'department', v_peer.department,
      'academic_level', v_peer.academic_level,
      'account_tier', coalesce(v_peer.account_tier, 'free'),
      'affiliated_org', v_peer.affiliated_org,
      'affiliated_org_avatar_url', v_peer.affiliated_org_avatar_url
    )
  );
END;
$$;

REVOKE ALL ON FUNCTION public.get_vibe_session_details(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_vibe_session_details(uuid) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.end_vibe_session(
  p_session_id uuid,
  p_reason text DEFAULT 'ended'
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_sess public.vibe_sessions%rowtype;
  v_clean_reason text := left(lower(btrim(coalesce(p_reason, 'ended'))), 64);
  v_status text;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_sess
    FROM public.vibe_sessions
   WHERE id = p_session_id
     AND (user_a = v_uid OR user_b = v_uid)
   FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Vibe session not found';
  END IF;

  v_status := CASE
    WHEN v_clean_reason IN ('next', 'skipped') THEN 'skipped'
    WHEN v_clean_reason = 'reported' THEN 'reported'
    ELSE 'ended'
  END;

  IF v_sess.status = 'active' THEN
    UPDATE public.vibe_sessions
       SET status = v_status,
           ended_at = now(),
           end_reason = coalesce(nullif(v_clean_reason, ''), 'ended'),
           ended_by = v_uid
     WHERE id = p_session_id
     RETURNING * INTO v_sess;
  END IF;

  DELETE FROM public.vibe_queue WHERE user_id = v_uid;

  RETURN jsonb_build_object(
    'ok', true,
    'session_id', v_sess.id,
    'status', v_sess.status,
    'end_reason', v_sess.end_reason
  );
END;
$$;

REVOKE ALL ON FUNCTION public.end_vibe_session(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.end_vibe_session(uuid, text) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.send_vibe_message(
  p_session_id uuid,
  p_body text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean text := left(btrim(coalesce(p_body, '')), 400);
  v_sess public.vibe_sessions%rowtype;
  v_msg public.vibe_messages%rowtype;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  IF v_clean = '' THEN
    RAISE EXCEPTION 'Message cannot be empty';
  END IF;

  SELECT * INTO v_sess
    FROM public.vibe_sessions
   WHERE id = p_session_id
     AND (user_a = v_uid OR user_b = v_uid);

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Vibe session not found';
  END IF;
  IF v_sess.status <> 'active' THEN
    RAISE EXCEPTION 'This VibeMatch session has ended';
  END IF;

  INSERT INTO public.vibe_messages (session_id, sender_id, body)
  VALUES (p_session_id, v_uid, v_clean)
  RETURNING * INTO v_msg;

  RETURN jsonb_build_object(
    'ok', true,
    'message', to_jsonb(v_msg)
  );
END;
$$;

REVOKE ALL ON FUNCTION public.send_vibe_message(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.send_vibe_message(uuid, text) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.report_vibe_session(
  p_session_id uuid,
  p_reason text DEFAULT 'inappropriate'
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_sess public.vibe_sessions%rowtype;
  v_peer_id uuid;
  v_clean_reason text := left(coalesce(nullif(btrim(p_reason), ''), 'inappropriate'), 120);
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_sess
    FROM public.vibe_sessions
   WHERE id = p_session_id
     AND (user_a = v_uid OR user_b = v_uid)
   FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Vibe session not found';
  END IF;

  v_peer_id := CASE WHEN v_sess.user_a = v_uid THEN v_sess.user_b ELSE v_sess.user_a END;

  UPDATE public.vibe_sessions
     SET status = 'reported',
         ended_at = coalesce(ended_at, now()),
         end_reason = v_clean_reason,
         ended_by = coalesce(ended_by, v_uid)
   WHERE id = p_session_id;

  DELETE FROM public.vibe_queue WHERE user_id = v_uid;

  BEGIN
    INSERT INTO public.user_reports (reporter_id, target_user_id, reason, status)
    VALUES (v_uid, v_peer_id, 'vibematch: ' || v_clean_reason, 'open');
  EXCEPTION
    WHEN undefined_column THEN
      BEGIN
        INSERT INTO public.user_reports (reporter_id, target_user_id, status)
        VALUES (v_uid, v_peer_id, 'open');
      EXCEPTION WHEN OTHERS THEN
        NULL;
      END;
    WHEN OTHERS THEN
      NULL;
  END;

  RETURN jsonb_build_object(
    'ok', true,
    'reported', true,
    'session_id', p_session_id
  );
END;
$$;

REVOKE ALL ON FUNCTION public.report_vibe_session(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.report_vibe_session(uuid, text) TO authenticated, service_role;

-- ============================================================================
-- 2. Calls E2E: Constraints, start_scheduled_call & respond_to_call + Silent Dismiss (R5)
-- ============================================================================

DO $$
DECLARE r record;
BEGIN
  FOR r IN
    SELECT conname
      FROM pg_constraint
     WHERE conrelid = 'public.calls'::regclass
       AND contype = 'c'
       AND (
         pg_get_constraintdef(oid) ~* '\mstatus\M'
         OR pg_get_constraintdef(oid) ~* '\mmode\M'
       )
  LOOP
    EXECUTE format('ALTER TABLE public.calls DROP CONSTRAINT IF EXISTS %I', r.conname);
  END LOOP;
END $$;

ALTER TABLE public.calls
  ADD CONSTRAINT calls_status_check
  CHECK (status IN ('ringing', 'active', 'scheduled', 'ended', 'declined', 'missed'));

ALTER TABLE public.calls
  ADD CONSTRAINT calls_mode_check
  CHECK (mode IN ('direct', 'group', 'multi', 'scheduled'));

DO $$
DECLARE r record;
BEGIN
  FOR r IN
    SELECT conname
      FROM pg_constraint
     WHERE conrelid = 'public.call_participants'::regclass
       AND contype = 'c'
       AND pg_get_constraintdef(oid) ~* '\mstatus\M'
  LOOP
    EXECUTE format('ALTER TABLE public.call_participants DROP CONSTRAINT IF EXISTS %I', r.conname);
  END LOOP;
END $$;

ALTER TABLE public.call_participants
  ADD CONSTRAINT call_participants_status_check
  CHECK (status IN ('invited', 'ringing', 'joined', 'declined', 'left', 'ended', 'missed'));

CREATE OR REPLACE FUNCTION private.enqueue_call_dismiss_push(
  p_user_id uuid,
  p_call_id uuid,
  p_status text,
  p_call_type text DEFAULT 'voice',
  p_call_mode text DEFAULT 'direct'
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
BEGIN
  IF p_user_id IS NULL OR p_call_id IS NULL THEN
    RETURN;
  END IF;

  INSERT INTO public.push_outbox (user_id, kind, title, body, channel, data_json)
  VALUES (
    p_user_id,
    'call',
    '',
    '',
    'kruz_calls_v2',
    jsonb_build_object(
      'kind', 'call',
      'call_id', p_call_id,
      'status', p_status,
      'silent', 'true',
      'call_type', coalesce(nullif(p_call_type, ''), 'voice'),
      'call_mode', coalesce(nullif(p_call_mode, ''), 'direct')
    )
  );
END;
$$;

REVOKE ALL ON FUNCTION private.enqueue_call_dismiss_push(uuid, uuid, text, text, text) FROM PUBLIC, anon, authenticated;

CREATE OR REPLACE FUNCTION public.start_scheduled_call(p_call_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_call public.calls%rowtype;
  v_host_name text;
  v_host_handle text;
  v_host_avatar_url text;
  v_conv_kind text;
  v_conv_title text;
  v_conv_avatar_url text;
  v_group_id uuid := NULL;
  v_group_name text := NULL;
  v_group_avatar_url text := NULL;
  v_participant_count int := 1;
  v_call_mode text;
  v_participant_avatars jsonb;
  v_inv record;
  v_extra jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_call FROM public.calls WHERE id = p_call_id FOR UPDATE;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Call not found';
  END IF;
  IF v_call.host_id <> v_uid THEN
    RAISE EXCEPTION 'Only the call host can start a scheduled call';
  END IF;
  IF v_call.status IN ('ended', 'declined', 'missed') THEN
    RAISE EXCEPTION 'This call has already ended';
  END IF;

  IF v_call.status = 'scheduled' THEN
    UPDATE public.calls
       SET status = 'ringing',
           started_at = now()
     WHERE id = p_call_id
     RETURNING * INTO v_call;
  END IF;

  INSERT INTO public.call_participants (call_id, user_id, role, status, joined_at)
  VALUES (p_call_id, v_uid, 'host', 'joined', now())
  ON CONFLICT (call_id, user_id) DO UPDATE SET
    status = 'joined',
    joined_at = coalesce(public.call_participants.joined_at, now());

  UPDATE public.call_participants
     SET status = 'ringing'
   WHERE call_id = p_call_id
     AND user_id <> v_uid
     AND status IN ('invited', 'missed');

  SELECT coalesce(nullif(display_name, ''), handle, 'Kruz User'), coalesce(handle, ''), nullif(avatar_url, '')
    INTO v_host_name, v_host_handle, v_host_avatar_url
    FROM public.profiles
   WHERE id = v_uid;

  IF v_call.conversation_id IS NOT NULL THEN
    SELECT kind, nullif(btrim(title), ''), nullif(avatar_url, '')
      INTO v_conv_kind, v_conv_title, v_conv_avatar_url
      FROM public.conversations
     WHERE id = v_call.conversation_id;

    IF v_conv_kind = 'group' THEN
      v_group_id := v_call.conversation_id;
      v_group_name := coalesce(v_conv_title, nullif(btrim(v_call.title), ''), 'Group Call');
      v_group_avatar_url := v_conv_avatar_url;
    END IF;
  END IF;

  SELECT count(*)::int INTO v_participant_count
    FROM public.call_participants
   WHERE call_id = p_call_id;

  v_call_mode := CASE
    WHEN v_group_id IS NOT NULL THEN 'group'
    WHEN v_participant_count > 2 THEN 'multi'
    ELSE 'direct'
  END;

  FOR v_inv IN
    SELECT user_id
      FROM public.call_participants
     WHERE call_id = p_call_id
       AND user_id <> v_uid
       AND status = 'ringing'
  LOOP
    SELECT coalesce(jsonb_agg(item), '[]'::jsonb)
      INTO v_participant_avatars
      FROM (
        SELECT jsonb_strip_nulls(jsonb_build_object(
          'user_id', pr.id,
          'name', coalesce(nullif(pr.display_name, ''), pr.handle, 'Kruz User'),
          'handle', nullif(pr.handle, ''),
          'avatar_url', nullif(pr.avatar_url, '')
        )) AS item
        FROM public.call_participants cp
        JOIN public.profiles pr ON pr.id = cp.user_id
        WHERE cp.call_id = p_call_id
          AND cp.user_id <> v_inv.user_id
        ORDER BY (cp.user_id = v_uid) DESC, (cp.role = 'host') DESC, cp.created_at ASC
        LIMIT 2
      ) top_two;

    v_extra := jsonb_strip_nulls(jsonb_build_object(
      'call_id', p_call_id,
      'call_type', v_call.call_type,
      'call_mode', v_call_mode,
      'invite_code', v_call.invite_code,
      'scheduled', false,
      'conversation_id', v_call.conversation_id,
      'caller_id', v_uid,
      'caller_name', v_host_name,
      'caller_handle', nullif(v_host_handle, ''),
      'caller_avatar_url', v_host_avatar_url,
      'group_id', v_group_id,
      'group_name', v_group_name,
      'group_avatar_url', v_group_avatar_url,
      'participant_count', v_participant_count,
      'participant_avatars', v_participant_avatars
    ));

    PERFORM private.enqueue_kruz_notification(
      v_inv.user_id,
      v_uid,
      'call',
      CASE
        WHEN v_group_name IS NOT NULL THEN 'Incoming ' || v_call.call_type || ' call in ' || v_group_name
        ELSE 'Incoming ' || v_call.call_type || ' call from ' || v_host_name
      END,
      coalesce(nullif(btrim(v_call.title), ''), v_group_name, 'Tap to join call · Code ' || v_call.invite_code),
      'calls',
      NULL,
      'kruz_calls',
      v_extra
    );
  END LOOP;

  RETURN jsonb_build_object(
    'ok', true,
    'id', v_call.id,
    'call_id', v_call.id,
    'status', v_call.status,
    'call_type', v_call.call_type,
    'mode', v_call.mode,
    'call_mode', v_call_mode,
    'invite_code', v_call.invite_code
  );
END;
$$;

REVOKE ALL ON FUNCTION public.start_scheduled_call(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.start_scheduled_call(uuid) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.respond_to_call(
  p_call_id uuid,
  p_action text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_action text := lower(btrim(coalesce(p_action, '')));
  v_call public.calls%rowtype;
  v_is_member boolean := false;
  v_remaining_ringing int := 0;
  v_remaining_joined int := 0;
  v_rec record;
  v_next_status text;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  IF v_action NOT IN ('join', 'accept', 'decline', 'reject', 'leave', 'end', 'cancel', 'start') THEN
    RAISE EXCEPTION 'Invalid call action';
  END IF;

  SELECT * INTO v_call FROM public.calls WHERE id = p_call_id FOR UPDATE;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Call not found';
  END IF;

  IF v_action = 'start' THEN
    RETURN public.start_scheduled_call(p_call_id);
  END IF;

  SELECT EXISTS (
    SELECT 1 FROM public.call_participants cp
     WHERE cp.call_id = p_call_id AND cp.user_id = v_uid
  ) OR v_call.host_id = v_uid INTO v_is_member;

  IF NOT v_is_member AND v_action IN ('join', 'accept') AND v_call.conversation_id IS NOT NULL THEN
    SELECT EXISTS (
      SELECT 1 FROM public.conversation_members cm
       WHERE cm.conversation_id = v_call.conversation_id AND cm.user_id = v_uid
    ) INTO v_is_member;
  END IF;

  IF NOT v_is_member THEN
    RAISE EXCEPTION 'Not a participant in this call';
  END IF;

  IF v_action IN ('join', 'accept') THEN
    IF v_call.status IN ('ended', 'declined', 'missed') THEN
      RAISE EXCEPTION 'This call has already ended';
    END IF;

    INSERT INTO public.call_participants (call_id, user_id, role, status, joined_at)
    VALUES (
      p_call_id,
      v_uid,
      CASE WHEN v_call.host_id = v_uid THEN 'host' ELSE 'participant' END,
      'joined',
      now()
    )
    ON CONFLICT (call_id, user_id) DO UPDATE SET
      status = 'joined',
      joined_at = coalesce(public.call_participants.joined_at, now());

    IF v_call.status IN ('ringing', 'scheduled') THEN
      UPDATE public.calls
         SET status = 'active',
             started_at = coalesce(started_at, now())
       WHERE id = p_call_id
       RETURNING * INTO v_call;
    END IF;

    RETURN jsonb_build_object(
      'ok', true,
      'call_id', p_call_id,
      'status', v_call.status,
      'my_status', 'joined'
    );
  END IF;

  IF v_action IN ('decline', 'reject') THEN
    UPDATE public.call_participants
       SET status = 'declined'
     WHERE call_id = p_call_id
       AND user_id = v_uid;

    -- Always dismiss incoming call notification on the declining user's devices
    PERFORM private.enqueue_call_dismiss_push(v_uid, p_call_id, 'declined', v_call.call_type, v_call.mode);

    SELECT count(*)::int INTO v_remaining_ringing
      FROM public.call_participants
     WHERE call_id = p_call_id
       AND user_id <> v_call.host_id
       AND user_id <> v_uid
       AND status IN ('ringing', 'invited', 'joined');

    IF v_remaining_ringing = 0 AND v_call.status IN ('ringing', 'scheduled') THEN
      UPDATE public.calls
         SET status = 'declined',
             ended_at = coalesce(ended_at, now())
       WHERE id = p_call_id
       RETURNING * INTO v_call;

      UPDATE public.call_participants
         SET status = 'ended'
       WHERE call_id = p_call_id
         AND user_id = v_call.host_id
         AND status = 'joined';

      FOR v_rec IN
        SELECT user_id FROM public.call_participants
         WHERE call_id = p_call_id AND user_id <> v_uid
      LOOP
        PERFORM private.enqueue_call_dismiss_push(v_rec.user_id, p_call_id, 'declined', v_call.call_type, v_call.mode);
      END LOOP;
    END IF;

    RETURN jsonb_build_object(
      'ok', true,
      'call_id', p_call_id,
      'status', v_call.status,
      'my_status', 'declined'
    );
  END IF;

  IF v_action = 'leave' THEN
    UPDATE public.call_participants
       SET status = 'left'
     WHERE call_id = p_call_id
       AND user_id = v_uid;

    SELECT count(*)::int INTO v_remaining_joined
      FROM public.call_participants
     WHERE call_id = p_call_id
       AND status = 'joined';

    SELECT count(*)::int INTO v_remaining_ringing
      FROM public.call_participants
     WHERE call_id = p_call_id
       AND status IN ('ringing', 'invited');

    IF v_remaining_joined = 0 OR (v_call.mode = 'direct' AND v_remaining_joined <= 1 AND v_remaining_ringing = 0) THEN
      v_next_status := 'ended';
      UPDATE public.calls
         SET status = v_next_status,
             ended_at = coalesce(ended_at, now())
       WHERE id = p_call_id
       RETURNING * INTO v_call;

      UPDATE public.call_participants
         SET status = CASE
           WHEN status IN ('ringing', 'invited') THEN 'missed'
           WHEN status = 'joined' THEN 'left'
           ELSE status
         END
       WHERE call_id = p_call_id;

      FOR v_rec IN
        SELECT user_id FROM public.call_participants WHERE call_id = p_call_id
      LOOP
        PERFORM private.enqueue_call_dismiss_push(v_rec.user_id, p_call_id, 'ended', v_call.call_type, v_call.mode);
      END LOOP;
    END IF;

    RETURN jsonb_build_object(
      'ok', true,
      'call_id', p_call_id,
      'status', v_call.status,
      'my_status', 'left'
    );
  END IF;

  -- v_action IN ('end', 'cancel')
  IF v_call.host_id = v_uid OR v_call.mode = 'direct' THEN
    UPDATE public.calls
       SET status = 'ended',
           ended_at = coalesce(ended_at, now())
     WHERE id = p_call_id
     RETURNING * INTO v_call;

    UPDATE public.call_participants
       SET status = CASE
         WHEN status IN ('ringing', 'invited') THEN 'missed'
         WHEN status = 'joined' THEN 'left'
         ELSE status
       END
     WHERE call_id = p_call_id;

    FOR v_rec IN
      SELECT user_id FROM public.call_participants WHERE call_id = p_call_id
    LOOP
      PERFORM private.enqueue_call_dismiss_push(v_rec.user_id, p_call_id, 'ended', v_call.call_type, v_call.mode);
    END LOOP;

    RETURN jsonb_build_object(
      'ok', true,
      'call_id', p_call_id,
      'status', 'ended',
      'my_status', 'left'
    );
  END IF;

  -- Non-host ending in a group/multi call leaves for themselves
  UPDATE public.call_participants
     SET status = 'left'
   WHERE call_id = p_call_id
     AND user_id = v_uid;

  SELECT count(*)::int INTO v_remaining_joined
    FROM public.call_participants
   WHERE call_id = p_call_id
     AND status = 'joined';

  IF v_remaining_joined = 0 THEN
    UPDATE public.calls
       SET status = 'ended',
           ended_at = coalesce(ended_at, now())
     WHERE id = p_call_id
     RETURNING * INTO v_call;

    UPDATE public.call_participants
       SET status = CASE
         WHEN status IN ('ringing', 'invited') THEN 'missed'
         ELSE status
       END
     WHERE call_id = p_call_id;

    FOR v_rec IN
      SELECT user_id FROM public.call_participants WHERE call_id = p_call_id
    LOOP
      PERFORM private.enqueue_call_dismiss_push(v_rec.user_id, p_call_id, 'ended', v_call.call_type, v_call.mode);
    END LOOP;
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'call_id', p_call_id,
    'status', v_call.status,
    'my_status', 'left'
  );
END;
$$;

REVOKE ALL ON FUNCTION public.respond_to_call(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.respond_to_call(uuid, text) TO authenticated, service_role;

-- ============================================================================
-- 3. Transaction Push Notifications (R6): Drop Overlapping v57 Triggers,
--    Expand Preference Routing & Kind Constraints, Wire All 8 Flows
-- ============================================================================

DROP TRIGGER IF EXISTS trg_wallet_p2p_transfers_notify ON public.wallet_p2p_transfers;
DROP TRIGGER IF EXISTS trg_creator_earnings_notify_tip ON public.creator_earnings_ledger;
DROP TRIGGER IF EXISTS trg_creator_subscriptions_notify ON public.creator_subscriptions;
DROP TRIGGER IF EXISTS trg_market_trades_notify ON public.market_trades;

DO $$
DECLARE
  r record;
  v_had_kind_check boolean := false;
BEGIN
  FOR r IN
    SELECT conname
      FROM pg_constraint
     WHERE conrelid = 'public.notifications'::regclass
       AND contype = 'c'
       AND pg_get_constraintdef(oid) ~* '\mkind\M'
  LOOP
    v_had_kind_check := true;
    EXECUTE format('ALTER TABLE public.notifications DROP CONSTRAINT IF EXISTS %I', r.conname);
  END LOOP;

  IF v_had_kind_check THEN
    ALTER TABLE public.notifications
      ADD CONSTRAINT notifications_kind_check
      CHECK (kind IN (
        'post', 'suggested_post', 'suggested', 'community_post', 'profile_visit',
        'mention', 'reply', 'comment', 'comment_reply',
        'like', 'repost', 'quote', 'story_like', 'comment_like',
        'follow', 'message', 'message_reaction', 'pinned_message', 'group_join',
        'vibe', 'call', 'live', 'space', 'campus', 'community_join',
        'tip', 'transfer', 'subscribe', 'withdrawal', 'market_trade', 'kz_reward',
        'verification', 'affiliate', 'account', 'system', 'broadcast'
      ));
  END IF;
END $$;

-- Update private.enqueue_kruz_notification so withdrawal & kz_reward route to wallet_monetization
CREATE OR REPLACE FUNCTION private.enqueue_kruz_notification(
  p_user_id uuid,
  p_actor_id uuid,
  p_kind text,
  p_title text,
  p_body text,
  p_target_tab text DEFAULT 'pulse'::text,
  p_target_post_id uuid DEFAULT NULL::uuid,
  p_channel text DEFAULT 'kruz_social'::text,
  p_extra jsonb DEFAULT '{}'::jsonb
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_prefs jsonb;
  v_np public.notification_preferences%ROWTYPE;
  v_has_np boolean := false;
  v_kind text := lower(coalesce(p_kind, ''));
  v_pref_key text;
  v_pref_allowed boolean := true;
  v_push_enabled boolean := true;
  v_conv_id uuid;
  v_comm_slug text;
  v_comm_name text;
  v_comm_icon_url text;
  v_post_kind text;
  v_actor_name text;
  v_actor_handle text;
  v_actor_avatar_url text;
  v_actor_is_square boolean := false;
  v_comment_id uuid;
  v_notif_id uuid;
  v_extra jsonb := coalesce(p_extra, '{}'::jsonb);
  v_base jsonb;
  v_out_channel text;
BEGIN
  IF p_user_id IS NULL THEN RETURN; END IF;
  IF p_actor_id IS NOT NULL AND p_actor_id = p_user_id THEN RETURN; END IF;

  SELECT coalesce(notification_preferences, '{}'::jsonb)
    INTO v_prefs
    FROM public.profiles
   WHERE id = p_user_id;

  v_prefs := coalesce(v_prefs, '{}'::jsonb);

  SELECT *
    INTO v_np
    FROM public.notification_preferences
   WHERE user_id = p_user_id;
  v_has_np := FOUND;

  v_pref_key := CASE v_kind
    WHEN 'post' THEN 'posts'
    WHEN 'suggested_post' THEN 'suggested_posts'
    WHEN 'suggested' THEN 'suggested_posts'
    WHEN 'community_post' THEN 'community_posts'
    WHEN 'profile_visit' THEN 'profile_visits'
    WHEN 'mention' THEN 'mentions_replies'
    WHEN 'reply' THEN 'mentions_replies'
    WHEN 'comment' THEN 'mentions_replies'
    WHEN 'comment_reply' THEN 'mentions_replies'
    WHEN 'like' THEN 'likes_reposts'
    WHEN 'repost' THEN 'likes_reposts'
    WHEN 'quote' THEN 'likes_reposts'
    WHEN 'story_like' THEN 'likes_reposts'
    WHEN 'comment_like' THEN 'likes_reposts'
    WHEN 'follow' THEN 'new_followers'
    WHEN 'message' THEN 'direct_messages'
    WHEN 'message_reaction' THEN 'direct_messages'
    WHEN 'pinned_message' THEN 'direct_messages'
    WHEN 'group_join' THEN 'direct_messages'
    WHEN 'vibe' THEN 'vibe_calls'
    WHEN 'call' THEN 'vibe_calls'
    WHEN 'live' THEN 'live_spaces'
    WHEN 'space' THEN 'live_spaces'
    WHEN 'campus' THEN 'campus_highlights'
    WHEN 'community_join' THEN 'campus_highlights'
    WHEN 'tip' THEN 'wallet_monetization'
    WHEN 'transfer' THEN 'wallet_monetization'
    WHEN 'subscribe' THEN 'wallet_monetization'
    WHEN 'withdrawal' THEN 'wallet_monetization'
    WHEN 'market_trade' THEN 'wallet_monetization'
    WHEN 'kz_reward' THEN 'wallet_monetization'
    WHEN 'verification' THEN 'account_alerts'
    WHEN 'affiliate' THEN 'account_alerts'
    WHEN 'account' THEN 'account_alerts'
    ELSE NULL
  END;

  IF v_pref_key IS NOT NULL THEN
    IF v_pref_key = 'posts' THEN
      IF v_prefs ? 'posts' THEN
        v_pref_allowed := coalesce((v_prefs ->> 'posts')::boolean, true);
      ELSE
        v_pref_allowed := coalesce((v_prefs ->> 'campus_highlights')::boolean, true);
      END IF;
    ELSIF v_pref_key = 'community_posts' THEN
      IF v_prefs ? 'community_posts' THEN
        v_pref_allowed := coalesce((v_prefs ->> 'community_posts')::boolean, true);
      ELSE
        v_pref_allowed := coalesce((v_prefs ->> 'campus_highlights')::boolean, true);
      END IF;
    ELSE
      v_pref_allowed := coalesce((v_prefs ->> v_pref_key)::boolean, true);
    END IF;

    IF NOT v_pref_allowed THEN
      RETURN;
    END IF;
  END IF;

  IF v_has_np THEN
    IF v_kind = 'post' AND coalesce(v_np.posts, true) = false THEN RETURN;
    ELSIF v_kind IN ('suggested_post', 'suggested') AND (coalesce(v_np.suggested_posts, true) = false OR coalesce(v_np.suggested, true) = false) THEN RETURN;
    ELSIF v_kind = 'community_post' AND coalesce(v_np.community_posts, true) = false THEN RETURN;
    ELSIF v_kind = 'profile_visit' AND coalesce(v_np.profile_visits, true) = false THEN RETURN;
    ELSIF v_kind IN ('mention', 'reply', 'comment', 'comment_reply') AND (
      coalesce(v_np.mentions_replies, true) = false
      OR (v_kind IN ('reply', 'comment_reply') AND coalesce(v_np.replies, true) = false)
      OR (v_kind = 'comment' AND coalesce(v_np.comments, true) = false)
    ) THEN RETURN;
    ELSIF v_kind IN ('like', 'repost', 'quote', 'story_like', 'comment_like') AND (
      coalesce(v_np.likes_reposts, true) = false
      OR (v_kind IN ('like', 'story_like', 'comment_like') AND coalesce(v_np.likes, true) = false)
      OR (v_kind = 'repost' AND coalesce(v_np.reposts, true) = false)
      OR (v_kind = 'quote' AND coalesce(v_np.quotes, true) = false)
    ) THEN RETURN;
    ELSIF v_kind = 'follow' AND coalesce(v_np.new_followers, true) = false THEN RETURN;
    ELSIF v_kind IN ('message', 'message_reaction', 'pinned_message', 'group_join') AND (
      coalesce(v_np.direct_messages, true) = false OR coalesce(v_np.messages, true) = false
    ) THEN RETURN;
    ELSIF v_kind IN ('vibe', 'call') AND (
      coalesce(v_np.vibe_calls, true) = false OR coalesce(v_np.calls, true) = false
    ) THEN RETURN;
    ELSIF v_kind IN ('live', 'space') AND (
      coalesce(v_np.live_spaces, true) = false OR coalesce(v_np.live, true) = false
    ) THEN RETURN;
    ELSIF v_kind IN ('campus', 'community_join') AND coalesce(v_np.campus_highlights, true) = false THEN RETURN;
    ELSIF v_kind IN ('tip', 'transfer', 'subscribe', 'withdrawal', 'market_trade', 'kz_reward') AND coalesce(v_np.wallet_monetization, true) = false THEN RETURN;
    ELSIF v_kind IN ('verification', 'affiliate', 'account') AND (
      coalesce(v_np.account_alerts, true) = false
      OR (v_kind = 'verification' AND coalesce(v_np.verification, true) = false)
      OR (v_kind = 'affiliate' AND coalesce(v_np.affiliate, true) = false)
    ) THEN RETURN;
    END IF;
  END IF;

  v_conv_id := CASE
    WHEN (v_extra ->> 'conversation_id') ~ '^[0-9a-fA-F-]{36}$' THEN (v_extra ->> 'conversation_id')::uuid
    WHEN (v_extra ->> 'target_conversation_id') ~ '^[0-9a-fA-F-]{36}$' THEN (v_extra ->> 'target_conversation_id')::uuid
    ELSE NULL
  END;
  v_comm_slug := coalesce(NULLIF(v_extra ->> 'community_slug', ''), NULLIF(v_extra ->> 'target_community_slug', ''));
  v_comment_id := CASE
    WHEN (v_extra ->> 'comment_id') ~ '^[0-9a-fA-F-]{36}$' THEN (v_extra ->> 'comment_id')::uuid
    ELSE NULL
  END;

  IF p_actor_id IS NOT NULL THEN
    SELECT
      coalesce(nullif(display_name, ''), handle, 'Someone'),
      nullif(handle, ''),
      nullif(avatar_url, ''),
      (coalesce(account_tier, '') LIKE 'org_%' AND coalesce(avatar_shape, 'circle') = 'square')
      INTO v_actor_name, v_actor_handle, v_actor_avatar_url, v_actor_is_square
      FROM public.profiles
     WHERE id = p_actor_id;
  END IF;

  IF p_target_post_id IS NOT NULL THEN
    SELECT kind INTO v_post_kind
      FROM public.posts
     WHERE id = p_target_post_id;
  END IF;

  IF v_comm_slug IS NOT NULL THEN
    SELECT nullif(name, ''), nullif(icon_url, '')
      INTO v_comm_name, v_comm_icon_url
      FROM public.communities
     WHERE lower(slug) = lower(v_comm_slug)
     LIMIT 1;
  END IF;

  v_base := jsonb_strip_nulls(jsonb_build_object(
    'kind', p_kind,
    'target_tab', p_target_tab,
    'target_post_id', p_target_post_id,
    'post_id', p_target_post_id,
    'post_kind', coalesce(NULLIF(v_extra ->> 'post_kind', ''), v_post_kind),
    'comment_id', v_comment_id,
    'target_conversation_id', v_conv_id,
    'conversation_id', v_conv_id,
    'target_community_slug', v_comm_slug,
    'community_slug', v_comm_slug,
    'community_name', coalesce(NULLIF(v_extra ->> 'community_name', ''), v_comm_name),
    'community_icon_url', coalesce(NULLIF(v_extra ->> 'community_icon_url', ''), v_comm_icon_url),
    'actor_id', p_actor_id,
    'actor_name', coalesce(NULLIF(v_extra ->> 'actor_name', ''), v_actor_name),
    'actor_handle', coalesce(NULLIF(v_extra ->> 'actor_handle', ''), v_actor_handle),
    'actor_avatar_url', coalesce(NULLIF(v_extra ->> 'actor_avatar_url', ''), v_actor_avatar_url),
    'actor_is_square', CASE WHEN v_extra ? 'actor_is_square' THEN (v_extra ->> 'actor_is_square')::boolean ELSE v_actor_is_square END
  )) || v_extra;

  INSERT INTO public.notifications (
    user_id, actor_id, kind, title, body, target_tab, target_post_id,
    target_conversation_id, target_community_slug, metadata
  )
  VALUES (
    p_user_id, p_actor_id, p_kind, p_title, p_body, p_target_tab, p_target_post_id,
    v_conv_id, v_comm_slug, v_base
  )
  RETURNING id INTO v_notif_id;

  v_push_enabled := coalesce((v_prefs ->> 'push_enabled')::boolean, true)
    AND (NOT v_has_np OR coalesce(v_np.push_enabled, true));

  IF v_push_enabled THEN
    v_out_channel := CASE
      WHEN coalesce(NULLIF(p_channel, ''), 'kruz_social') = 'kruz_social' THEN 'kruz_social_v2'
      ELSE p_channel
    END;

    INSERT INTO public.push_outbox (user_id, kind, title, body, channel, data_json)
    VALUES (
      p_user_id,
      p_kind,
      p_title,
      p_body,
      v_out_channel,
      jsonb_build_object('notification_id', v_notif_id) || v_base
    );
  END IF;
END;
$$;

-- Skip redundant message notification when send_wallet_p2p inserts the inline DM transfer bubble
CREATE OR REPLACE FUNCTION private.trg_notify_message()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_conv_kind text := 'dm';
  v_group_title text;
  v_group_avatar_url text;
  v_sender_name text;
  v_sender_handle text;
  v_sender_avatar_url text;
  v_sender_is_square boolean := false;
  v_body text;
  v_is_story boolean := NEW.story_reply IS NOT NULL;
  v_att_kind text := coalesce(NEW.attachment ->> 'kind', '');
  v_recent_messages jsonb := '[]'::jsonb;
  v_title text;
  v_notif_body text;
  v_member record;
  v_extra jsonb;
BEGIN
  IF NEW.unsent_at IS NOT NULL THEN
    RETURN NEW;
  END IF;

  IF coalesce(current_setting('app.kruz_skip_msg_notify', true), '') = '1'
     OR v_att_kind = 'wallet_transfer' THEN
    RETURN NEW;
  END IF;

  SELECT coalesce(kind, 'dm'), nullif(btrim(title), ''), nullif(avatar_url, '')
    INTO v_conv_kind, v_group_title, v_group_avatar_url
    FROM public.conversations
   WHERE id = NEW.conversation_id;

  SELECT
    coalesce(nullif(display_name, ''), handle, 'Someone'),
    coalesce(handle, ''),
    nullif(avatar_url, ''),
    (coalesce(account_tier, '') LIKE 'org_%' AND coalesce(avatar_shape, 'circle') = 'square')
    INTO v_sender_name, v_sender_handle, v_sender_avatar_url, v_sender_is_square
    FROM public.profiles
   WHERE id = NEW.sender_id;

  v_body := left(
    CASE
      WHEN v_is_story THEN 'Replied to your story: ' || left(coalesce(nullif(btrim(NEW.body), ''), '🔥'), 90)
      WHEN coalesce(NEW.is_voice_note, false) THEN 'Sent a voice note (' || coalesce(nullif(NEW.voice_duration, ''), '0:05') || ')'
      WHEN NEW.media_type = 'image' THEN
        CASE WHEN btrim(coalesce(NEW.body, '')) <> '' THEN 'Photo: ' || left(btrim(NEW.body), 90) ELSE 'Sent a photo' END
      WHEN NEW.media_type = 'video' THEN
        CASE WHEN btrim(coalesce(NEW.body, '')) <> '' THEN 'Video: ' || left(btrim(NEW.body), 90) ELSE 'Sent a video' END
      WHEN v_att_kind = 'location' THEN 'Shared a location: ' || left(coalesce(nullif(NEW.attachment ->> 'label', ''), 'Pin'), 80)
      WHEN v_att_kind = 'post' THEN 'Shared a post'
      ELSE coalesce(nullif(btrim(NEW.body), ''), 'Sent a message')
    END,
    120
  );

  SELECT coalesce(jsonb_agg(sub.item ORDER BY sub.item_created_at ASC), '[]'::jsonb)
    INTO v_recent_messages
    FROM (
      SELECT
        m.created_at AS item_created_at,
        jsonb_build_object(
          'id', m.id,
          'sender_id', m.sender_id,
          'sender_name', coalesce(nullif(pr.display_name, ''), pr.handle, 'Someone'),
          'sender_handle', coalesce(pr.handle, ''),
          'body', left(
            CASE
              WHEN m.story_reply IS NOT NULL THEN 'Replied to your story: ' || left(coalesce(nullif(btrim(m.body), ''), '🔥'), 90)
              WHEN coalesce(m.is_voice_note, false) THEN 'Sent a voice note (' || coalesce(nullif(m.voice_duration, ''), '0:05') || ')'
              WHEN m.media_type = 'image' THEN
                CASE WHEN btrim(coalesce(m.body, '')) <> '' THEN 'Photo: ' || left(btrim(m.body), 90) ELSE 'Sent a photo' END
              WHEN m.media_type = 'video' THEN
                CASE WHEN btrim(coalesce(m.body, '')) <> '' THEN 'Video: ' || left(btrim(m.body), 90) ELSE 'Sent a video' END
              WHEN coalesce(m.attachment ->> 'kind', '') = 'location' THEN 'Shared a location: ' || left(coalesce(nullif(m.attachment ->> 'label', ''), 'Pin'), 80)
              WHEN coalesce(m.attachment ->> 'kind', '') = 'post' THEN 'Shared a post'
              ELSE coalesce(nullif(btrim(m.body), ''), 'Sent a message')
            END,
            120
          ),
          'created_at', m.created_at
        ) AS item
      FROM public.messages m
      LEFT JOIN public.profiles pr ON pr.id = m.sender_id
      WHERE m.conversation_id = NEW.conversation_id
        AND m.unsent_at IS NULL
      ORDER BY m.created_at DESC
      LIMIT 3
    ) sub;

  IF v_conv_kind = 'group' THEN
    v_title := coalesce(v_group_title, 'Group Chat');
    v_notif_body := v_sender_name || ': ' || v_body;
  ELSE
    v_title := v_sender_name;
    v_notif_body := v_body;
  END IF;

  v_extra := jsonb_strip_nulls(jsonb_build_object(
    'conversation_id', NEW.conversation_id,
    'conversation_kind', v_conv_kind,
    'group_title', v_group_title,
    'group_avatar_url', v_group_avatar_url,
    'message_id', NEW.id,
    'sender_name', v_sender_name,
    'sender_handle', nullif(v_sender_handle, ''),
    'sender_avatar_url', v_sender_avatar_url,
    'actor_is_square', v_sender_is_square,
    'is_story_reply', v_is_story,
    'recent_messages', v_recent_messages
  ));

  FOR v_member IN
    SELECT cm.user_id
      FROM public.conversation_members cm
     WHERE cm.conversation_id = NEW.conversation_id
       AND cm.user_id <> NEW.sender_id
       AND coalesce(cm.muted, false) = false
       AND (cm.snoozed_until IS NULL OR cm.snoozed_until <= now())
  LOOP
    PERFORM private.enqueue_kruz_notification(
      v_member.user_id,
      NEW.sender_id,
      'message',
      v_title,
      v_notif_body,
      'chat',
      NULL,
      'kruz_messages',
      v_extra
    );
  END LOOP;

  RETURN NEW;
END;
$$;

-- Flow 1, 4, 5, 6 (Paystack charge fulfillment: wallet_deposit, subscription, org_verification, creator_tip, creator_subscription)
CREATE OR REPLACE FUNCTION public.service_fulfill_paystack_charge(
  p_reference text,
  p_paystack_tx_id bigint,
  p_amount_kobo bigint,
  p_currency text,
  p_channel text DEFAULT 'card'::text,
  p_fee_kobo bigint DEFAULT 0
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_pay public.payments%rowtype;
  v_cfg public.monetization_config%rowtype;
  v_is_org boolean;
  v_days integer;
  v_net bigint;
  v_sender_name text;
  v_sender_handle text;
  v_sender_avatar text;
  v_creator_name text;
  v_creator_handle text;
  v_creator_avatar text;
BEGIN
  IF NOT private.is_service_role() THEN RAISE EXCEPTION 'Forbidden'; END IF;
  SELECT * INTO v_pay FROM public.payments WHERE reference = p_reference FOR UPDATE;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok', false, 'error', 'Payment reference not found'); END IF;
  IF v_pay.status = 'success' THEN RETURN jsonb_build_object('ok', true, 'already_fulfilled', true, 'purpose', v_pay.purpose, 'plan_id', v_pay.plan_id); END IF;
  IF upper(coalesce(p_currency, '')) <> 'NGN' OR p_amount_kobo <> v_pay.amount_kobo THEN RAISE EXCEPTION 'Payment amount or currency mismatch'; END IF;
  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;

  UPDATE public.payments
     SET status = 'success',
         paystack_tx_id = p_paystack_tx_id,
         channel = coalesce(p_channel, 'card'),
         fee_kobo = greatest(0, coalesce(p_fee_kobo, 0)),
         paid_at = now()
   WHERE id = v_pay.id
   RETURNING * INTO v_pay;

  IF v_pay.purpose = 'wallet_deposit' THEN
    v_net := greatest(0, v_pay.amount_kobo - greatest(0, coalesce(p_fee_kobo, 0)));
    INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
    VALUES (
      v_pay.user_id, 'wallet_deposit', v_net, 'available', now(), 'dep:' || v_pay.reference,
      'Wallet deposit (' || replace(coalesce(p_channel, 'bank_transfer'), '_', ' ') || ')',
      'Gross ₦' || to_char(v_pay.amount_kobo / 100.0, 'FM999,999,990.00') || CASE WHEN coalesce(p_fee_kobo, 0) > 0 THEN ' · Fee ₦' || to_char(p_fee_kobo / 100.0, 'FM999,990.00') ELSE '' END,
      jsonb_build_object('payment_reference', v_pay.reference, 'channel', p_channel)
    ) ON CONFLICT (source_ref) DO NOTHING;

    PERFORM private.enqueue_kruz_notification(
      v_pay.user_id,
      NULL,
      'transfer',
      'Wallet funded: ₦' || to_char(v_net / 100.0, 'FM999,999,990.00'),
      'Your deposit is now available in your Kruz Cash Wallet.',
      'wallet',
      NULL,
      'kruz_account',
      jsonb_strip_nulls(jsonb_build_object(
        'tx_type', 'wallet_deposit',
        'amount_kobo', v_net,
        'reference', v_pay.reference,
        'actor_name', 'Kruz Wallet'
      ))
    );

  ELSIF v_pay.purpose IN ('subscription', 'org_verification') AND v_pay.plan_id IS NOT NULL THEN
    v_is_org := v_pay.plan_id IN ('org_starter', 'org_growth', 'org_scale', 'org_custom');
    v_days := CASE WHEN v_pay.billing_cycle = 'annual' THEN 365 ELSE 30 END;

    PERFORM set_config('app.kruz_trusted_profile_write', '1', true);
    UPDATE public.profiles
       SET account_tier = v_pay.plan_id,
           avatar_shape = CASE WHEN v_is_org THEN 'square' ELSE 'circle' END,
           verified_since = coalesce(verified_since, now())
     WHERE id = v_pay.user_id;
    PERFORM set_config('app.kruz_trusted_profile_write', '0', true);

    INSERT INTO public.subscriptions (user_id, tier, status, started_at, expires_at, provider, provider_reference, billing_cycle, amount_kobo)
    VALUES (v_pay.user_id, v_pay.plan_id, 'active', now(), now() + make_interval(days => v_days), 'paystack', v_pay.reference, v_pay.billing_cycle, v_pay.amount_kobo)
    ON CONFLICT (user_id) DO UPDATE SET
      tier = EXCLUDED.tier, status = 'active', started_at = now(),
      expires_at = greatest(coalesce(public.subscriptions.expires_at, now()), now()) + make_interval(days => v_days),
      provider = 'paystack', provider_reference = EXCLUDED.provider_reference,
      billing_cycle = EXCLUDED.billing_cycle, amount_kobo = EXCLUDED.amount_kobo;

    IF v_pay.verification_request_id IS NOT NULL THEN
      UPDATE public.verification_requests SET payment_status = 'paid', payment_reference = v_pay.reference WHERE id = v_pay.verification_request_id;
    END IF;

    PERFORM private.enqueue_kruz_notification(
      v_pay.user_id,
      NULL,
      'subscribe',
      CASE WHEN v_pay.purpose = 'org_verification' OR v_is_org THEN 'Organization plan active' ELSE 'Kruz subscription active' END,
      'Your ' || replace(v_pay.plan_id, '_', ' ') || ' plan is now active.',
      CASE WHEN v_pay.purpose = 'org_verification' OR v_is_org THEN 'profile' ELSE 'wallet' END,
      NULL,
      'kruz_account',
      jsonb_strip_nulls(jsonb_build_object(
        'tx_type', CASE WHEN v_pay.purpose = 'org_verification' OR v_is_org THEN 'org_verification' ELSE 'premium_subscription' END,
        'plan_id', v_pay.plan_id,
        'amount_kobo', v_pay.amount_kobo,
        'reference', v_pay.reference,
        'actor_name', 'Kruz'
      ))
    );

  ELSIF v_pay.purpose = 'creator_tip' AND v_pay.target_creator_id IS NOT NULL THEN
    v_net := (v_pay.amount_kobo * (10000 - v_cfg.tips_platform_fee_bps)) / 10000;
    SELECT coalesce(nullif(display_name, ''), handle, 'Someone'), nullif(handle, ''), nullif(avatar_url, '')
      INTO v_sender_name, v_sender_handle, v_sender_avatar
      FROM public.profiles WHERE id = v_pay.user_id;
    SELECT coalesce(nullif(display_name, ''), handle, 'Creator'), nullif(handle, ''), nullif(avatar_url, '')
      INTO v_creator_name, v_creator_handle, v_creator_avatar
      FROM public.profiles WHERE id = v_pay.target_creator_id;

    INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
    VALUES (
      v_pay.target_creator_id, 'creator_tip', v_net, 'pending', now() + make_interval(days => v_cfg.hold_days), 'tip:' || v_pay.reference,
      'Tip from ' || v_sender_name, 'Gross ₦' || to_char(v_pay.amount_kobo / 100.0, 'FM999,999,990.00') || ' · ' || (v_cfg.tips_platform_fee_bps / 100.0) || '% fee',
      jsonb_build_object('payment_reference', v_pay.reference, 'sender_id', v_pay.user_id)
    ) ON CONFLICT (source_ref) DO NOTHING;

    PERFORM private.enqueue_kruz_notification(
      v_pay.target_creator_id,
      v_pay.user_id,
      'tip',
      v_sender_name || ' sent you a ₦' || to_char(v_pay.amount_kobo / 100.0, 'FM999,999,990.00') || ' tip',
      '₦' || to_char(v_net / 100.0, 'FM999,999,990.00') || ' added to your Cash Wallet (pending hold).',
      'wallet',
      NULL,
      'kruz_account',
      jsonb_strip_nulls(jsonb_build_object(
        'tx_type', 'tip_received',
        'amount_kobo', v_net,
        'reference', v_pay.reference,
        'actor_name', v_sender_name,
        'actor_handle', v_sender_handle,
        'actor_avatar_url', v_sender_avatar
      ))
    );

    PERFORM private.enqueue_kruz_notification(
      v_pay.user_id,
      NULL,
      'tip',
      'You tipped ' || v_creator_name || ' ₦' || to_char(v_pay.amount_kobo / 100.0, 'FM999,999,990.00'),
      'Your creator tip was delivered.',
      'wallet',
      NULL,
      'kruz_account',
      jsonb_strip_nulls(jsonb_build_object(
        'tx_type', 'tip_sent',
        'amount_kobo', v_pay.amount_kobo,
        'reference', v_pay.reference,
        'actor_name', v_creator_name,
        'actor_handle', v_creator_handle,
        'actor_avatar_url', v_creator_avatar
      ))
    );

  ELSIF v_pay.purpose = 'creator_subscription' AND v_pay.target_creator_id IS NOT NULL THEN
    v_net := (v_pay.amount_kobo * (10000 - v_cfg.subscription_platform_fee_bps)) / 10000;
    SELECT coalesce(nullif(display_name, ''), handle, 'Someone'), nullif(handle, ''), nullif(avatar_url, '')
      INTO v_sender_name, v_sender_handle, v_sender_avatar
      FROM public.profiles WHERE id = v_pay.user_id;
    SELECT coalesce(nullif(display_name, ''), handle, 'Creator'), nullif(handle, ''), nullif(avatar_url, '')
      INTO v_creator_name, v_creator_handle, v_creator_avatar
      FROM public.profiles WHERE id = v_pay.target_creator_id;

    INSERT INTO public.creator_subscriptions (creator_id, subscriber_id, plan_price_kobo, status, provider, provider_reference, started_at, expires_at)
    VALUES (v_pay.target_creator_id, v_pay.user_id, v_pay.amount_kobo, 'active', 'paystack', v_pay.reference, now(), now() + interval '30 days')
    ON CONFLICT (creator_id, subscriber_id) DO UPDATE SET
      plan_price_kobo = EXCLUDED.plan_price_kobo, status = 'active', provider = 'paystack',
      provider_reference = EXCLUDED.provider_reference,
      expires_at = greatest(public.creator_subscriptions.expires_at, now()) + interval '30 days';

    PERFORM private.refresh_creator_sub_count(v_pay.target_creator_id);

    INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
    VALUES (
      v_pay.target_creator_id, 'subscription_earned', v_net, 'pending', now() + make_interval(days => v_cfg.hold_days), 'csub:' || v_pay.reference,
      'New subscriber: ' || v_sender_name, 'Monthly subscription · ' || (v_cfg.subscription_platform_fee_bps / 100.0) || '% fee',
      jsonb_build_object('payment_reference', v_pay.reference, 'subscriber_id', v_pay.user_id)
    ) ON CONFLICT (source_ref) DO NOTHING;

    PERFORM private.enqueue_kruz_notification(
      v_pay.target_creator_id,
      v_pay.user_id,
      'subscribe',
      v_sender_name || ' subscribed to you!',
      '₦' || to_char(v_net / 100.0, 'FM999,999,990.00') || ' added to your Cash Wallet (pending hold).',
      'wallet',
      NULL,
      'kruz_account',
      jsonb_strip_nulls(jsonb_build_object(
        'tx_type', 'creator_subscription_earned',
        'amount_kobo', v_net,
        'reference', v_pay.reference,
        'actor_name', v_sender_name,
        'actor_handle', v_sender_handle,
        'actor_avatar_url', v_sender_avatar
      ))
    );

    PERFORM private.enqueue_kruz_notification(
      v_pay.user_id,
      NULL,
      'subscribe',
      'Subscribed to ' || v_creator_name,
      'Your creator subscription (₦' || to_char(v_pay.amount_kobo / 100.0, 'FM999,999,990.00') || '/mo) is active.',
      'wallet',
      NULL,
      'kruz_account',
      jsonb_strip_nulls(jsonb_build_object(
        'tx_type', 'creator_subscription_activated',
        'amount_kobo', v_pay.amount_kobo,
        'reference', v_pay.reference,
        'actor_name', v_creator_name,
        'actor_handle', v_creator_handle,
        'actor_avatar_url', v_creator_avatar
      ))
    );
  END IF;

  RETURN jsonb_build_object('ok', true, 'fulfilled', true, 'purpose', v_pay.purpose, 'plan_id', v_pay.plan_id);
END;
$function$;

REVOKE ALL ON FUNCTION public.service_fulfill_paystack_charge(text, bigint, bigint, text, text, bigint) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.service_fulfill_paystack_charge(text, bigint, bigint, text, text, bigint) TO service_role;

-- Flow 1b: DVA Bank Transfer Deposit
CREATE OR REPLACE FUNCTION public.service_credit_dva_deposit(
  p_account_number text,
  p_reference text,
  p_paystack_tx_id bigint,
  p_amount_kobo bigint,
  p_fee_kobo bigint DEFAULT 0,
  p_sender_name text DEFAULT ''::text,
  p_sender_bank text DEFAULT ''::text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_va public.user_virtual_accounts%rowtype;
  v_net bigint := greatest(0, p_amount_kobo - greatest(0, coalesce(p_fee_kobo, 0)));
  v_inserted boolean := false;
BEGIN
  IF NOT private.is_service_role() THEN RAISE EXCEPTION 'Forbidden'; END IF;
  IF p_amount_kobo IS NULL OR p_amount_kobo <= 0 THEN RAISE EXCEPTION 'Invalid deposit amount'; END IF;

  SELECT * INTO v_va FROM public.user_virtual_accounts WHERE account_number = btrim(p_account_number) AND active = true;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok', false, 'error', 'Virtual account not found'); END IF;

  INSERT INTO public.payments (user_id, reference, purpose, billing_cycle, amount_kobo, fee_kobo, currency, status, paystack_tx_id, channel, paid_at, metadata)
  VALUES (
    v_va.user_id, btrim(p_reference), 'wallet_deposit', 'one_time', p_amount_kobo, greatest(0, coalesce(p_fee_kobo, 0)),
    'NGN', 'success', p_paystack_tx_id, 'dedicated_nuban', now(),
    jsonb_build_object('sender_name', p_sender_name, 'sender_bank', p_sender_bank, 'account_number', p_account_number)
  )
  ON CONFLICT (reference) DO NOTHING RETURNING true INTO v_inserted;

  IF NOT coalesce(v_inserted, false) THEN
    RETURN jsonb_build_object('ok', true, 'already_credited', true);
  END IF;

  INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
  VALUES (
    v_va.user_id, 'wallet_deposit', v_net, 'available', now(), 'dva:' || btrim(p_reference), 'Bank transfer deposit',
    coalesce(nullif(btrim(p_sender_name), ''), v_va.bank_name) || CASE WHEN coalesce(p_fee_kobo, 0) > 0 THEN ' · Fee ₦' || to_char(p_fee_kobo / 100.0, 'FM999,990.00') ELSE '' END,
    jsonb_build_object('reference', p_reference, 'gross_kobo', p_amount_kobo, 'fee_kobo', coalesce(p_fee_kobo, 0))
  ) ON CONFLICT (source_ref) DO NOTHING;

  PERFORM private.enqueue_kruz_notification(
    v_va.user_id,
    NULL,
    'transfer',
    'Wallet funded: ₦' || to_char(v_net / 100.0, 'FM999,999,990.00'),
    'Your bank transfer deposit is now available in your Kruz Cash Wallet.',
    'wallet',
    NULL,
    'kruz_account',
    jsonb_strip_nulls(jsonb_build_object(
      'tx_type', 'wallet_deposit',
      'amount_kobo', v_net,
      'reference', btrim(p_reference),
      'actor_name', coalesce(nullif(btrim(p_sender_name), ''), v_va.bank_name, 'Kruz Wallet')
    ))
  );

  RETURN jsonb_build_object('ok', true, 'credited', true, 'user_id', v_va.user_id, 'net_kobo', v_net);
END;
$function$;

REVOKE ALL ON FUNCTION public.service_credit_dva_deposit(text, text, bigint, bigint, bigint, text, text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.service_credit_dva_deposit(text, text, bigint, bigint, bigint, text, text) TO service_role;

-- Flow 2: P2P Transfers Sent & Received (keeps DM bubble in messages)
CREATE OR REPLACE FUNCTION public.send_wallet_p2p(
  p_recipient_handle text,
  p_amount_kobo bigint,
  p_note text DEFAULT '',
  p_pin text DEFAULT '',
  p_conversation_id uuid DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_cfg public.monetization_config%rowtype;
  v_sender public.profiles%rowtype;
  v_recip public.profiles%rowtype;
  v_clean_handle text := lower(regexp_replace(btrim(coalesce(p_recipient_handle, '')), '^@+', ''));
  v_note text := left(btrim(coalesce(p_note, '')), 140);
  v_avail bigint := 0;
  v_today_sent bigint := 0;
  v_ref text;
  v_conv_id uuid := p_conversation_id;
  v_msg_id uuid;
  v_tx_id uuid;
  v_sender_name text;
  v_recip_name text;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;
  IF NOT v_cfg.p2p_transfers_enabled THEN
    RAISE EXCEPTION 'In-app wallet transfers are temporarily paused';
  END IF;

  IF p_amount_kobo IS NULL OR p_amount_kobo < v_cfg.p2p_min_kobo THEN
    RAISE EXCEPTION 'Minimum transfer is ₦%', (v_cfg.p2p_min_kobo / 100);
  END IF;
  IF p_amount_kobo > v_cfg.p2p_max_tx_kobo THEN
    RAISE EXCEPTION 'Maximum per transfer is ₦%', (v_cfg.p2p_max_tx_kobo / 100);
  END IF;

  SELECT * INTO v_recip FROM public.profiles WHERE lower(handle) = v_clean_handle LIMIT 1;
  IF NOT FOUND THEN RAISE EXCEPTION 'User @% not found', v_clean_handle; END IF;
  IF v_recip.id = v_uid THEN RAISE EXCEPTION 'You cannot send money to yourself'; END IF;
  IF coalesce(v_recip.is_banned, false) THEN RAISE EXCEPTION 'Recipient account cannot receive transfers'; END IF;

  PERFORM private.assert_wallet_pin(v_uid, p_pin);

  PERFORM 1 FROM public.profiles WHERE id = least(v_uid, v_recip.id) FOR UPDATE;
  PERFORM 1 FROM public.profiles WHERE id = greatest(v_uid, v_recip.id) FOR UPDATE;

  SELECT * INTO v_sender FROM public.profiles WHERE id = v_uid;
  IF coalesce(v_sender.is_banned, false) THEN RAISE EXCEPTION 'Account suspended'; END IF;

  PERFORM private.mature_user_earnings(v_uid);

  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_avail
  FROM public.creator_earnings_ledger
  WHERE user_id = v_uid AND status = 'available';

  IF p_amount_kobo > v_avail THEN
    RAISE EXCEPTION 'Insufficient Cash Wallet balance';
  END IF;

  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_today_sent
  FROM public.wallet_p2p_transfers
  WHERE sender_id = v_uid AND created_at >= (now() AT TIME ZONE 'UTC')::date;

  IF v_today_sent + p_amount_kobo > v_cfg.p2p_daily_limit_kobo THEN
    RAISE EXCEPTION 'Daily P2P transfer limit reached (₦%)', (v_cfg.p2p_daily_limit_kobo / 100);
  END IF;

  v_ref := 'kp2p_' || replace(gen_random_uuid()::text, '-', '');
  v_sender_name := coalesce(nullif(v_sender.display_name, ''), '@' || v_sender.handle);
  v_recip_name := coalesce(nullif(v_recip.display_name, ''), '@' || v_recip.handle);

  INSERT INTO public.creator_earnings_ledger (
    user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata
  ) VALUES (
    v_uid, 'p2p_sent', -p_amount_kobo, 'available', now(), 'p2p_out:' || v_ref,
    'Sent to @' || v_recip.handle,
    coalesce(nullif(v_note, ''), 'Instant Kruz Wallet transfer'),
    jsonb_build_object('reference', v_ref, 'recipient_id', v_recip.id, 'recipient_handle', v_recip.handle)
  );

  INSERT INTO public.creator_earnings_ledger (
    user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata
  ) VALUES (
    v_recip.id, 'p2p_received', p_amount_kobo, 'available', now(), 'p2p_in:' || v_ref,
    'Received from @' || v_sender.handle,
    coalesce(nullif(v_note, ''), 'Instant Kruz Wallet transfer'),
    jsonb_build_object('reference', v_ref, 'sender_id', v_uid, 'sender_handle', v_sender.handle)
  );

  IF v_conv_id IS NULL THEN
    v_conv_id := public.start_or_get_dm(v_recip.id);
  ELSE
    IF NOT EXISTS (
      SELECT 1 FROM public.conversation_members
       WHERE conversation_id = v_conv_id AND user_id = v_uid
    ) OR NOT EXISTS (
      SELECT 1 FROM public.conversation_members
       WHERE conversation_id = v_conv_id AND user_id = v_recip.id
    ) THEN
      RAISE EXCEPTION 'Invalid conversation for this transfer';
    END IF;
  END IF;

  PERFORM set_config('app.kruz_skip_msg_notify', '1', true);
  INSERT INTO public.messages (conversation_id, sender_id, body, attachment, status)
  VALUES (
    v_conv_id,
    v_uid,
    'Sent ₦' || to_char(p_amount_kobo / 100.0, 'FM999,999,990.00') || CASE WHEN v_note <> '' THEN ' · ' || v_note ELSE '' END,
    jsonb_build_object(
      'kind', 'wallet_transfer',
      'reference', v_ref,
      'amount_kobo', p_amount_kobo,
      'note', v_note,
      'sender_id', v_uid,
      'sender_handle', v_sender.handle,
      'sender_name', v_sender_name,
      'recipient_id', v_recip.id,
      'recipient_handle', v_recip.handle,
      'recipient_name', v_recip_name
    ),
    'sent'
  ) RETURNING id INTO v_msg_id;
  PERFORM set_config('app.kruz_skip_msg_notify', '0', true);

  INSERT INTO public.wallet_p2p_transfers (
    reference, sender_id, recipient_id, amount_kobo, note, conversation_id, message_id
  ) VALUES (
    v_ref, v_uid, v_recip.id, p_amount_kobo, v_note, v_conv_id, v_msg_id
  ) RETURNING id INTO v_tx_id;

  -- Recipient push notification
  PERFORM private.enqueue_kruz_notification(
    v_recip.id,
    v_uid,
    'transfer',
    v_sender_name || ' sent you ₦' || to_char(p_amount_kobo / 100.0, 'FM999,999,990.00'),
    coalesce(nullif(v_note, ''), 'Added instantly to your Kruz Cash Wallet.'),
    'wallet',
    NULL,
    'kruz_account',
    jsonb_strip_nulls(jsonb_build_object(
      'tx_type', 'p2p_received',
      'amount_kobo', p_amount_kobo,
      'reference', v_ref,
      'conversation_id', v_conv_id
    ))
  );

  -- Sender confirmation push notification (p_actor_id = NULL)
  PERFORM private.enqueue_kruz_notification(
    v_uid,
    NULL,
    'transfer',
    'Sent ₦' || to_char(p_amount_kobo / 100.0, 'FM999,999,990.00') || ' to ' || v_recip_name,
    coalesce(nullif(v_note, ''), 'Delivered instantly to @' || v_recip.handle || '.'),
    'wallet',
    NULL,
    'kruz_account',
    jsonb_strip_nulls(jsonb_build_object(
      'tx_type', 'p2p_sent',
      'amount_kobo', p_amount_kobo,
      'reference', v_ref,
      'conversation_id', v_conv_id,
      'actor_name', v_recip_name,
      'actor_handle', v_recip.handle,
      'actor_avatar_url', nullif(v_recip.avatar_url, '')
    ))
  );

  RETURN jsonb_build_object(
    'ok', true,
    'id', v_tx_id,
    'reference', v_ref,
    'amount_kobo', p_amount_kobo,
    'conversation_id', v_conv_id,
    'message_id', v_msg_id,
    'new_available_kobo', greatest(0, v_avail - p_amount_kobo)
  );
END;
$$;

REVOKE ALL ON FUNCTION public.send_wallet_p2p(text, bigint, text, text, uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.send_wallet_p2p(text, bigint, text, text, uuid) TO authenticated, service_role;

-- Flow 3: Withdrawals (Initiated, Completed, Failed/Reversed, Rejected)
CREATE OR REPLACE FUNCTION public.request_creator_withdrawal(
  p_payout_account_id uuid,
  p_amount_kobo bigint
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_cfg public.monetization_config%rowtype;
  v_acct public.creator_payout_accounts%rowtype;
  v_avail bigint := 0;
  v_today_sum bigint := 0;
  v_fee bigint;
  v_stamp bigint;
  v_net bigint;
  v_init_status text := 'pending_review';
  v_ref text;
  v_req public.creator_payout_requests%rowtype;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF p_amount_kobo IS NULL OR p_amount_kobo <= 0 THEN RAISE EXCEPTION 'Enter a valid withdrawal amount'; END IF;

  PERFORM 1 FROM public.profiles WHERE id = v_uid FOR UPDATE;
  PERFORM private.mature_user_earnings(v_uid);

  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;
  IF p_amount_kobo < v_cfg.min_withdrawal_kobo THEN
    RAISE EXCEPTION 'Minimum withdrawal is ₦%', (v_cfg.min_withdrawal_kobo / 100);
  END IF;

  SELECT * INTO v_acct FROM public.creator_payout_accounts WHERE id = p_payout_account_id AND user_id = v_uid;
  IF NOT FOUND THEN RAISE EXCEPTION 'Select a verified bank account'; END IF;

  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_avail
  FROM public.creator_earnings_ledger
  WHERE user_id = v_uid AND status = 'available';

  IF p_amount_kobo > v_avail THEN
    RAISE EXCEPTION 'Insufficient available balance';
  END IF;

  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_today_sum
  FROM public.creator_payout_requests
  WHERE user_id = v_uid
    AND status NOT IN ('failed', 'reversed', 'rejected')
    AND created_at >= (now() AT TIME ZONE 'UTC')::date;

  IF v_today_sum + p_amount_kobo > v_cfg.daily_withdrawal_limit_kobo THEN
    RAISE EXCEPTION 'Daily withdrawal limit reached';
  END IF;

  SELECT f.transfer_fee_kobo, f.stamp_duty_kobo, f.net_kobo
  INTO v_fee, v_stamp, v_net
  FROM private.calc_withdrawal_fees_kobo(p_amount_kobo) f;

  IF v_net <= 0 THEN
    RAISE EXCEPTION 'Amount must exceed transfer fees';
  END IF;

  IF v_cfg.auto_payouts_enabled AND p_amount_kobo <= v_cfg.auto_payout_max_kobo THEN
    v_init_status := 'processing';
  END IF;

  v_ref := 'kwd_' || replace(gen_random_uuid()::text, '-', '');

  INSERT INTO public.creator_earnings_ledger (
    user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle
  ) VALUES (
    v_uid, 'withdrawal_hold', -p_amount_kobo, 'available', now(), 'hold:' || v_ref,
    'Bank withdrawal', v_acct.bank_name || ' · ••••' || right(v_acct.account_number, 4)
  );

  INSERT INTO public.creator_payout_requests (
    user_id, payout_account_id, reference, amount_kobo, transfer_fee_kobo, stamp_duty_kobo, net_kobo, status
  ) VALUES (
    v_uid, v_acct.id, v_ref, p_amount_kobo, v_fee, v_stamp, v_net, v_init_status
  ) RETURNING * INTO v_req;

  PERFORM private.enqueue_kruz_notification(
    v_uid,
    NULL,
    'withdrawal',
    CASE WHEN v_init_status = 'processing' THEN 'Withdrawal processing' ELSE 'Withdrawal submitted' END,
    '₦' || to_char(v_net / 100.0, 'FM999,999,990.00') || ' to ' || v_acct.bank_name || ' · ••••' || right(v_acct.account_number, 4) ||
      CASE WHEN v_init_status = 'processing' THEN ' is being sent.' ELSE ' is queued for review.' END,
    'wallet',
    NULL,
    'kruz_account',
    jsonb_strip_nulls(jsonb_build_object(
      'tx_type', 'withdrawal_initiated',
      'amount_kobo', v_net,
      'reference', v_ref,
      'actor_name', v_acct.bank_name
    ))
  );

  RETURN jsonb_build_object(
    'ok', true,
    'request', to_jsonb(v_req),
    'recipient_code', v_acct.recipient_code,
    'reason', 'Kruz Creator Payout ' || v_ref
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.request_creator_withdrawal(uuid, bigint) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.request_creator_withdrawal(uuid, bigint) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.service_finalize_paystack_transfer(
  p_reference text,
  p_status text,
  p_transfer_code text DEFAULT NULL::text,
  p_failure_reason text DEFAULT ''::text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_req public.creator_payout_requests%rowtype;
BEGIN
  IF NOT private.is_service_role() THEN
    RAISE EXCEPTION 'Forbidden';
  END IF;
  IF p_status NOT IN ('success', 'failed', 'reversed') THEN
    RAISE EXCEPTION 'Invalid transfer status';
  END IF;

  SELECT * INTO v_req FROM public.creator_payout_requests WHERE reference = p_reference FOR UPDATE;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Payout request not found');
  END IF;

  IF v_req.status IN ('success', 'failed', 'reversed', 'rejected') THEN
    RETURN jsonb_build_object('ok', true, 'already_final', true, 'status', v_req.status);
  END IF;

  UPDATE public.creator_payout_requests SET
    status = p_status,
    paystack_transfer_code = coalesce(nullif(p_transfer_code, ''), paystack_transfer_code),
    failure_reason = left(coalesce(p_failure_reason, ''), 240)
  WHERE id = v_req.id
  RETURNING * INTO v_req;

  IF p_status = 'success' THEN
    PERFORM private.enqueue_kruz_notification(
      v_req.user_id,
      NULL,
      'withdrawal',
      'Bank withdrawal completed',
      '₦' || to_char(v_req.net_kobo / 100.0, 'FM999,999,990.00') || ' has been sent to your bank account.',
      'wallet',
      NULL,
      'kruz_account',
      jsonb_strip_nulls(jsonb_build_object(
        'tx_type', 'withdrawal_completed',
        'amount_kobo', v_req.net_kobo,
        'reference', v_req.reference,
        'actor_name', 'Kruz Wallet'
      ))
    );
  ELSE
    INSERT INTO public.creator_earnings_ledger (
      user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle
    ) VALUES (
      v_req.user_id, 'withdrawal_refund', v_req.amount_kobo, 'available', now(), 'refund:' || v_req.reference,
      'Withdrawal refunded', coalesce(nullif(p_failure_reason, ''), 'Bank transfer could not complete')
    ) ON CONFLICT (source_ref) DO NOTHING;

    PERFORM private.enqueue_kruz_notification(
      v_req.user_id,
      NULL,
      'withdrawal',
      'Withdrawal refunded to wallet',
      '₦' || to_char(v_req.amount_kobo / 100.0, 'FM999,999,990.00') || ' was returned to your Cash Wallet.',
      'wallet',
      NULL,
      'kruz_account',
      jsonb_strip_nulls(jsonb_build_object(
        'tx_type', 'withdrawal_' || p_status,
        'amount_kobo', v_req.amount_kobo,
        'reference', v_req.reference,
        'actor_name', 'Kruz Wallet'
      ))
    );
  END IF;

  RETURN jsonb_build_object('ok', true, 'status', v_req.status);
END;
$function$;

REVOKE ALL ON FUNCTION public.service_finalize_paystack_transfer(text, text, text, text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.service_finalize_paystack_transfer(text, text, text, text) TO service_role;

CREATE OR REPLACE FUNCTION public.admin_decide_payout(
  p_request_id uuid,
  p_decision text,
  p_reason text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin uuid := (SELECT auth.uid());
  v_req public.creator_payout_requests%rowtype;
  v_acct public.creator_payout_accounts%rowtype;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  IF p_decision NOT IN ('approve', 'reject') THEN RAISE EXCEPTION 'Invalid decision'; END IF;

  SELECT * INTO v_req FROM public.creator_payout_requests WHERE id = p_request_id FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'Payout request not found'; END IF;
  IF v_req.status <> 'pending_review' THEN
    RAISE EXCEPTION 'Payout request is already %', v_req.status;
  END IF;

  SELECT * INTO v_acct FROM public.creator_payout_accounts WHERE id = v_req.payout_account_id;

  IF p_decision = 'approve' THEN
    UPDATE public.creator_payout_requests SET
      status = 'processing',
      reviewed_by = v_admin,
      reviewed_at = now()
    WHERE id = v_req.id
    RETURNING * INTO v_req;

    PERFORM private.enqueue_kruz_notification(
      v_req.user_id,
      NULL,
      'withdrawal',
      'Withdrawal approved',
      '₦' || to_char(v_req.net_kobo / 100.0, 'FM999,999,990.00') || ' is being transferred to your bank account.',
      'wallet',
      NULL,
      'kruz_account',
      jsonb_strip_nulls(jsonb_build_object(
        'tx_type', 'withdrawal_approved',
        'amount_kobo', v_req.net_kobo,
        'reference', v_req.reference,
        'actor_name', v_acct.bank_name
      ))
    );
  ELSE
    UPDATE public.creator_payout_requests SET
      status = 'rejected',
      reviewed_by = v_admin,
      reviewed_at = now(),
      failure_reason = left(coalesce(p_reason, 'Rejected by admin'), 240)
    WHERE id = v_req.id
    RETURNING * INTO v_req;

    INSERT INTO public.creator_earnings_ledger (
      user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle
    ) VALUES (
      v_req.user_id, 'withdrawal_refund', v_req.amount_kobo, 'available', now(), 'refund:' || v_req.reference,
      'Withdrawal rejected', coalesce(nullif(btrim(p_reason), ''), 'Refunded by admin')
    ) ON CONFLICT (source_ref) DO NOTHING;

    PERFORM private.enqueue_kruz_notification(
      v_req.user_id,
      NULL,
      'withdrawal',
      'Withdrawal rejected',
      '₦' || to_char(v_req.amount_kobo / 100.0, 'FM999,999,990.00') || ' returned to your Cash Wallet.',
      'wallet',
      NULL,
      'kruz_account',
      jsonb_strip_nulls(jsonb_build_object(
        'tx_type', 'withdrawal_rejected',
        'amount_kobo', v_req.amount_kobo,
        'reference', v_req.reference,
        'actor_name', 'Kruz Wallet'
      ))
    );
  END IF;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    v_admin, coalesce(private.current_admin_email(), ''),
    'payout_' || p_decision, 'payout_request', v_req.id::text,
    jsonb_build_object('user_id', v_req.user_id, 'reference', v_req.reference, 'amount_kobo', v_req.amount_kobo, 'net_kobo', v_req.net_kobo, 'reason', p_reason)
  );

  RETURN jsonb_build_object(
    'ok', true,
    'request', to_jsonb(v_req),
    'reference', v_req.reference,
    'net_kobo', v_req.net_kobo,
    'recipient_code', v_acct.recipient_code,
    'reason', 'Kruz Creator Payout ' || v_req.reference
  );
END;
$$;

REVOKE ALL ON FUNCTION public.admin_decide_payout(uuid, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_decide_payout(uuid, text, text) TO authenticated, service_role;

-- Flow 4b: Creator Tip from Cash Wallet (both creator received + sender sent)
CREATE OR REPLACE FUNCTION public.tip_creator_from_wallet(
  p_creator_id uuid,
  p_amount_kobo bigint,
  p_note text DEFAULT ''::text,
  p_post_id uuid DEFAULT NULL::uuid,
  p_pin text DEFAULT ''::text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_cfg public.monetization_config%rowtype;
  v_enr public.creator_monetization_profiles%rowtype;
  v_sender public.profiles%rowtype;
  v_creator public.profiles%rowtype;
  v_avail bigint := 0;
  v_net bigint;
  v_ref text;
  v_note text := left(btrim(coalesce(p_note, '')), 140);
  v_sender_name text;
  v_creator_name text;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF p_creator_id IS NULL OR p_creator_id = v_uid THEN RAISE EXCEPTION 'You cannot tip yourself'; END IF;
  IF p_amount_kobo IS NULL OR p_amount_kobo < 20000 OR p_amount_kobo > 50000000 THEN RAISE EXCEPTION 'Tip must be between ₦200 and ₦500,000'; END IF;

  SELECT * INTO v_enr FROM public.creator_monetization_profiles WHERE user_id = p_creator_id;
  IF NOT FOUND OR NOT coalesce(v_enr.tips_enabled, false) OR coalesce(v_enr.suspended, false) THEN
    RAISE EXCEPTION 'Tips are not enabled for this creator yet';
  END IF;

  PERFORM private.assert_wallet_pin(v_uid, p_pin);
  PERFORM 1 FROM public.profiles WHERE id = least(v_uid, p_creator_id) FOR UPDATE;
  PERFORM 1 FROM public.profiles WHERE id = greatest(v_uid, p_creator_id) FOR UPDATE;

  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;
  SELECT * INTO v_sender FROM public.profiles WHERE id = v_uid;
  SELECT * INTO v_creator FROM public.profiles WHERE id = p_creator_id;
  IF NOT FOUND OR coalesce(v_creator.is_banned, false) THEN RAISE EXCEPTION 'Creator not available for tips'; END IF;

  PERFORM private.mature_user_earnings(v_uid);
  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_avail FROM public.creator_earnings_ledger WHERE user_id = v_uid AND status = 'available';
  IF p_amount_kobo > v_avail THEN RAISE EXCEPTION 'Insufficient Cash Wallet balance'; END IF;

  v_net := (p_amount_kobo * (10000 - v_cfg.tips_platform_fee_bps)) / 10000;
  v_ref := 'ktip_' || replace(gen_random_uuid()::text, '-', '');
  v_sender_name := coalesce(nullif(v_sender.display_name, ''), '@' || v_sender.handle);
  v_creator_name := coalesce(nullif(v_creator.display_name, ''), '@' || v_creator.handle);

  INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
  VALUES (
    v_uid, 'tip_sent', -p_amount_kobo, 'available', now(), 'tip_out:' || v_ref,
    'Tipped @' || v_creator.handle, coalesce(nullif(v_note, ''), 'Creator tip from Cash Wallet'),
    jsonb_build_object('reference', v_ref, 'creator_id', p_creator_id, 'post_id', p_post_id)
  );

  INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
  VALUES (
    p_creator_id, 'creator_tip', v_net, 'pending', now() + make_interval(days => v_cfg.hold_days), 'tip_in:' || v_ref,
    'Tip from @' || v_sender.handle,
    'Gross ₦' || to_char(p_amount_kobo / 100.0, 'FM999,999,990.00') || ' · ' || (v_cfg.tips_platform_fee_bps / 100.0) || '% fee',
    jsonb_build_object('reference', v_ref, 'sender_id', v_uid, 'post_id', p_post_id, 'note', v_note)
  );

  -- Creator received notification
  PERFORM private.enqueue_kruz_notification(
    p_creator_id,
    v_uid,
    'tip',
    v_sender_name || ' tipped you ₦' || to_char(p_amount_kobo / 100.0, 'FM999,999,990.00'),
    coalesce(nullif(v_note, ''), '₦' || to_char(v_net / 100.0, 'FM999,999,990.00') || ' added to your Cash Wallet (pending hold).'),
    'wallet',
    p_post_id,
    'kruz_account',
    jsonb_strip_nulls(jsonb_build_object(
      'tx_type', 'tip_received',
      'amount_kobo', v_net,
      'reference', v_ref
    ))
  );

  -- Sender confirmation notification
  PERFORM private.enqueue_kruz_notification(
    v_uid,
    NULL,
    'tip',
    'You tipped ' || v_creator_name || ' ₦' || to_char(p_amount_kobo / 100.0, 'FM999,999,990.00'),
    coalesce(nullif(v_note, ''), 'Sent from your Cash Wallet to @' || v_creator.handle || '.'),
    'wallet',
    p_post_id,
    'kruz_account',
    jsonb_strip_nulls(jsonb_build_object(
      'tx_type', 'tip_sent',
      'amount_kobo', p_amount_kobo,
      'reference', v_ref,
      'actor_name', v_creator_name,
      'actor_handle', v_creator.handle,
      'actor_avatar_url', nullif(v_creator.avatar_url, '')
    ))
  );

  RETURN jsonb_build_object('ok', true, 'reference', v_ref, 'net_kobo', v_net, 'new_available_kobo', greatest(0, v_avail - p_amount_kobo));
END;
$function$;

REVOKE ALL ON FUNCTION public.tip_creator_from_wallet(uuid, bigint, text, uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.tip_creator_from_wallet(uuid, bigint, text, uuid, text) TO authenticated, service_role;

-- Flow 5b: Creator Subscription from Cash Wallet (both creator earned + subscriber activated)
CREATE OR REPLACE FUNCTION public.subscribe_to_creator_from_wallet(
  p_creator_id uuid,
  p_pin text DEFAULT ''::text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_cfg public.monetization_config%rowtype;
  v_enr public.creator_monetization_profiles%rowtype;
  v_plan public.creator_subscription_plans%rowtype;
  v_sender public.profiles%rowtype;
  v_creator public.profiles%rowtype;
  v_avail bigint := 0;
  v_net bigint;
  v_ref text;
  v_exp timestamptz;
  v_sender_name text;
  v_creator_name text;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF p_creator_id IS NULL OR p_creator_id = v_uid THEN RAISE EXCEPTION 'You cannot subscribe to yourself'; END IF;
  SELECT * INTO v_cfg FROM public.monetization_config WHERE id = 1;
  IF NOT v_cfg.creator_subscriptions_enabled THEN RAISE EXCEPTION 'Creator Subscriptions are temporarily paused'; END IF;
  SELECT * INTO v_enr FROM public.creator_monetization_profiles WHERE user_id = p_creator_id;
  IF NOT FOUND OR NOT coalesce(v_enr.rewards_enabled, false) OR coalesce(v_enr.suspended, false) THEN
    RAISE EXCEPTION 'Subscriptions are not available for this creator yet';
  END IF;
  SELECT * INTO v_plan FROM public.creator_subscription_plans WHERE creator_id = p_creator_id AND enabled = true;
  IF NOT FOUND THEN RAISE EXCEPTION 'This creator does not have an active subscription tier'; END IF;

  PERFORM private.assert_wallet_pin(v_uid, p_pin);
  PERFORM 1 FROM public.profiles WHERE id = least(v_uid, p_creator_id) FOR UPDATE;
  PERFORM 1 FROM public.profiles WHERE id = greatest(v_uid, p_creator_id) FOR UPDATE;
  SELECT * INTO v_sender FROM public.profiles WHERE id = v_uid;
  SELECT * INTO v_creator FROM public.profiles WHERE id = p_creator_id;
  IF NOT FOUND OR coalesce(v_creator.is_banned, false) THEN RAISE EXCEPTION 'Creator not available for subscriptions'; END IF;

  PERFORM private.mature_user_earnings(v_uid);
  SELECT coalesce(sum(amount_kobo), 0)::bigint INTO v_avail FROM public.creator_earnings_ledger WHERE user_id = v_uid AND status = 'available';
  IF v_plan.monthly_price_kobo > v_avail THEN RAISE EXCEPTION 'Insufficient Cash Wallet balance'; END IF;

  v_net := (v_plan.monthly_price_kobo * (10000 - v_cfg.subscription_platform_fee_bps)) / 10000;
  v_ref := 'kcsub_' || replace(gen_random_uuid()::text, '-', '');
  v_sender_name := coalesce(nullif(v_sender.display_name, ''), '@' || v_sender.handle);
  v_creator_name := coalesce(nullif(v_creator.display_name, ''), '@' || v_creator.handle);

  INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
  VALUES (
    v_uid, 'subscription_sent', -v_plan.monthly_price_kobo, 'available', now(), 'csub_out:' || v_ref,
    'Subscribed to @' || v_creator.handle, v_plan.title || ' · 30 days', jsonb_build_object('reference', v_ref, 'creator_id', p_creator_id)
  );

  INSERT INTO public.creator_earnings_ledger (user_id, entry_type, amount_kobo, status, available_at, source_ref, title, subtitle, metadata)
  VALUES (
    p_creator_id, 'subscription_earned', v_net, 'pending', now() + make_interval(days => v_cfg.hold_days), 'csub_in:' || v_ref,
    'New subscriber: @' || v_sender.handle, v_plan.title || ' · ' || (v_cfg.subscription_platform_fee_bps / 100.0) || '% fee', jsonb_build_object('reference', v_ref, 'subscriber_id', v_uid)
  );

  INSERT INTO public.creator_subscriptions (creator_id, subscriber_id, plan_price_kobo, status, provider, provider_reference, started_at, expires_at)
  VALUES (p_creator_id, v_uid, v_plan.monthly_price_kobo, 'active', 'wallet', v_ref, now(), now() + interval '30 days')
  ON CONFLICT (creator_id, subscriber_id) DO UPDATE SET
    plan_price_kobo = EXCLUDED.plan_price_kobo, status = 'active', provider = 'wallet', provider_reference = EXCLUDED.provider_reference,
    expires_at = greatest(public.creator_subscriptions.expires_at, now()) + interval '30 days'
  RETURNING expires_at INTO v_exp;

  PERFORM private.refresh_creator_sub_count(p_creator_id);

  -- Creator earned notification
  PERFORM private.enqueue_kruz_notification(
    p_creator_id,
    v_uid,
    'subscribe',
    v_sender_name || ' subscribed to you!',
    '₦' || to_char(v_net / 100.0, 'FM999,999,990.00') || ' added to your Cash Wallet (pending hold).',
    'wallet',
    NULL,
    'kruz_account',
    jsonb_strip_nulls(jsonb_build_object(
      'tx_type', 'creator_subscription_earned',
      'amount_kobo', v_net,
      'reference', v_ref
    ))
  );

  -- Subscriber confirmation notification
  PERFORM private.enqueue_kruz_notification(
    v_uid,
    NULL,
    'subscribe',
    'Subscribed to ' || v_creator_name,
    v_plan.title || ' · ₦' || to_char(v_plan.monthly_price_kobo / 100.0, 'FM999,999,990.00') || ' active for 30 days.',
    'wallet',
    NULL,
    'kruz_account',
    jsonb_strip_nulls(jsonb_build_object(
      'tx_type', 'creator_subscription_activated',
      'amount_kobo', v_plan.monthly_price_kobo,
      'reference', v_ref,
      'actor_name', v_creator_name,
      'actor_handle', v_creator.handle,
      'actor_avatar_url', nullif(v_creator.avatar_url, '')
    ))
  );

  RETURN jsonb_build_object('ok', true, 'reference', v_ref, 'expires_at', v_exp, 'new_available_kobo', greatest(0, v_avail - v_plan.monthly_price_kobo));
END;
$function$;

REVOKE ALL ON FUNCTION public.subscribe_to_creator_from_wallet(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.subscribe_to_creator_from_wallet(uuid, text) TO authenticated, service_role;

-- Flow 6b: Kruz Premium / Pro paid from Cash Wallet
CREATE OR REPLACE FUNCTION public.pay_kruz_premium_from_wallet(
  p_plan_id text,
  p_billing_cycle text DEFAULT 'monthly'::text,
  p_pin text DEFAULT ''::text
)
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
  VALUES (
    v_uid, 'premium_spent', -v_amount, 'available', now(), 'prem:' || v_ref,
    'Kruz ' || replace(p_plan_id, '_', ' '), v_cycle || ' · paid via Cash Wallet'
  );

  PERFORM set_config('app.kruz_trusted_profile_write', '1', true);
  UPDATE public.profiles SET account_tier = p_plan_id, avatar_shape = 'circle', verified_since = coalesce(verified_since, now()) WHERE id = v_uid;
  PERFORM set_config('app.kruz_trusted_profile_write', '0', true);

  INSERT INTO public.subscriptions (user_id, tier, status, started_at, expires_at, provider, provider_reference, billing_cycle, amount_kobo)
  VALUES (v_uid, p_plan_id, 'active', now(), now() + make_interval(days => v_days), 'wallet', v_ref, v_cycle, v_amount)
  ON CONFLICT (user_id) DO UPDATE SET
    tier = EXCLUDED.tier, status = 'active', started_at = now(),
    expires_at = greatest(coalesce(public.subscriptions.expires_at, now()), now()) + make_interval(days => v_days),
    provider = 'wallet', provider_reference = EXCLUDED.provider_reference, billing_cycle = EXCLUDED.billing_cycle, amount_kobo = EXCLUDED.amount_kobo;

  PERFORM private.enqueue_kruz_notification(
    v_uid,
    NULL,
    'subscribe',
    'Kruz subscription active',
    'Your ' || replace(p_plan_id, '_', ' ') || ' (' || v_cycle || ') plan is now active.',
    'wallet',
    NULL,
    'kruz_account',
    jsonb_strip_nulls(jsonb_build_object(
      'tx_type', 'premium_subscription',
      'plan_id', p_plan_id,
      'amount_kobo', v_amount,
      'reference', v_ref,
      'actor_name', 'Kruz'
    ))
  );

  RETURN jsonb_build_object('ok', true, 'plan_id', p_plan_id, 'reference', v_ref, 'new_available_kobo', greatest(0, v_avail - v_amount));
END;
$function$;

REVOKE ALL ON FUNCTION public.pay_kruz_premium_from_wallet(text, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.pay_kruz_premium_from_wallet(text, text, text) TO authenticated, service_role;

-- Flow 7: Post Market Trades (Trader confirmation + Creator royalty payout)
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
  v_trader_name TEXT;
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

  -- Trader confirmation push (p_actor_id = NULL)
  PERFORM private.enqueue_kruz_notification(
    v_uid,
    NULL,
    'market_trade',
    CASE WHEN v_side = 'buy' THEN 'Bought $' || v_market.ticker || ' shares' ELSE 'Sold $' || v_market.ticker || ' shares' END,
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
      'actor_name', 'Post Market'
    ))
  );

  -- Creator royalty payout push (when v_creator_fee > 0 and author <> trader)
  IF v_creator_fee > 0 AND v_post.author_id IS NOT NULL AND v_post.author_id <> v_uid THEN
    v_trader_name := coalesce(nullif(v_profile.display_name, ''), '@' || v_profile.handle, 'Someone');
    PERFORM private.enqueue_kruz_notification(
      v_post.author_id,
      v_uid,
      'market_trade',
      v_trader_name || ' traded your post ($' || v_market.ticker || ')',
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

REVOKE EXECUTE ON FUNCTION public.execute_kz_trade_v2(UUID, TEXT, NUMERIC, NUMERIC, TEXT) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.execute_kz_trade_v2(UUID, TEXT, NUMERIC, NUMERIC, TEXT) TO authenticated, service_role;

-- Flow 8: KZ Points Rewards / Redemptions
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

  perform private.enqueue_kruz_notification(
    v_uid,
    null,
    'kz_reward',
    '+' || v_reward::text || ' KZ Daily Streak Reward',
    'Day ' || v_streak::text || ' streak claimed · New balance ' || round(v_new_balance, 2)::text || ' KZ',
    'wallet',
    null,
    'kruz_account',
    jsonb_strip_nulls(jsonb_build_object(
      'tx_type', 'kz_reward',
      'amount_kz', v_reward,
      'streak_count', v_streak,
      'reference', 'kz_daily_' || v_today::text,
      'actor_name', 'Kruz Rewards'
    ))
  );

  return jsonb_build_object('ok', true, 'reward_kz', v_reward, 'streak_count', v_streak, 'new_balance_kz', v_new_balance);
end;
$function$;

REVOKE ALL ON FUNCTION public.claim_daily_kz_reward() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.claim_daily_kz_reward() TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.admin_update_user(
  p_user_id uuid,
  p_account_tier text DEFAULT NULL::text,
  p_affiliated_org text DEFAULT NULL::text,
  p_clear_affiliation boolean DEFAULT false,
  p_is_banned boolean DEFAULT NULL::boolean,
  p_ban_reason text DEFAULT NULL::text,
  p_kz_delta numeric DEFAULT 0
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin_uid uuid := (SELECT auth.uid());
  v_row public.profiles%rowtype;
  v_next_tier text;
  v_next_org text;
  v_next_org_avatar text;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  SELECT * INTO v_row FROM public.profiles WHERE id = p_user_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'User not found'; END IF;

  IF p_account_tier IS NOT NULL AND p_account_tier NOT IN ('free', 'premium', 'premium_pro', 'gov_school', 'org_starter', 'org_growth', 'org_scale', 'org_custom') THEN
    RAISE EXCEPTION 'Invalid tier';
  END IF;
  v_next_tier := coalesce(p_account_tier, v_row.account_tier);

  IF p_clear_affiliation THEN
    v_next_org := NULL;
    v_next_org_avatar := NULL;
  ELSIF p_affiliated_org IS NOT NULL THEN
    v_next_org := nullif(btrim(p_affiliated_org), '');
    IF v_next_org IS NOT NULL THEN
      SELECT p.avatar_url INTO v_next_org_avatar
      FROM public.profiles p
      WHERE lower(p.handle) = lower(v_next_org)
         OR lower(p.display_name) = lower(v_next_org)
      ORDER BY (lower(p.handle) = lower(v_next_org)) DESC
      LIMIT 1;
    ELSE
      v_next_org_avatar := NULL;
    END IF;
  ELSE
    v_next_org := v_row.affiliated_org;
    v_next_org_avatar := v_row.affiliated_org_avatar_url;
  END IF;

  UPDATE public.profiles SET
    account_tier = v_next_tier,
    avatar_shape = CASE WHEN v_next_tier IN ('org_starter', 'org_growth', 'org_scale', 'org_custom') THEN 'square' ELSE 'circle' END,
    verified_since = CASE WHEN v_next_tier <> 'free' THEN coalesce(verified_since, now()) ELSE verified_since END,
    affiliated_org = v_next_org,
    affiliated_org_avatar_url = v_next_org_avatar,
    is_banned = coalesce(p_is_banned, is_banned),
    ban_reason = coalesce(p_ban_reason, ban_reason),
    kz_balance = greatest(0, kz_balance + coalesce(p_kz_delta, 0))
  WHERE id = p_user_id
  RETURNING * INTO v_row;

  IF coalesce(p_kz_delta, 0) <> 0 THEN
    INSERT INTO public.wallet_transactions (user_id, title, subtitle, amount_kz, category)
    VALUES (
      p_user_id,
      CASE WHEN p_kz_delta > 0 THEN 'Admin KZ grant' ELSE 'Admin KZ adjustment' END,
      'Adjusted by Kruz team',
      p_kz_delta,
      'claims'
    );

    IF p_kz_delta > 0 THEN
      PERFORM private.enqueue_kruz_notification(
        p_user_id,
        NULL,
        'kz_reward',
        '+' || round(p_kz_delta, 2)::text || ' KZ Bonus Credited',
        'Granted to your Kruz Points wallet.',
        'wallet',
        NULL,
        'kruz_account',
        jsonb_strip_nulls(jsonb_build_object(
          'tx_type', 'kz_reward',
          'amount_kz', round(p_kz_delta, 2),
          'actor_name', 'Kruz Rewards'
        ))
      );
    END IF;
  END IF;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    v_admin_uid, coalesce(private.current_admin_email(), ''),
    'user_update', 'profile', p_user_id::text,
    jsonb_build_object(
      'tier', v_next_tier,
      'affiliated_org', v_row.affiliated_org,
      'is_banned', v_row.is_banned,
      'kz_delta', coalesce(p_kz_delta, 0)
    )
  );

  RETURN to_jsonb(v_row);
END;
$$;

REVOKE ALL ON FUNCTION public.admin_update_user(uuid, text, text, boolean, boolean, text, numeric) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_update_user(uuid, text, text, boolean, boolean, text, numeric) TO authenticated, service_role;

NOTIFY pgrst, 'reload schema';
