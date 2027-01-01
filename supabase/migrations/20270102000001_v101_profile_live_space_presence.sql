-- ============================================================================
-- v101: Live in a Space presence indicator on user profiles
-- ============================================================================

ALTER TABLE public.profiles
  ADD COLUMN IF NOT EXISTS show_live_space_on_profile boolean NOT NULL DEFAULT true;

-- Fast partial lookups for live Spaces and active participants
CREATE INDEX IF NOT EXISTS idx_audio_spaces_live_host
  ON public.audio_spaces (host_id)
  WHERE is_live = true AND status = 'live';

CREATE INDEX IF NOT EXISTS idx_space_participants_active_user
  ON public.space_participants (user_id, space_id)
  WHERE left_at IS NULL;

-- Returns active live Space metadata for a single profile (respecting privacy toggle for visitors).
CREATE OR REPLACE FUNCTION public.get_user_active_space(p_user_id uuid)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path TO ''
AS $$
  WITH target AS (
    SELECT p.id, p.show_live_space_on_profile
    FROM public.profiles p
    WHERE p.id = p_user_id
  ),
  candidates AS (
    -- Direct host match
    SELECT
      s.id AS space_id,
      s.title,
      s.topic,
      s.campus,
      s.listeners_count,
      s.host_id,
      s.started_at,
      'host'::text AS role,
      1 AS priority
    FROM public.audio_spaces s
    WHERE s.host_id = p_user_id
      AND s.is_live = true
      AND s.status = 'live'
    UNION ALL
    -- Active participant match
    SELECT
      s.id AS space_id,
      s.title,
      s.topic,
      s.campus,
      s.listeners_count,
      s.host_id,
      s.started_at,
      coalesce(sp.role, 'listener')::text AS role,
      CASE lower(coalesce(sp.role, 'listener'))
        WHEN 'host' THEN 1
        WHEN 'co_host' THEN 2
        WHEN 'cohost' THEN 2
        WHEN 'speaker' THEN 3
        ELSE 4
      END AS priority
    FROM public.space_participants sp
    JOIN public.audio_spaces s ON s.id = sp.space_id
    WHERE sp.user_id = p_user_id
      AND sp.left_at IS NULL
      AND s.is_live = true
      AND s.status = 'live'
  ),
  chosen AS (
    SELECT c.*
    FROM candidates c
    ORDER BY c.priority ASC, c.started_at DESC NULLS LAST
    LIMIT 1
  )
  SELECT jsonb_build_object(
    'space_id', ch.space_id,
    'title', ch.title,
    'topic', coalesce(ch.topic, ''),
    'campus', coalesce(ch.campus, 'ALL'),
    'listeners_count', greatest(coalesce(ch.listeners_count, 0), 0),
    'role', ch.role,
    'host_id', ch.host_id,
    'started_at', ch.started_at
  )
  FROM target t
  JOIN chosen ch ON true
  WHERE t.show_live_space_on_profile = true
     OR t.id = (SELECT auth.uid());
$$;

REVOKE ALL ON FUNCTION public.get_user_active_space(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.get_user_active_space(uuid) TO anon, authenticated;

-- Lists all currently live Space hosts/co-hosts/speakers who opt into showing live status on profile.
CREATE OR REPLACE FUNCTION public.list_live_space_users()
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path TO ''
AS $$
  WITH live_rows AS (
    SELECT DISTINCT ON (uid)
      uid AS user_id,
      space_id,
      title,
      role,
      listeners_count
    FROM (
      SELECT
        s.host_id AS uid,
        s.id AS space_id,
        s.title,
        'host'::text AS role,
        greatest(coalesce(s.listeners_count, 0), 0) AS listeners_count,
        1 AS prio,
        s.started_at
      FROM public.audio_spaces s
      WHERE s.is_live = true
        AND s.status = 'live'
      UNION ALL
      SELECT
        sp.user_id AS uid,
        s.id AS space_id,
        s.title,
        coalesce(sp.role, 'speaker')::text AS role,
        greatest(coalesce(s.listeners_count, 0), 0) AS listeners_count,
        CASE lower(coalesce(sp.role, 'listener'))
          WHEN 'host' THEN 1
          WHEN 'co_host' THEN 2
          WHEN 'cohost' THEN 2
          WHEN 'speaker' THEN 3
          ELSE 4
        END AS prio,
        s.started_at
      FROM public.space_participants sp
      JOIN public.audio_spaces s ON s.id = sp.space_id
      WHERE sp.left_at IS NULL
        AND s.is_live = true
        AND s.status = 'live'
        AND lower(coalesce(sp.role, 'listener')) IN ('host', 'co_host', 'cohost', 'speaker')
    ) x
    ORDER BY uid, prio ASC, started_at DESC NULLS LAST
  )
  SELECT coalesce(
    jsonb_agg(
      jsonb_build_object(
        'user_id', lr.user_id,
        'space_id', lr.space_id,
        'title', lr.title,
        'role', lr.role,
        'listeners_count', lr.listeners_count
      )
    ),
    '[]'::jsonb
  )
  FROM live_rows lr
  JOIN public.profiles p ON p.id = lr.user_id
  WHERE coalesce(p.show_live_space_on_profile, true) = true;
$$;

REVOKE ALL ON FUNCTION public.list_live_space_users() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_live_space_users() TO anon, authenticated;
