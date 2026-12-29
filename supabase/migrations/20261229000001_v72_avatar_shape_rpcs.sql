-- v72: Include avatar_shape in calls, mutual friends, and VibeMatch RPCs so square org frames render consistently everywhere.

CREATE OR REPLACE FUNCTION public.get_vibe_session_details(p_session_id uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public', 'private'
AS $function$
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
      'avatar_shape', coalesce(v_peer.avatar_shape, 'circle'),
      'campus', coalesce(v_peer.campus, 'ALL'),
      'department', v_peer.department,
      'academic_level', v_peer.academic_level,
      'account_tier', coalesce(v_peer.account_tier, 'free'),
      'affiliated_org', v_peer.affiliated_org,
      'affiliated_org_avatar_url', v_peer.affiliated_org_avatar_url
    )
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.join_vibe_queue(
  p_mode text,
  p_campus text DEFAULT 'ALL'::text,
  p_topic text DEFAULT 'Any'::text,
  p_verified_only boolean DEFAULT false
)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'private'
AS $function$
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

  DELETE FROM public.vibe_queue
   WHERE updated_at <= now() - interval '60 seconds'
      OR user_id = v_uid;

  SELECT
    q.user_id,
    pr.display_name,
    pr.handle,
    pr.avatar_url,
    pr.avatar_shape,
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
      'avatar_shape', coalesce(v_cand.avatar_shape, 'circle'),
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
$function$;

CREATE OR REPLACE FUNCTION public.list_mutual_friends()
 RETURNS jsonb
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  SELECT COALESCE(jsonb_agg(jsonb_build_object(
    'id', p.id,
    'display_name', p.display_name,
    'handle', p.handle,
    'avatar_url', p.avatar_url,
    'avatar_shape', coalesce(p.avatar_shape, 'circle'),
    'account_tier', p.account_tier,
    'affiliated_org', p.affiliated_org,
    'campus', p.campus
  ) ORDER BY p.display_name), '[]'::jsonb)
  FROM public.profiles p
  WHERE p.id <> auth.uid()
    AND EXISTS (SELECT 1 FROM public.follows f1 WHERE f1.follower_id = auth.uid() AND f1.followee_id = p.id)
    AND EXISTS (SELECT 1 FROM public.follows f2 WHERE f2.follower_id = p.id AND f2.followee_id = auth.uid());
$function$;

CREATE OR REPLACE FUNCTION public.list_my_calls()
 RETURNS jsonb
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  SELECT COALESCE(jsonb_agg(row_json ORDER BY created_at DESC), '[]'::jsonb)
  FROM (
    SELECT
      c.created_at,
      jsonb_build_object(
        'id', c.id,
        'host_id', c.host_id,
        'call_type', c.call_type,
        'mode', c.mode,
        'title', c.title,
        'status', c.status,
        'invite_code', c.invite_code,
        'conversation_id', c.conversation_id,
        'group_name', CASE WHEN conv.kind = 'group' THEN conv.title ELSE NULL END,
        'group_avatar_url', CASE WHEN conv.kind = 'group' THEN conv.avatar_url ELSE NULL END,
        'scheduled_for', c.scheduled_for,
        'started_at', c.started_at,
        'ended_at', c.ended_at,
        'created_at', c.created_at,
        'my_status', my_cp.status,
        'my_role', my_cp.role,
        'participants', COALESCE((
          SELECT jsonb_agg(jsonb_build_object(
            'user_id', cp.user_id,
            'role', cp.role,
            'status', cp.status,
            'display_name', p.display_name,
            'handle', p.handle,
            'avatar_url', p.avatar_url,
            'avatar_shape', coalesce(p.avatar_shape, 'circle'),
            'account_tier', p.account_tier
          ))
          FROM public.call_participants cp
          JOIN public.profiles p ON p.id = cp.user_id
          WHERE cp.call_id = c.id
        ), '[]'::jsonb)
      ) AS row_json
    FROM public.calls c
    JOIN public.call_participants my_cp ON my_cp.call_id = c.id AND my_cp.user_id = auth.uid()
    LEFT JOIN public.conversations conv ON conv.id = c.conversation_id
    ORDER BY c.created_at DESC
    LIMIT 60
  ) sub;
$function$;
