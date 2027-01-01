-- v100: World Chat hidden admins & silent joins, per-user group join alerts,
-- and Discord-style per-member slow mode (10s..300s / 5m, admins exempt) across all groups.

ALTER TABLE public.conversation_members
  ADD COLUMN IF NOT EXISTS notify_member_joins boolean NOT NULL DEFAULT true;

ALTER TABLE public.conversations
  DROP CONSTRAINT IF EXISTS chk_conversations_slow_mode;

ALTER TABLE public.conversations
  ADD CONSTRAINT chk_conversations_slow_mode
  CHECK (slow_mode_seconds = 0 OR slow_mode_seconds = 5 OR (slow_mode_seconds >= 10 AND slow_mode_seconds <= 300));

-- Clean up any stale join notifications referencing The Square (World Chat)
DELETE FROM public.notifications n
WHERE n.kind = 'group_join'
  AND (
    n.target_conversation_id IN (SELECT id FROM public.conversations WHERE coalesce(is_global_square, false) = true)
    OR (n.metadata->>'conversation_id') IN (SELECT id::text FROM public.conversations WHERE coalesce(is_global_square, false) = true)
    OR coalesce(n.title, '') ILIKE '%the square%'
  );

-- Update group join notification trigger:
-- 1. Never notify for World Chat (is_global_square = true).
-- 2. Respect per-user notify_member_joins, muted, and snoozed_until preferences.
CREATE OR REPLACE FUNCTION private.trg_notify_group_join()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_kind text;
  v_is_square boolean := false;
  v_title text;
  v_creator_id uuid;
  v_actor_name text;
  v_rec record;
BEGIN
  SELECT kind, coalesce(is_global_square, false), coalesce(nullif(title, ''), 'your group'), created_by
    INTO v_kind, v_is_square, v_title, v_creator_id
    FROM public.conversations
   WHERE id = NEW.conversation_id;

  IF v_kind <> 'group' OR v_is_square THEN
    RETURN NEW;
  END IF;

  SELECT coalesce(nullif(display_name, ''), handle, 'Someone')
    INTO v_actor_name
    FROM public.profiles
   WHERE id = NEW.user_id;

  FOR v_rec IN
    SELECT DISTINCT admins.uid
    FROM (
      SELECT v_creator_id AS uid WHERE v_creator_id IS NOT NULL
      UNION
      SELECT cm.user_id AS uid
      FROM public.conversation_members cm
      WHERE cm.conversation_id = NEW.conversation_id
        AND lower(coalesce(cm.role, 'member')) IN ('owner', 'admin')
    ) admins
    LEFT JOIN public.conversation_members pref
      ON pref.conversation_id = NEW.conversation_id
     AND pref.user_id = admins.uid
    WHERE admins.uid <> NEW.user_id
      AND coalesce(pref.notify_member_joins, true) = true
      AND coalesce(pref.muted, false) = false
      AND (pref.snoozed_until IS NULL OR pref.snoozed_until <= now())
  LOOP
    PERFORM private.enqueue_kruz_notification(
      v_rec.uid,
      NEW.user_id,
      'group_join',
      v_actor_name || ' joined ' || v_title,
      'New group member',
      'chat',
      NULL,
      'kruz_messages',
      jsonb_build_object('conversation_id', NEW.conversation_id)
    );
  END LOOP;
  RETURN NEW;
END;
$function$;

