-- v37: Spaces lifecycle (live, scheduled, ended + linked Pulse post cards, reminders, participants) and bulletproof normalized community join/leave RPCs

-- 1. Bulletproof normalized community join / leave RPCs
CREATE OR REPLACE FUNCTION public.join_community(p_slug text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_norm text;
  v_slug text;
  v_count integer;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  v_norm := 'k/' || regexp_replace(lower(btrim(coalesce(p_slug, ''))), '^k/', '');
  SELECT slug INTO v_slug
  FROM public.communities
  WHERE lower(slug) = v_norm
  LIMIT 1;

  IF v_slug IS NULL THEN
    RAISE EXCEPTION 'Community not found';
  END IF;

  INSERT INTO public.community_members (community_slug, user_id, role)
  VALUES (v_slug, v_uid, 'member')
  ON CONFLICT (community_slug, user_id) DO NOTHING;

  SELECT count(*)::integer INTO v_count
  FROM public.community_members
  WHERE community_slug = v_slug;

  UPDATE public.communities
  SET members_count = v_count, updated_at = now()
  WHERE slug = v_slug;

  RETURN jsonb_build_object(
    'ok', true,
    'slug', v_slug,
    'members_count', v_count,
    'joined', true
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.leave_community(p_slug text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_norm text;
  v_slug text;
  v_count integer;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  v_norm := 'k/' || regexp_replace(lower(btrim(coalesce(p_slug, ''))), '^k/', '');
  SELECT slug INTO v_slug
  FROM public.communities
  WHERE lower(slug) = v_norm
  LIMIT 1;

  IF v_slug IS NULL THEN
    v_slug := v_norm;
  END IF;

  DELETE FROM public.community_members
  WHERE community_slug = v_slug AND user_id = v_uid;

  SELECT count(*)::integer INTO v_count
  FROM public.community_members
  WHERE community_slug = v_slug;

  UPDATE public.communities
  SET members_count = v_count, updated_at = now()
  WHERE slug = v_slug;

  RETURN jsonb_build_object(
    'ok', true,
    'slug', v_slug,
    'members_count', v_count,
    'joined', false
  );
END;
$function$;

REVOKE EXECUTE ON FUNCTION public.join_community(text) FROM PUBLIC;
REVOKE EXECUTE ON FUNCTION public.leave_community(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.join_community(text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.leave_community(text) TO authenticated;

-- 2. Spaces lifecycle columns & linked Pulse post column
ALTER TABLE public.audio_spaces
  ADD COLUMN IF NOT EXISTS status text NOT NULL DEFAULT 'live'
    CHECK (status IN ('scheduled', 'live', 'ended'));

ALTER TABLE public.audio_spaces
  ADD COLUMN IF NOT EXISTS scheduled_for timestamptz;

ALTER TABLE public.audio_spaces
  ADD COLUMN IF NOT EXISTS record_space boolean NOT NULL DEFAULT false;

ALTER TABLE public.audio_spaces
  ADD COLUMN IF NOT EXISTS peak_listeners integer NOT NULL DEFAULT 1;

ALTER TABLE public.audio_spaces
  ADD COLUMN IF NOT EXISTS reminders_count integer NOT NULL DEFAULT 0;

ALTER TABLE public.audio_spaces
  ADD COLUMN IF NOT EXISTS post_id uuid REFERENCES public.posts(id) ON DELETE SET NULL;

UPDATE public.audio_spaces
SET status = CASE
      WHEN ended_at IS NOT NULL OR NOT is_live THEN 'ended'
      ELSE 'live'
    END,
    peak_listeners = GREATEST(peak_listeners, listeners_count, 1);

CREATE INDEX IF NOT EXISTS idx_audio_spaces_status_time
  ON public.audio_spaces (status, scheduled_for DESC, started_at DESC);

CREATE INDEX IF NOT EXISTS idx_audio_spaces_host_id
  ON public.audio_spaces (host_id);

ALTER TABLE public.posts
  ADD COLUMN IF NOT EXISTS space_id uuid REFERENCES public.audio_spaces(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_posts_space_id
  ON public.posts (space_id)
  WHERE space_id IS NOT NULL;

-- 3. Reminders & Participants tables with strict RLS
CREATE TABLE IF NOT EXISTS public.space_reminders (
  space_id uuid NOT NULL REFERENCES public.audio_spaces(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (space_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_space_reminders_user
  ON public.space_reminders (user_id);

ALTER TABLE public.space_reminders ENABLE ROW LEVEL SECURITY;
GRANT SELECT, INSERT, DELETE ON public.space_reminders TO authenticated;

DROP POLICY IF EXISTS space_reminders_select_own ON public.space_reminders;
CREATE POLICY space_reminders_select_own ON public.space_reminders
  FOR SELECT TO authenticated
  USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS space_reminders_insert_own ON public.space_reminders;
CREATE POLICY space_reminders_insert_own ON public.space_reminders
  FOR INSERT TO authenticated
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS space_reminders_delete_own ON public.space_reminders;
CREATE POLICY space_reminders_delete_own ON public.space_reminders
  FOR DELETE TO authenticated
  USING ((SELECT auth.uid()) = user_id);

CREATE TABLE IF NOT EXISTS public.space_participants (
  space_id uuid NOT NULL REFERENCES public.audio_spaces(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  role text NOT NULL DEFAULT 'listener'
    CHECK (role IN ('host', 'cohost', 'speaker', 'listener')),
  hand_raised boolean NOT NULL DEFAULT false,
  is_muted boolean NOT NULL DEFAULT true,
  joined_at timestamptz NOT NULL DEFAULT now(),
  left_at timestamptz,
  PRIMARY KEY (space_id, user_id)
);

ALTER TABLE public.space_participants
  ADD COLUMN IF NOT EXISTS hand_raised boolean NOT NULL DEFAULT false;

ALTER TABLE public.space_participants
  ADD COLUMN IF NOT EXISTS is_muted boolean NOT NULL DEFAULT true;

ALTER TABLE public.space_participants
  ADD COLUMN IF NOT EXISTS left_at timestamptz;

CREATE INDEX IF NOT EXISTS idx_space_participants_space_active
  ON public.space_participants (space_id)
  WHERE left_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_space_participants_user
  ON public.space_participants (user_id);

ALTER TABLE public.space_participants ENABLE ROW LEVEL SECURITY;
GRANT SELECT ON public.space_participants TO anon, authenticated;
GRANT INSERT, UPDATE, DELETE ON public.space_participants TO authenticated;

DROP POLICY IF EXISTS space_participants_select_all ON public.space_participants;
CREATE POLICY space_participants_select_all ON public.space_participants
  FOR SELECT TO anon, authenticated
  USING (true);

DROP POLICY IF EXISTS space_participants_insert_own ON public.space_participants;
CREATE POLICY space_participants_insert_own ON public.space_participants
  FOR INSERT TO authenticated
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS space_participants_update_own ON public.space_participants;
CREATE POLICY space_participants_update_own ON public.space_participants
  FOR UPDATE TO authenticated
  USING ((SELECT auth.uid()) = user_id)
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS space_participants_delete_own ON public.space_participants;
CREATE POLICY space_participants_delete_own ON public.space_participants
  FOR DELETE TO authenticated
  USING ((SELECT auth.uid()) = user_id);

-- 4. Update live space notification trigger to respect live vs scheduled status
CREATE OR REPLACE FUNCTION private.trg_notify_live_space()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_host_name text;
  v_action text;
  v_rec record;
BEGIN
  SELECT coalesce(NULLIF(display_name, ''), handle, 'Someone') INTO v_host_name
  FROM public.profiles WHERE id = NEW.host_id;

  IF NEW.status = 'scheduled' THEN
    v_action := v_host_name || ' scheduled a Space';
  ELSIF NEW.status = 'live' AND NEW.is_live THEN
    v_action := v_host_name || ' started a Live Space';
  ELSE
    RETURN NEW;
  END IF;

  FOR v_rec IN
    SELECT DISTINCT uid
    FROM (
      SELECT subscriber_id AS uid
      FROM public.post_notification_subscriptions
      WHERE author_id = NEW.host_id
        AND mode IN ('all_posts', 'all_posts_and_replies', 'live_only')
      UNION
      SELECT follower_id AS uid
      FROM public.follows
      WHERE followee_id = NEW.host_id
    ) s
    WHERE s.uid <> NEW.host_id
    LIMIT 300
  LOOP
    PERFORM private.enqueue_kruz_notification(
      v_rec.uid,
      NEW.host_id,
      'live',
      v_action,
      left(coalesce(NEW.title, 'Join on Kruz'), 110),
      'pulse',
      NEW.post_id,
      'kruz_social'
    );
  END LOOP;

  RETURN NEW;
END;
$function$;

-- 5. Spaces Lifecycle RPCs
CREATE OR REPLACE FUNCTION public.create_space(
  p_title text,
  p_topic text DEFAULT 'General',
  p_campus text DEFAULT 'ALL',
  p_scheduled_for timestamptz DEFAULT NULL,
  p_record_space boolean DEFAULT false,
  p_post_body text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean_title text;
  v_clean_topic text;
  v_clean_campus text;
  v_status text;
  v_sched timestamptz;
  v_space public.audio_spaces%rowtype;
  v_post_id uuid;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  v_clean_title := left(btrim(coalesce(p_title, '')), 120);
  IF char_length(v_clean_title) < 2 THEN
    RAISE EXCEPTION 'Space title is required';
  END IF;

  v_clean_topic := left(coalesce(nullif(btrim(p_topic), ''), 'General'), 40);
  v_clean_campus := left(coalesce(nullif(btrim(p_campus), ''), 'ALL'), 24);

  IF p_scheduled_for IS NOT NULL AND p_scheduled_for > now() + interval '1 minute' THEN
    v_status := 'scheduled';
    v_sched := p_scheduled_for;
  ELSE
    v_status := 'live';
    v_sched := NULL;
  END IF;

  INSERT INTO public.audio_spaces (
    host_id, title, topic, campus, status, is_live,
    scheduled_for, started_at, record_space,
    listeners_count, peak_listeners, reminders_count
  )
  VALUES (
    v_uid,
    v_clean_title,
    v_clean_topic,
    v_clean_campus,
    v_status,
    (v_status = 'live'),
    v_sched,
    coalesce(v_sched, now()),
    coalesce(p_record_space, false),
    CASE WHEN v_status = 'live' THEN 1 ELSE 0 END,
    CASE WHEN v_status = 'live' THEN 1 ELSE 0 END,
    0
  )
  RETURNING * INTO v_space;

  IF v_status = 'live' THEN
    INSERT INTO public.space_participants (space_id, user_id, role, is_muted, joined_at, left_at)
    VALUES (v_space.id, v_uid, 'host', false, now(), NULL)
    ON CONFLICT (space_id, user_id) DO UPDATE
      SET role = 'host', is_muted = false, left_at = NULL, joined_at = now();
  END IF;

  INSERT INTO public.posts (
    author_id, kind, campus, topic, body, space_id
  )
  VALUES (
    v_uid,
    'pulse',
    v_clean_campus,
    v_clean_topic,
    coalesce(btrim(p_post_body), ''),
    v_space.id
  )
  RETURNING id INTO v_post_id;

  UPDATE public.audio_spaces
  SET post_id = v_post_id
  WHERE id = v_space.id
  RETURNING * INTO v_space;

  RETURN to_jsonb(v_space) || jsonb_build_object('post_id', v_post_id);
END;
$function$;

CREATE OR REPLACE FUNCTION public.start_scheduled_space(p_space_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_space public.audio_spaces%rowtype;
  v_host_name text;
  v_rec record;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_space FROM public.audio_spaces WHERE id = p_space_id;
  IF v_space.id IS NULL THEN
    RAISE EXCEPTION 'Space not found';
  END IF;
  IF v_space.host_id <> v_uid THEN
    RAISE EXCEPTION 'Only the host can start this Space';
  END IF;

  UPDATE public.audio_spaces
  SET status = 'live',
      is_live = true,
      started_at = now(),
      ended_at = NULL,
      listeners_count = GREATEST(listeners_count, 1),
      peak_listeners = GREATEST(peak_listeners, 1)
  WHERE id = p_space_id
  RETURNING * INTO v_space;

  INSERT INTO public.space_participants (space_id, user_id, role, is_muted, joined_at, left_at)
  VALUES (p_space_id, v_uid, 'host', false, now(), NULL)
  ON CONFLICT (space_id, user_id) DO UPDATE
    SET role = 'host', is_muted = false, left_at = NULL, joined_at = now();

  SELECT coalesce(NULLIF(display_name, ''), handle, 'Someone') INTO v_host_name
  FROM public.profiles WHERE id = v_uid;

  FOR v_rec IN
    SELECT DISTINCT uid
    FROM (
      SELECT user_id AS uid FROM public.space_reminders WHERE space_id = p_space_id
      UNION
      SELECT subscriber_id AS uid FROM public.post_notification_subscriptions
        WHERE author_id = v_uid AND mode IN ('all_posts', 'all_posts_and_replies', 'live_only')
      UNION
      SELECT follower_id AS uid FROM public.follows WHERE followee_id = v_uid
    ) s
    WHERE s.uid <> v_uid
    LIMIT 300
  LOOP
    PERFORM private.enqueue_kruz_notification(
      v_rec.uid,
      v_uid,
      'live',
      v_host_name || ' is now LIVE',
      left(coalesce(v_space.title, 'Join live now'), 110),
      'pulse',
      v_space.post_id,
      'kruz_social'
    );
  END LOOP;

  RETURN to_jsonb(v_space);
END;
$function$;

CREATE OR REPLACE FUNCTION public.end_space(p_space_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_space public.audio_spaces%rowtype;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_space FROM public.audio_spaces WHERE id = p_space_id;
  IF v_space.id IS NULL THEN
    RAISE EXCEPTION 'Space not found';
  END IF;
  IF v_space.host_id <> v_uid THEN
    RAISE EXCEPTION 'Only the host can end this Space';
  END IF;

  UPDATE public.audio_spaces
  SET status = 'ended',
      is_live = false,
      ended_at = now()
  WHERE id = p_space_id
  RETURNING * INTO v_space;

  UPDATE public.space_participants
  SET left_at = now()
  WHERE space_id = p_space_id AND left_at IS NULL;

  RETURN to_jsonb(v_space);
END;
$function$;

CREATE OR REPLACE FUNCTION public.join_space(p_space_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_space public.audio_spaces%rowtype;
  v_count integer;
  v_peak integer;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_space FROM public.audio_spaces WHERE id = p_space_id;
  IF v_space.id IS NULL THEN
    RAISE EXCEPTION 'Space not found';
  END IF;

  INSERT INTO public.space_participants (space_id, user_id, role, is_muted, joined_at, left_at)
  VALUES (
    p_space_id,
    v_uid,
    CASE WHEN v_space.host_id = v_uid THEN 'host' ELSE 'listener' END,
    (v_space.host_id <> v_uid),
    now(),
    NULL
  )
  ON CONFLICT (space_id, user_id) DO UPDATE
    SET left_at = NULL,
        joined_at = now(),
        role = CASE WHEN v_space.host_id = v_uid THEN 'host' ELSE public.space_participants.role END;

  SELECT count(*)::integer INTO v_count
  FROM public.space_participants
  WHERE space_id = p_space_id AND left_at IS NULL;

  v_count := GREATEST(v_count, 1);
  v_peak := GREATEST(coalesce(v_space.peak_listeners, 1), v_count);

  UPDATE public.audio_spaces
  SET listeners_count = v_count,
      peak_listeners = v_peak
  WHERE id = p_space_id;

  RETURN jsonb_build_object(
    'ok', true,
    'space_id', p_space_id,
    'listeners_count', v_count,
    'peak_listeners', v_peak
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.leave_space(p_space_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_count integer;
  v_peak integer;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  UPDATE public.space_participants
  SET left_at = now()
  WHERE space_id = p_space_id AND user_id = v_uid AND left_at IS NULL;

  SELECT count(*)::integer INTO v_count
  FROM public.space_participants
  WHERE space_id = p_space_id AND left_at IS NULL;

  UPDATE public.audio_spaces
  SET listeners_count = v_count
  WHERE id = p_space_id
  RETURNING peak_listeners INTO v_peak;

  RETURN jsonb_build_object(
    'ok', true,
    'space_id', p_space_id,
    'listeners_count', v_count,
    'peak_listeners', coalesce(v_peak, v_count)
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.toggle_space_reminder(p_space_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_exists boolean;
  v_count integer;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT EXISTS (
    SELECT 1 FROM public.space_reminders
    WHERE space_id = p_space_id AND user_id = v_uid
  ) INTO v_exists;

  IF v_exists THEN
    DELETE FROM public.space_reminders
    WHERE space_id = p_space_id AND user_id = v_uid;
  ELSE
    INSERT INTO public.space_reminders (space_id, user_id)
    VALUES (p_space_id, v_uid)
    ON CONFLICT (space_id, user_id) DO NOTHING;
  END IF;

  SELECT count(*)::integer INTO v_count
  FROM public.space_reminders
  WHERE space_id = p_space_id;

  UPDATE public.audio_spaces
  SET reminders_count = v_count
  WHERE id = p_space_id;

  RETURN jsonb_build_object(
    'ok', true,
    'space_id', p_space_id,
    'reminded', NOT v_exists,
    'reminders_count', v_count
  );
END;
$function$;

REVOKE EXECUTE ON FUNCTION public.create_space(text, text, text, timestamptz, boolean, text) FROM PUBLIC;
REVOKE EXECUTE ON FUNCTION public.start_scheduled_space(uuid) FROM PUBLIC;
REVOKE EXECUTE ON FUNCTION public.end_space(uuid) FROM PUBLIC;
REVOKE EXECUTE ON FUNCTION public.join_space(uuid) FROM PUBLIC;
REVOKE EXECUTE ON FUNCTION public.leave_space(uuid) FROM PUBLIC;
REVOKE EXECUTE ON FUNCTION public.toggle_space_reminder(uuid) FROM PUBLIC;

GRANT EXECUTE ON FUNCTION public.create_space(text, text, text, timestamptz, boolean, text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.start_scheduled_space(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.end_space(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.join_space(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.leave_space(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.toggle_space_reminder(uuid) TO authenticated;