-- Suppress inline "joined" system messages for World Chat (is_global_square = true)
CREATE OR REPLACE FUNCTION public.join_group_chat(p_conversation_id uuid DEFAULT NULL::uuid, p_invite_code text DEFAULT NULL::text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_row public.conversations%rowtype;
  v_inserted boolean := false;
  v_count integer;
  v_actor text;
  v_via_code boolean := nullif(btrim(coalesce(p_invite_code, '')), '') IS NOT NULL;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;

  IF v_via_code THEN
    SELECT * INTO v_row FROM public.conversations
    WHERE kind = 'group' AND upper(invite_code) = upper(btrim(p_invite_code));
    IF NOT FOUND THEN RAISE EXCEPTION 'Invalid group invite code'; END IF;
  ELSIF p_conversation_id IS NOT NULL THEN
    SELECT * INTO v_row FROM public.conversations
    WHERE id = p_conversation_id AND kind = 'group' AND is_public = true;
    IF NOT FOUND THEN RAISE EXCEPTION 'Group not found or invite required'; END IF;
  ELSE
    RAISE EXCEPTION 'Provide a group ID or invite code';
  END IF;

  INSERT INTO public.conversation_members (conversation_id, user_id, role, unread_count)
  VALUES (v_row.id, v_uid, 'member', 0)
  ON CONFLICT (conversation_id, user_id) DO NOTHING
  RETURNING true INTO v_inserted;

  SELECT count(*)::integer INTO v_count FROM public.conversation_members WHERE conversation_id = v_row.id;
  UPDATE public.conversations SET members_count = v_count, updated_at = now() WHERE id = v_row.id
  RETURNING * INTO v_row;

  IF coalesce(v_inserted, false) AND NOT coalesce(v_row.is_global_square, false) THEN
    SELECT coalesce(nullif(btrim(display_name), ''), nullif(btrim(handle), ''), 'Member')
    INTO v_actor
    FROM public.profiles WHERE id = v_uid;

    INSERT INTO public.messages (conversation_id, sender_id, body, media_type, status)
    VALUES (
      v_row.id,
      v_uid,
      coalesce(v_actor, 'Member') || CASE WHEN v_via_code THEN ' joined using an invite link' ELSE ' joined the group' END,
      'system',
      'seen'
    );
  END IF;

  RETURN to_jsonb(v_row) || jsonb_build_object(
    'is_admin', (v_row.created_by = v_uid) OR EXISTS (
      SELECT 1 FROM public.conversation_members WHERE conversation_id = v_row.id AND user_id = v_uid AND role IN ('owner', 'admin')
    )
  );
END;
$function$;

-- Per-user preference to toggle new member join notifications in non-Square groups
CREATE OR REPLACE FUNCTION public.set_group_join_notifications(p_conversation_id uuid, p_enabled boolean)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_conv public.conversations%rowtype;
  v_updated integer := 0;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_conv
  FROM public.conversations
  WHERE id = p_conversation_id AND kind = 'group';

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Group not found';
  END IF;

  IF coalesce(v_conv.is_global_square, false) THEN
    RETURN jsonb_build_object('ok', true, 'notify_member_joins', false);
  END IF;

  UPDATE public.conversation_members
  SET notify_member_joins = coalesce(p_enabled, true)
  WHERE conversation_id = p_conversation_id
    AND user_id = v_uid;

  GET DIAGNOSTICS v_updated = ROW_COUNT;
  IF v_updated = 0 THEN
    RAISE EXCEPTION 'You are not a member of this group';
  END IF;

  RETURN jsonb_build_object('ok', true, 'notify_member_joins', coalesce(p_enabled, true));
END;
$function$;

REVOKE ALL ON FUNCTION public.set_group_join_notifications(uuid, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.set_group_join_notifications(uuid, boolean) TO authenticated;

-- Generalize slow mode enforcement across ALL group chats (admins strictly exempt)
CREATE OR REPLACE FUNCTION private.trg_enforce_square_moderation()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_conv public.conversations%ROWTYPE;
  v_role text;
  v_muted_until timestamptz;
  v_is_admin boolean := false;
  v_is_square_staff boolean := false;
  v_last_msg_at timestamptz;
  v_elapsed numeric;
  v_remaining integer;
BEGIN
  IF coalesce(NEW.media_type, '') = 'system' THEN
    RETURN NEW;
  END IF;

  SELECT * INTO v_conv
    FROM public.conversations
   WHERE id = NEW.conversation_id;

  IF NOT FOUND OR v_conv.kind <> 'group' THEN
    RETURN NEW;
  END IF;

  SELECT role, muted_until INTO v_role, v_muted_until
    FROM public.conversation_members
   WHERE conversation_id = NEW.conversation_id
     AND user_id = NEW.sender_id;

  v_is_admin := (
    private.is_kruz_admin()
    OR v_conv.created_by = NEW.sender_id
    OR lower(coalesce(v_role, 'member')) IN ('owner', 'admin')
  );

  IF coalesce(v_conv.is_global_square, false) THEN
    v_is_square_staff := v_is_admin OR lower(coalesce(v_role, 'member')) = 'mod';
    IF v_is_square_staff THEN
      RETURN NEW;
    END IF;

    IF EXISTS (
      SELECT 1 FROM public.conversation_bans b
       WHERE b.conversation_id = NEW.conversation_id
         AND b.user_id = NEW.sender_id
    ) THEN
      RAISE EXCEPTION 'square_banned: You have been removed from The Square.';
    END IF;

    IF coalesce(v_conv.is_read_only, false) THEN
      RAISE EXCEPTION 'square_read_only: The Square is currently read-only.';
    END IF;

    IF v_muted_until IS NOT NULL AND v_muted_until > now() THEN
      RAISE EXCEPTION 'square_muted: You are timed out until %',
        to_char(v_muted_until AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"');
    END IF;
  ELSE
    IF v_is_admin THEN
      RETURN NEW;
    END IF;
  END IF;

  IF coalesce(v_conv.slow_mode_seconds, 0) > 0 THEN
    SELECT m.created_at INTO v_last_msg_at
      FROM public.messages m
     WHERE m.conversation_id = NEW.conversation_id
       AND m.sender_id = NEW.sender_id
       AND m.unsent_at IS NULL
       AND coalesce(m.media_type, '') <> 'system'
     ORDER BY m.created_at DESC
     LIMIT 1;

    IF v_last_msg_at IS NOT NULL THEN
      v_elapsed := EXTRACT(EPOCH FROM (now() - v_last_msg_at));
      IF v_elapsed < v_conv.slow_mode_seconds THEN
        v_remaining := GREATEST(1, CEIL(v_conv.slow_mode_seconds - v_elapsed)::integer);
        IF coalesce(v_conv.is_global_square, false) THEN
          RAISE EXCEPTION 'square_slow_mode: Wait %s before sending another message.', v_remaining;
        ELSE
          RAISE EXCEPTION 'group_slow_mode: Wait %s before sending another message.', v_remaining;
        END IF;
      END IF;
    END IF;
  END IF;

  RETURN NEW;
END;
$function$;

-- Group admin RPC to enable/change/disable per-member slow mode (0 = off, 10..300 seconds)
CREATE OR REPLACE FUNCTION public.set_group_slow_mode(p_conversation_id uuid, p_seconds integer)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_conv public.conversations%rowtype;
  v_is_admin boolean := false;
  v_label text;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_conv
  FROM public.conversations
  WHERE id = p_conversation_id AND kind = 'group';

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Group not found';
  END IF;

  v_is_admin := (
    private.is_kruz_admin()
    OR v_conv.created_by = v_uid
    OR EXISTS (
      SELECT 1 FROM public.conversation_members cm
      WHERE cm.conversation_id = p_conversation_id
        AND cm.user_id = v_uid
        AND lower(coalesce(cm.role, 'member')) IN ('owner', 'admin')
    )
  );

  IF NOT v_is_admin THEN
    RAISE EXCEPTION 'Only group admins can update slow mode';
  END IF;

  IF p_seconds IS NULL OR (p_seconds <> 0 AND (p_seconds < 10 OR p_seconds > 300)) THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Slow mode must be Off (0) or between 10 seconds and 5 minutes (300s).');
  END IF;

  UPDATE public.conversations
  SET slow_mode_seconds = p_seconds,
      updated_at = now()
  WHERE id = p_conversation_id
  RETURNING * INTO v_conv;

  IF NOT coalesce(v_conv.is_global_square, false) THEN
    v_label := CASE
      WHEN p_seconds = 0 THEN 'Slow mode turned off'
      WHEN p_seconds % 60 = 0 THEN 'Slow mode set to ' || (p_seconds / 60)::text || 'm per member'
      ELSE 'Slow mode set to ' || p_seconds::text || 's per member'
    END;
    INSERT INTO public.messages (conversation_id, sender_id, body, media_type, status)
    VALUES (p_conversation_id, v_uid, v_label, 'system', 'seen');
  END IF;

  RETURN jsonb_build_object('ok', true, 'slow_mode_seconds', v_conv.slow_mode_seconds);
END;
$function$;

REVOKE ALL ON FUNCTION public.set_group_slow_mode(uuid, integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.set_group_slow_mode(uuid, integer) TO authenticated;

-- Update The Square settings RPC to accept 0, 5, or 10..300 seconds
CREATE OR REPLACE FUNCTION public.update_the_square_settings(
  p_title text DEFAULT NULL::text,
  p_description text DEFAULT NULL::text,
  p_avatar_url text DEFAULT NULL::text,
  p_slow_mode_seconds integer DEFAULT NULL::integer,
  p_is_read_only boolean DEFAULT NULL::boolean
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_conv public.conversations%ROWTYPE;
BEGIN
  SELECT * INTO v_conv FROM public.conversations WHERE is_global_square = true LIMIT 1;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'The Square has not been initialized.');
  END IF;

  IF NOT private.can_manage_square(v_conv.id, true) THEN
    RAISE EXCEPTION 'Only Square admins can update room settings';
  END IF;

  IF p_slow_mode_seconds IS NOT NULL AND p_slow_mode_seconds <> 0 AND p_slow_mode_seconds <> 5 AND (p_slow_mode_seconds < 10 OR p_slow_mode_seconds > 300) THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Slow mode must be Off (0), 5s, or between 10 and 300 seconds.');
  END IF;

  UPDATE public.conversations
     SET title = coalesce(nullif(left(btrim(p_title), 40), ''), title),
         description = CASE WHEN p_description IS NOT NULL THEN left(btrim(p_description), 240) ELSE description END,
         topic = CASE WHEN p_description IS NOT NULL THEN left(btrim(p_description), 120) ELSE topic END,
         avatar_url = CASE
           WHEN p_avatar_url IS NULL THEN avatar_url
           WHEN btrim(p_avatar_url) = '' THEN NULL
           WHEN btrim(p_avatar_url) ~* '^https?://' THEN left(btrim(p_avatar_url), 1024)
           ELSE avatar_url
         END,
         slow_mode_seconds = coalesce(p_slow_mode_seconds, slow_mode_seconds),
         is_read_only = coalesce(p_is_read_only, is_read_only),
         updated_at = now()
   WHERE id = v_conv.id
  RETURNING * INTO v_conv;

  IF private.is_kruz_admin() AND v_uid IS NOT NULL THEN
    INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
    VALUES (
      v_uid,
      coalesce((SELECT email FROM auth.users WHERE id = v_uid), 'admin@kruz'),
      'square_update_settings',
      'conversation',
      v_conv.id::text,
      jsonb_build_object(
        'title', v_conv.title,
        'slow_mode_seconds', v_conv.slow_mode_seconds,
        'is_read_only', v_conv.is_read_only
      )
    );
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'square', jsonb_build_object(
      'id', v_conv.id,
      'title', v_conv.title,
      'description', v_conv.description,
      'avatar_url', v_conv.avatar_url,
      'slow_mode_seconds', v_conv.slow_mode_seconds,
      'is_read_only', v_conv.is_read_only,
      'updated_at', v_conv.updated_at
    )
  );
END;
$function$;

-- Hide admins/creator completely in public World Chat (The Square) member list
CREATE OR REPLACE FUNCTION public.list_group_members(p_conversation_id uuid, p_limit integer DEFAULT 60)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_conv public.conversations%rowtype;
  v_is_member boolean := false;
BEGIN
  SELECT * INTO v_conv
  FROM public.conversations
  WHERE id = p_conversation_id AND kind = 'group';
  IF NOT FOUND THEN
    RETURN '[]'::jsonb;
  END IF;

  IF v_uid IS NOT NULL THEN
    SELECT exists (
      SELECT 1 FROM public.conversation_members
      WHERE conversation_id = p_conversation_id AND user_id = v_uid
    ) INTO v_is_member;
  END IF;

  IF NOT coalesce(v_conv.is_public, false) AND NOT v_is_member AND v_conv.created_by IS DISTINCT FROM v_uid THEN
    RAISE EXCEPTION 'Only members can view this private group roster';
  END IF;

  IF coalesce(v_conv.is_global_square, false) THEN
    RETURN (
      SELECT coalesce(jsonb_agg(row_to_json(t)), '[]'::jsonb)
      FROM (
        SELECT
          cm.user_id,
          'member'::text AS role,
          false AS is_creator,
          cm.joined_at,
          p.handle,
          p.display_name,
          p.avatar_url,
          p.avatar_shape,
          p.account_tier,
          p.affiliated_org,
          p.affiliated_org_avatar_url,
          p.campus
        FROM public.conversation_members cm
        JOIN public.profiles p ON p.id = cm.user_id
        WHERE cm.conversation_id = p_conversation_id
        ORDER BY cm.joined_at DESC
        LIMIT greatest(1, least(coalesce(p_limit, 60), 200))
      ) t
    );
  END IF;

  RETURN (
    SELECT coalesce(jsonb_agg(row_to_json(t)), '[]'::jsonb)
    FROM (
      SELECT
        cm.user_id,
        CASE WHEN v_conv.created_by = cm.user_id THEN 'owner' ELSE coalesce(nullif(cm.role, ''), 'member') END AS role,
        (v_conv.created_by = cm.user_id) AS is_creator,
        cm.joined_at,
        p.handle,
        p.display_name,
        p.avatar_url,
        p.avatar_shape,
        p.account_tier,
        p.affiliated_org,
        p.affiliated_org_avatar_url,
        p.campus
      FROM public.conversation_members cm
      JOIN public.profiles p ON p.id = cm.user_id
      WHERE cm.conversation_id = p_conversation_id
      ORDER BY
        CASE
          WHEN v_conv.created_by = cm.user_id THEN 0
          WHEN cm.role = 'owner' THEN 0
          WHEN cm.role = 'admin' THEN 1
          WHEN cm.role = 'mod' THEN 2
          WHEN cm.role = 'vip' THEN 3
          ELSE 4
        END,
        cm.joined_at ASC
      LIMIT greatest(1, least(coalesce(p_limit, 60), 200))
    ) t
  );
END;
$function$;

NOTIFY pgrst, 'reload schema';
