-- v80: Profile Replies thread view (list_profile_replies), X-style Account & Per-Post Analytics
-- (post_analytics_events, record_post_analytics_event, fetch_post_analytics, upgraded fetch_my_analytics),
-- and Reddit-style Community Post Flairs / Tags (community_flairs, require_post_flair, CRUD RPCs, trigger).

-- ═════════════════════════════════════════════════════════════════════════════
-- 1. POST ANALYTICS EVENTS & ROLLUP COLUMNS
-- ═════════════════════════════════════════════════════════════════════════════
ALTER TABLE public.posts
  ADD COLUMN IF NOT EXISTS detail_expands_count integer NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS profile_visits_count integer NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS link_clicks_count integer NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS follows_from_post_count integer NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS public.post_analytics_events (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  post_id uuid NOT NULL REFERENCES public.posts(id) ON DELETE CASCADE,
  actor_id uuid NULL REFERENCES public.profiles(id) ON DELETE SET NULL,
  event_kind text NOT NULL CHECK (event_kind IN ('detail_expand', 'profile_visit', 'link_click', 'follow')),
  event_day date NOT NULL DEFAULT (now() AT TIME ZONE 'UTC')::date,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_post_analytics_events_unique_actor
  ON public.post_analytics_events (post_id, actor_id, event_kind, event_day)
  WHERE actor_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_post_analytics_events_post_created
  ON public.post_analytics_events (post_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_post_analytics_events_actor_id
  ON public.post_analytics_events (actor_id)
  WHERE actor_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_profile_visits_profile_visited
  ON public.profile_visits (profile_id, visited_at DESC);

CREATE INDEX IF NOT EXISTS idx_post_qualified_views_post_created
  ON public.post_qualified_views (post_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_follows_followee_created
  ON public.follows (followee_id, created_at DESC);

ALTER TABLE public.post_analytics_events ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS post_analytics_events_owner_read ON public.post_analytics_events;
CREATE POLICY post_analytics_events_owner_read
  ON public.post_analytics_events
  FOR SELECT
  TO authenticated
  USING (
    EXISTS (
      SELECT 1
        FROM public.posts p
       WHERE p.id = post_analytics_events.post_id
         AND p.author_id = (SELECT auth.uid())
    )
  );

REVOKE ALL ON public.post_analytics_events FROM anon;
REVOKE INSERT, UPDATE, DELETE ON public.post_analytics_events FROM authenticated;
GRANT SELECT ON public.post_analytics_events TO authenticated;

CREATE OR REPLACE FUNCTION public.record_post_analytics_event(
  p_post_id uuid,
  p_kind text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_kind text := lower(btrim(coalesce(p_kind, '')));
  v_author_id uuid;
  v_deleted_at timestamptz;
  v_inserted_id uuid;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'unauthenticated');
  END IF;

  IF p_post_id IS NULL OR v_kind NOT IN ('detail_expand', 'profile_visit', 'link_click', 'follow') THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'invalid_input');
  END IF;

  SELECT author_id, deleted_at
    INTO v_author_id, v_deleted_at
    FROM public.posts
   WHERE id = p_post_id;

  IF NOT FOUND OR v_deleted_at IS NOT NULL THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'post_not_found');
  END IF;

  -- Never inflate post analytics with author's own interactions
  IF v_author_id = v_uid THEN
    RETURN jsonb_build_object('ok', true, 'recorded', false, 'reason', 'self_action');
  END IF;

  INSERT INTO public.post_analytics_events (post_id, actor_id, event_kind, event_day)
  VALUES (p_post_id, v_uid, v_kind, (now() AT TIME ZONE 'UTC')::date)
  ON CONFLICT (post_id, actor_id, event_kind, event_day) WHERE actor_id IS NOT NULL
  DO NOTHING
  RETURNING id INTO v_inserted_id;

  IF v_inserted_id IS NULL THEN
    RETURN jsonb_build_object('ok', true, 'recorded', false, 'reason', 'deduplicated');
  END IF;

  IF v_kind = 'detail_expand' THEN
    UPDATE public.posts SET detail_expands_count = detail_expands_count + 1 WHERE id = p_post_id;
  ELSIF v_kind = 'profile_visit' THEN
    UPDATE public.posts SET profile_visits_count = profile_visits_count + 1 WHERE id = p_post_id;
  ELSIF v_kind = 'link_click' THEN
    UPDATE public.posts SET link_clicks_count = link_clicks_count + 1 WHERE id = p_post_id;
  ELSIF v_kind = 'follow' THEN
    UPDATE public.posts SET follows_from_post_count = follows_from_post_count + 1 WHERE id = p_post_id;
  END IF;

  RETURN jsonb_build_object('ok', true, 'recorded', true, 'kind', v_kind);
END;
$function$;

REVOKE ALL ON FUNCTION public.record_post_analytics_event(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.record_post_analytics_event(uuid, text) TO authenticated, service_role;

-- ═════════════════════════════════════════════════════════════════════════════
-- 2. REDDIT-STYLE COMMUNITY POST FLAIRS / TAGS
-- ═════════════════════════════════════════════════════════════════════════════
ALTER TABLE public.communities
  ADD COLUMN IF NOT EXISTS require_post_flair boolean NOT NULL DEFAULT false;

CREATE TABLE IF NOT EXISTS public.community_flairs (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  community_slug text NOT NULL REFERENCES public.communities(slug) ON DELETE CASCADE,
  name text NOT NULL CHECK (char_length(btrim(name)) BETWEEN 1 AND 32),
  bg_color text NOT NULL DEFAULT '#FF4F04' CHECK (bg_color ~ '^#[0-9A-Fa-f]{6}$'),
  text_color text NOT NULL DEFAULT '#FFFFFF' CHECK (text_color ~ '^#[0-9A-Fa-f]{6}$'),
  emoji text NULL CHECK (emoji IS NULL OR char_length(emoji) <= 8),
  mod_only boolean NOT NULL DEFAULT false,
  sort_order integer NOT NULL DEFAULT 0,
  created_by uuid NULL REFERENCES public.profiles(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_community_flairs_unique_name
  ON public.community_flairs (lower(community_slug), lower(btrim(name)));

CREATE INDEX IF NOT EXISTS idx_community_flairs_comm_sort
  ON public.community_flairs (community_slug, sort_order ASC, created_at ASC);

CREATE INDEX IF NOT EXISTS idx_community_flairs_created_by
  ON public.community_flairs (created_by)
  WHERE created_by IS NOT NULL;

ALTER TABLE public.community_flairs ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS community_flairs_read ON public.community_flairs;
CREATE POLICY community_flairs_read
  ON public.community_flairs
  FOR SELECT
  TO anon, authenticated
  USING (true);

REVOKE INSERT, UPDATE, DELETE ON public.community_flairs FROM anon, authenticated;
GRANT SELECT ON public.community_flairs TO anon, authenticated;

ALTER TABLE public.posts
  ADD COLUMN IF NOT EXISTS flair_id uuid NULL REFERENCES public.community_flairs(id) ON DELETE SET NULL,
  ADD COLUMN IF NOT EXISTS flair_color text NULL,
  ADD COLUMN IF NOT EXISTS flair_text_color text NULL;

CREATE INDEX IF NOT EXISTS idx_posts_flair_id
  ON public.posts (flair_id)
  WHERE flair_id IS NOT NULL;

ALTER TABLE public.post_drafts
  ADD COLUMN IF NOT EXISTS flair_id uuid NULL REFERENCES public.community_flairs(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_post_drafts_flair_id
  ON public.post_drafts (flair_id)
  WHERE flair_id IS NOT NULL;

CREATE OR REPLACE FUNCTION private.is_community_mod(p_slug text, p_uid uuid)
RETURNS boolean
LANGUAGE sql
STABLE SECURITY DEFINER
SET search_path TO ''
AS $function$
  SELECT p_uid IS NOT NULL AND (
    EXISTS (
      SELECT 1 FROM public.communities c
       WHERE lower(c.slug) = lower(btrim(coalesce(p_slug, '')))
         AND c.creator_id = p_uid
    )
    OR EXISTS (
      SELECT 1 FROM public.community_members cm
       WHERE lower(cm.community_slug) = lower(btrim(coalesce(p_slug, '')))
         AND cm.user_id = p_uid
         AND cm.role IN ('owner', 'admin', 'mod')
    )
  );
$function$;

CREATE OR REPLACE FUNCTION private.seed_default_community_flairs(p_slug text, p_creator_id uuid DEFAULT NULL)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
BEGIN
  IF nullif(btrim(coalesce(p_slug, '')), '') IS NULL THEN
    RETURN;
  END IF;

  INSERT INTO public.community_flairs (community_slug, name, bg_color, text_color, emoji, mod_only, sort_order, created_by)
  VALUES
    (p_slug, 'Discussion', '#2563EB', '#FFFFFF', NULL, false, 10, p_creator_id),
    (p_slug, 'Showcase', '#16A34A', '#FFFFFF', NULL, false, 20, p_creator_id),
    (p_slug, 'Question', '#7C3AED', '#FFFFFF', NULL, false, 30, p_creator_id),
    (p_slug, 'Content Share', '#E11D48', '#FFFFFF', NULL, false, 40, p_creator_id),
    (p_slug, 'Announcement', '#FF4F04', '#FFFFFF', NULL, true, 50, p_creator_id)
  ON CONFLICT DO NOTHING;
END;
$function$;

REVOKE ALL ON FUNCTION private.is_community_mod(text, uuid) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION private.is_community_mod(text, uuid) TO service_role;

REVOKE ALL ON FUNCTION private.seed_default_community_flairs(text, uuid) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION private.seed_default_community_flairs(text, uuid) TO service_role;

-- Seed default flairs into existing communities that have zero tags
DO $$
DECLARE
  v_c record;
BEGIN
  FOR v_c IN
    SELECT c.slug, c.creator_id
      FROM public.communities c
     WHERE NOT EXISTS (
       SELECT 1 FROM public.community_flairs cf WHERE lower(cf.community_slug) = lower(c.slug)
     )
  LOOP
    PERFORM private.seed_default_community_flairs(v_c.slug, v_c.creator_id);
  END LOOP;
END $$;

CREATE OR REPLACE FUNCTION private.trg_posts_validate_community_flair()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_comm record;
  v_flair record;
  v_norm_slug text;
  v_clean_flair text;
  v_is_mod boolean;
  v_has_public_flairs boolean := false;
BEGIN
  IF coalesce(NEW.kind, '') <> 'squad' OR NEW.deleted_at IS NOT NULL OR coalesce(NEW.status, 'published') = 'draft' THEN
    RETURN NEW;
  END IF;

  v_norm_slug := btrim(coalesce(NEW.community_slug, ''));
  IF v_norm_slug = '' THEN
    RETURN NEW;
  END IF;

  SELECT slug, require_post_flair
    INTO v_comm
    FROM public.communities
   WHERE lower(slug) = lower(v_norm_slug)
   LIMIT 1;

  IF NOT FOUND THEN
    RETURN NEW;
  END IF;

  v_is_mod := private.is_community_mod(v_comm.slug, NEW.author_id);
  v_clean_flair := nullif(btrim(coalesce(NEW.flair, '')), '');

  IF NEW.flair_id IS NOT NULL THEN
    SELECT *
      INTO v_flair
      FROM public.community_flairs
     WHERE id = NEW.flair_id
       AND lower(community_slug) = lower(v_comm.slug)
     LIMIT 1;

    IF NOT FOUND THEN
      RAISE EXCEPTION 'Selected tag does not belong to %', v_comm.slug;
    END IF;

    IF v_flair.mod_only AND NOT v_is_mod THEN
      RAISE EXCEPTION 'The "%" tag is reserved for community moderators', v_flair.name;
    END IF;

    NEW.flair := v_flair.name;
    NEW.flair_id := v_flair.id;
    NEW.flair_color := v_flair.bg_color;
    NEW.flair_text_color := v_flair.text_color;
    RETURN NEW;
  END IF;

  IF v_clean_flair IS NOT NULL AND lower(v_clean_flair) <> 'null' THEN
    SELECT *
      INTO v_flair
      FROM public.community_flairs
     WHERE lower(community_slug) = lower(v_comm.slug)
       AND lower(btrim(name)) = lower(v_clean_flair)
     LIMIT 1;

    IF FOUND THEN
      IF v_flair.mod_only AND NOT v_is_mod THEN
        RAISE EXCEPTION 'The "%" tag is reserved for community moderators', v_flair.name;
      END IF;
      NEW.flair := v_flair.name;
      NEW.flair_id := v_flair.id;
      NEW.flair_color := v_flair.bg_color;
      NEW.flair_text_color := v_flair.text_color;
      RETURN NEW;
    END IF;
  END IF;

  -- Check if community requires a flair (exempt anonymous mask posts with no tag)
  IF coalesce(v_comm.require_post_flair, false) AND NOT coalesce(NEW.anonymous_mask, false) THEN
    SELECT EXISTS (
      SELECT 1 FROM public.community_flairs
       WHERE lower(community_slug) = lower(v_comm.slug)
         AND (NOT mod_only OR v_is_mod)
    ) INTO v_has_public_flairs;

    IF v_has_public_flairs THEN
      RAISE EXCEPTION 'Please select a post tag required by %', v_comm.slug;
    END IF;
  END IF;

  NEW.flair_id := NULL;
  NEW.flair_color := NULL;
  NEW.flair_text_color := NULL;
  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_posts_validate_community_flair ON public.posts;
CREATE TRIGGER trg_posts_validate_community_flair
  BEFORE INSERT OR UPDATE OF flair, flair_id, community_slug, status
  ON public.posts
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_posts_validate_community_flair();

CREATE OR REPLACE FUNCTION public.list_community_flairs(p_community_slug text)
RETURNS jsonb
LANGUAGE plpgsql
STABLE SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_slug text := lower(btrim(coalesce(p_community_slug, '')));
  v_comm record;
  v_is_admin boolean := false;
  v_flairs jsonb := '[]'::jsonb;
BEGIN
  IF v_slug = '' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Community slug is required');
  END IF;
  IF left(v_slug, 2) <> 'k/' THEN
    v_slug := 'k/' || v_slug;
  END IF;

  SELECT slug, require_post_flair, creator_id
    INTO v_comm
    FROM public.communities
   WHERE lower(slug) = v_slug
   LIMIT 1;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Community not found', 'flairs', '[]'::jsonb);
  END IF;

  v_is_admin := private.is_community_mod(v_comm.slug, v_uid);

  SELECT COALESCE(jsonb_agg(
    jsonb_build_object(
      'id', cf.id,
      'community_slug', cf.community_slug,
      'name', cf.name,
      'bg_color', cf.bg_color,
      'text_color', cf.text_color,
      'emoji', cf.emoji,
      'mod_only', cf.mod_only,
      'sort_order', cf.sort_order,
      'created_at', cf.created_at
    )
    ORDER BY cf.sort_order ASC, cf.created_at ASC
  ), '[]'::jsonb)
  INTO v_flairs
  FROM public.community_flairs cf
  WHERE lower(cf.community_slug) = lower(v_comm.slug);

  RETURN jsonb_build_object(
    'ok', true,
    'community_slug', v_comm.slug,
    'require_post_flair', coalesce(v_comm.require_post_flair, false),
    'is_admin', v_is_admin,
    'flairs', v_flairs
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.create_community_flair(
  p_community_slug text,
  p_name text,
  p_bg_color text DEFAULT '#FF4F04',
  p_text_color text DEFAULT '#FFFFFF',
  p_emoji text DEFAULT NULL,
  p_mod_only boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_slug text := lower(btrim(coalesce(p_community_slug, '')));
  v_comm record;
  v_name text := btrim(coalesce(p_name, ''));
  v_bg text := upper(btrim(coalesce(nullif(p_bg_color, ''), '#FF4F04')));
  v_fg text := upper(btrim(coalesce(nullif(p_text_color, ''), '#FFFFFF')));
  v_emoji text := nullif(left(btrim(coalesce(p_emoji, '')), 8), '');
  v_count int := 0;
  v_next_order int := 10;
  v_row public.community_flairs%ROWTYPE;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF left(v_slug, 2) <> 'k/' THEN v_slug := 'k/' || v_slug; END IF;

  SELECT slug INTO v_comm FROM public.communities WHERE lower(slug) = v_slug LIMIT 1;
  IF NOT FOUND THEN RAISE EXCEPTION 'Community not found'; END IF;
  IF NOT private.is_community_mod(v_comm.slug, v_uid) THEN
    RAISE EXCEPTION 'Only community admins or moderators can manage tags';
  END IF;

  IF char_length(v_name) < 1 OR char_length(v_name) > 32 THEN
    RAISE EXCEPTION 'Tag name must be 1 to 32 characters';
  END IF;
  IF v_bg !~ '^#[0-9A-F]{6}$' THEN v_bg := '#FF4F04'; END IF;
  IF v_fg !~ '^#[0-9A-F]{6}$' THEN v_fg := '#FFFFFF'; END IF;

  SELECT count(*)::int, coalesce(max(sort_order), 0) + 10
    INTO v_count, v_next_order
    FROM public.community_flairs
   WHERE lower(community_slug) = lower(v_comm.slug);

  IF v_count >= 30 THEN
    RAISE EXCEPTION 'Each community can have up to 30 post tags';
  END IF;

  IF EXISTS (
    SELECT 1 FROM public.community_flairs
     WHERE lower(community_slug) = lower(v_comm.slug)
       AND lower(btrim(name)) = lower(v_name)
  ) THEN
    RAISE EXCEPTION 'A tag named "%" already exists in %', v_name, v_comm.slug;
  END IF;

  INSERT INTO public.community_flairs (community_slug, name, bg_color, text_color, emoji, mod_only, sort_order, created_by)
  VALUES (v_comm.slug, v_name, v_bg, v_fg, v_emoji, coalesce(p_mod_only, false), v_next_order, v_uid)
  RETURNING * INTO v_row;

  RETURN jsonb_build_object(
    'ok', true,
    'flair', jsonb_build_object(
      'id', v_row.id,
      'community_slug', v_row.community_slug,
      'name', v_row.name,
      'bg_color', v_row.bg_color,
      'text_color', v_row.text_color,
      'emoji', v_row.emoji,
      'mod_only', v_row.mod_only,
      'sort_order', v_row.sort_order,
      'created_at', v_row.created_at
    )
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.update_community_flair(
  p_flair_id uuid,
  p_name text DEFAULT NULL,
  p_bg_color text DEFAULT NULL,
  p_text_color text DEFAULT NULL,
  p_emoji text DEFAULT NULL,
  p_mod_only boolean DEFAULT NULL,
  p_sort_order integer DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_row public.community_flairs%ROWTYPE;
  v_name text;
  v_bg text;
  v_fg text;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;

  SELECT * INTO v_row FROM public.community_flairs WHERE id = p_flair_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'Tag not found'; END IF;

  IF NOT private.is_community_mod(v_row.community_slug, v_uid) THEN
    RAISE EXCEPTION 'Only community admins or moderators can manage tags';
  END IF;

  v_name := CASE WHEN p_name IS NULL THEN v_row.name ELSE btrim(p_name) END;
  IF char_length(v_name) < 1 OR char_length(v_name) > 32 THEN
    RAISE EXCEPTION 'Tag name must be 1 to 32 characters';
  END IF;

  IF EXISTS (
    SELECT 1 FROM public.community_flairs
     WHERE lower(community_slug) = lower(v_row.community_slug)
       AND lower(btrim(name)) = lower(v_name)
       AND id <> p_flair_id
  ) THEN
    RAISE EXCEPTION 'Another tag named "%" already exists', v_name;
  END IF;

  v_bg := CASE WHEN p_bg_color IS NULL THEN v_row.bg_color ELSE upper(btrim(p_bg_color)) END;
  v_fg := CASE WHEN p_text_color IS NULL THEN v_row.text_color ELSE upper(btrim(p_text_color)) END;
  IF v_bg !~ '^#[0-9A-F]{6}$' THEN RAISE EXCEPTION 'Invalid background color hex'; END IF;
  IF v_fg !~ '^#[0-9A-F]{6}$' THEN RAISE EXCEPTION 'Invalid text color hex'; END IF;

  UPDATE public.community_flairs
     SET name = v_name,
         bg_color = v_bg,
         text_color = v_fg,
         emoji = CASE WHEN p_emoji IS NULL THEN emoji ELSE nullif(left(btrim(p_emoji), 8), '') END,
         mod_only = coalesce(p_mod_only, mod_only),
         sort_order = coalesce(p_sort_order, sort_order),
         updated_at = now()
   WHERE id = p_flair_id
  RETURNING * INTO v_row;

  -- Keep existing Squad posts in sync with edited tag label and colors
  UPDATE public.posts
     SET flair = v_row.name,
         flair_color = v_row.bg_color,
         flair_text_color = v_row.text_color
   WHERE flair_id = p_flair_id;

  RETURN jsonb_build_object(
    'ok', true,
    'flair', jsonb_build_object(
      'id', v_row.id,
      'community_slug', v_row.community_slug,
      'name', v_row.name,
      'bg_color', v_row.bg_color,
      'text_color', v_row.text_color,
      'emoji', v_row.emoji,
      'mod_only', v_row.mod_only,
      'sort_order', v_row.sort_order,
      'created_at', v_row.created_at
    )
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.delete_community_flair(p_flair_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_row public.community_flairs%ROWTYPE;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;

  SELECT * INTO v_row FROM public.community_flairs WHERE id = p_flair_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'Tag not found'; END IF;

  IF NOT private.is_community_mod(v_row.community_slug, v_uid) THEN
    RAISE EXCEPTION 'Only community admins or moderators can manage tags';
  END IF;

  DELETE FROM public.community_flairs WHERE id = p_flair_id;

  RETURN jsonb_build_object('ok', true, 'id', p_flair_id, 'community_slug', v_row.community_slug);
END;
$function$;

CREATE OR REPLACE FUNCTION public.set_community_flair_settings(
  p_community_slug text,
  p_require_post_flair boolean
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_slug text := lower(btrim(coalesce(p_community_slug, '')));
  v_comm record;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF left(v_slug, 2) <> 'k/' THEN v_slug := 'k/' || v_slug; END IF;

  SELECT slug INTO v_comm FROM public.communities WHERE lower(slug) = v_slug LIMIT 1;
  IF NOT FOUND THEN RAISE EXCEPTION 'Community not found'; END IF;
  IF NOT private.is_community_mod(v_comm.slug, v_uid) THEN
    RAISE EXCEPTION 'Only community admins or moderators can update tag settings';
  END IF;

  UPDATE public.communities
     SET require_post_flair = coalesce(p_require_post_flair, false),
         updated_at = now()
   WHERE slug = v_comm.slug;

  RETURN jsonb_build_object(
    'ok', true,
    'community_slug', v_comm.slug,
    'require_post_flair', coalesce(p_require_post_flair, false)
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.list_community_flairs(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_community_flairs(text) TO anon, authenticated;

REVOKE ALL ON FUNCTION public.create_community_flair(text, text, text, text, text, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.create_community_flair(text, text, text, text, text, boolean) TO authenticated;

REVOKE ALL ON FUNCTION public.update_community_flair(uuid, text, text, text, text, boolean, integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.update_community_flair(uuid, text, text, text, text, boolean, integer) TO authenticated;

REVOKE ALL ON FUNCTION public.delete_community_flair(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.delete_community_flair(uuid) TO authenticated;

REVOKE ALL ON FUNCTION public.set_community_flair_settings(text, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.set_community_flair_settings(text, boolean) TO authenticated;

-- Seed default flairs automatically whenever a new community is created
CREATE OR REPLACE FUNCTION public.create_community(
  p_slug text,
  p_name text,
  p_description text DEFAULT ''::text,
  p_campus text DEFAULT 'ALL'::text,
  p_accent_color text DEFAULT '#FF4F04'::text,
  p_icon_url text DEFAULT NULL::text,
  p_banner_url text DEFAULT NULL::text,
  p_rules jsonb DEFAULT '[]'::jsonb,
  p_is_private boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
declare
  v_uid uuid := (select auth.uid());
  v_clean text;
  v_full_slug text;
  v_row public.communities%rowtype;
begin
  if v_uid is null then raise exception 'Authentication required'; end if;
  v_clean := regexp_replace(lower(btrim(coalesce(p_slug, ''))), '^k/', '');
  v_clean := regexp_replace(v_clean, '[^a-z0-9_-]', '', 'g');
  if char_length(v_clean) < 3 or char_length(v_clean) > 24 then
    raise exception 'Community handle must be 3 to 24 characters';
  end if;
  v_full_slug := 'k/' || v_clean;
  if exists (select 1 from public.communities where lower(slug) = v_full_slug) then
    raise exception 'Community % already exists', v_full_slug;
  end if;

  insert into public.communities (
    slug, name, description, campus, accent_color, icon_url, banner_url, rules, is_private, creator_id, members_count, updated_at
  ) values (
    v_full_slug,
    left(btrim(coalesce(p_name, v_clean)), 36),
    left(coalesce(p_description, ''), 300),
    coalesce(nullif(btrim(p_campus), ''), 'ALL'),
    coalesce(nullif(btrim(p_accent_color), ''), '#FF4F04'),
    p_icon_url,
    p_banner_url,
    coalesce(p_rules, '[]'::jsonb),
    coalesce(p_is_private, false),
    v_uid,
    0,
    now()
  ) returning * into v_row;

  insert into public.community_members (community_slug, user_id, role)
  values (v_row.slug, v_uid, 'owner')
  on conflict (community_slug, user_id) do update set role = 'owner';

  perform private.seed_default_community_flairs(v_row.slug, v_uid);

  select * into v_row from public.communities where slug = v_row.slug;
  return to_jsonb(v_row) || jsonb_build_object('joined', true, 'is_admin', true);
end;
$function$;

-- ═════════════════════════════════════════════════════════════════════════════
-- 3. OWNER-ONLY PER-POST ANALYTICS ("POST ACTIVITY")
-- ═════════════════════════════════════════════════════════════════════════════
CREATE OR REPLACE FUNCTION public.fetch_post_analytics(p_post_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
STABLE SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_post public.posts%ROWTYPE;
  v_author public.profiles%ROWTYPE;
  v_impressions bigint := 0;
  v_likes bigint := 0;
  v_upvotes bigint := 0;
  v_downvotes bigint := 0;
  v_reposts bigint := 0;
  v_quotes bigint := 0;
  v_replies bigint := 0;
  v_bookmarks bigint := 0;
  v_detail_expands bigint := 0;
  v_profile_visits bigint := 0;
  v_link_clicks bigint := 0;
  v_new_followers bigint := 0;
  v_engagements bigint := 0;
  v_eng_rate numeric := 0;
  v_series jsonb := '[]'::jsonb;
  v_start timestamptz := date_trunc('day', now()) - interval '6 days';
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_post FROM public.posts WHERE id = p_post_id;
  IF NOT FOUND OR v_post.deleted_at IS NOT NULL THEN
    RAISE EXCEPTION 'Post not found';
  END IF;

  IF v_post.author_id <> v_uid THEN
    RAISE EXCEPTION 'You can only view analytics for your own posts';
  END IF;

  SELECT * INTO v_author FROM public.profiles WHERE id = v_post.author_id;

  -- Exact 1:1 parity with v76 unique non-author views displayed on post cards
  v_impressions := GREATEST(0, COALESCE(v_post.views_count, 0));
  v_likes := GREATEST(0, COALESCE(v_post.likes_count, 0));
  v_upvotes := GREATEST(0, COALESCE(v_post.upvotes_count, 0));
  v_downvotes := GREATEST(0, COALESCE(v_post.downvotes_count, 0));
  v_reposts := GREATEST(0, COALESCE(v_post.reposts_count, 0));
  v_bookmarks := GREATEST(0, COALESCE(v_post.bookmarks_count, 0));
  v_detail_expands := GREATEST(0, COALESCE(v_post.detail_expands_count, 0));
  v_profile_visits := GREATEST(0, COALESCE(v_post.profile_visits_count, 0));
  v_link_clicks := GREATEST(0, COALESCE(v_post.link_clicks_count, 0));
  v_new_followers := GREATEST(0, COALESCE(v_post.follows_from_post_count, 0));

  SELECT count(*)::bigint INTO v_quotes
    FROM public.posts q
   WHERE q.quoted_post_id = v_post.id
     AND q.deleted_at IS NULL
     AND q.status = 'published';

  SELECT count(*)::bigint INTO v_replies
    FROM public.post_comments c
   WHERE c.post_id = v_post.id
     AND c.deleted_at IS NULL;

  v_replies := GREATEST(v_replies, COALESCE(v_post.replies_count, 0));

  v_engagements := v_likes + v_upvotes + v_replies + v_reposts + v_quotes
    + v_bookmarks + v_detail_expands + v_profile_visits + v_link_clicks + v_new_followers;

  IF v_impressions > 0 THEN
    v_eng_rate := round((v_engagements::numeric * 100.0) / v_impressions::numeric, 1);
  END IF;

  WITH buckets AS (
    SELECT g AS idx, v_start + (g * interval '1 day') AS b_start, v_start + ((g + 1) * interval '1 day') AS b_end
      FROM generate_series(0, 6) AS g
  )
  SELECT COALESCE(jsonb_agg(
    jsonb_build_object(
      'label', to_char(b.b_start, 'Mon DD'),
      'views', COALESCE(cnt.c, 0),
      'impressions', COALESCE(cnt.c, 0)
    ) ORDER BY b.idx ASC
  ), '[]'::jsonb)
  INTO v_series
  FROM buckets b
  LEFT JOIN LATERAL (
    SELECT count(DISTINCT pqv.viewer_id)::bigint AS c
      FROM public.post_qualified_views pqv
     WHERE pqv.post_id = v_post.id
       AND pqv.viewer_id <> v_post.author_id
       AND pqv.created_at >= b.b_start
       AND pqv.created_at < b.b_end
  ) cnt ON true;

  RETURN jsonb_build_object(
    'ok', true,
    'post', jsonb_build_object(
      'id', v_post.id,
      'kind', v_post.kind,
      'title', v_post.title,
      'body', v_post.body,
      'media_json', v_post.media_json,
      'community_slug', v_post.community_slug,
      'flair', v_post.flair,
      'flair_color', v_post.flair_color,
      'flair_text_color', v_post.flair_text_color,
      'created_at', v_post.created_at,
      'published_at', COALESCE(v_post.published_at, v_post.created_at),
      'author', jsonb_build_object(
        'id', v_author.id,
        'handle', v_author.handle,
        'display_name', v_author.display_name,
        'avatar_url', v_author.avatar_url,
        'avatar_shape', COALESCE(v_author.avatar_shape, 'circle'),
        'account_tier', COALESCE(v_author.account_tier, 'free'),
        'verified_since', v_author.verified_since,
        'affiliated_org', v_author.affiliated_org,
        'affiliated_org_avatar_url', v_author.affiliated_org_avatar_url
      )
    ),
    'impressions', v_impressions,
    'views', v_impressions,
    'engagements', v_engagements,
    'engagement_rate', v_eng_rate,
    'likes', v_likes,
    'upvotes', v_upvotes,
    'downvotes', v_downvotes,
    'score', (v_upvotes - v_downvotes),
    'replies', v_replies,
    'reposts', v_reposts,
    'quotes', v_quotes,
    'bookmarks', v_bookmarks,
    'detail_expands', v_detail_expands,
    'profile_visits', v_profile_visits,
    'link_clicks', v_link_clicks,
    'new_followers', v_new_followers,
    'avg_dwell_sec', round(COALESCE(v_post.avg_dwell_ms, 0)::numeric / 1000.0, 1),
    'watch_completions', GREATEST(0, COALESCE(v_post.watch_completions_count, 0)),
    'series', v_series
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.fetch_post_analytics(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.fetch_post_analytics(uuid) TO authenticated;

-- ═════════════════════════════════════════════════════════════════════════════
-- 4. OVERHAULED X-STYLE ACCOUNT ANALYTICS
-- ═════════════════════════════════════════════════════════════════════════════
CREATE OR REPLACE FUNCTION public.fetch_my_analytics(p_range text DEFAULT '28D'::text)
RETURNS jsonb
LANGUAGE plpgsql
STABLE SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_range text := upper(btrim(COALESCE(p_range, '28D')));
  v_buckets int;
  v_step interval;
  v_span interval;
  v_start timestamptz;
  v_end timestamptz := date_trunc('day', now()) + interval '1 day';
  v_prev_start timestamptz;
  v_followers bigint := 0;
  v_total_views bigint := 0;
  v_pqv_views bigint := 0;
  v_post_views_sum bigint := 0;
  v_total_likes bigint := 0;
  v_total_replies bigint := 0;
  v_total_reposts bigint := 0;
  v_total_bookmarks bigint := 0;
  v_total_visits bigint := 0;
  v_new_followers bigint := 0;
  v_detail_expands bigint := 0;
  v_link_clicks bigint := 0;
  v_engagements bigint := 0;
  v_eng_rate numeric := 0;
  v_prev_views bigint := 0;
  v_prev_engagements bigint := 0;
  v_prev_visits bigint := 0;
  v_prev_new_followers bigint := 0;
  v_views_pct numeric := NULL;
  v_eng_pct numeric := NULL;
  v_visits_pct numeric := NULL;
  v_new_fol_pct numeric := NULL;
  v_posts_count int := 0;
  v_pulse_count int := 0;
  v_squad_count int := 0;
  v_reel_count int := 0;
  v_series jsonb := '[]'::jsonb;
  v_top_posts jsonb := '[]'::jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  IF v_range = '7D' THEN
    v_buckets := 7;
    v_step := interval '1 day';
    v_span := interval '7 days';
    v_start := v_end - v_span;
  ELSIF v_range = '90D' THEN
    v_buckets := 12;
    v_step := interval '7 days';
    v_span := interval '84 days';
    v_start := v_end - v_span;
  ELSIF v_range = '1Y' THEN
    v_buckets := 12;
    v_step := interval '1 month';
    v_end := date_trunc('month', now()) + interval '1 month';
    v_span := interval '12 months';
    v_start := v_end - v_span;
  ELSE
    v_range := '28D';
    v_buckets := 14;
    v_step := interval '2 days';
    v_span := interval '28 days';
    v_start := v_end - v_span;
  END IF;
  v_prev_start := v_start - v_span;

  SELECT COALESCE(followers_count, 0) INTO v_followers FROM public.profiles WHERE id = v_uid;

  -- Content mix published in range
  SELECT
    count(*)::int,
    count(*) FILTER (WHERE kind = 'pulse')::int,
    count(*) FILTER (WHERE kind = 'squad')::int,
    count(*) FILTER (WHERE kind = 'reel')::int,
    COALESCE(SUM(views_count), 0),
    COALESCE(SUM(likes_count), 0),
    COALESCE(SUM(replies_count), 0),
    COALESCE(SUM(reposts_count), 0),
    COALESCE(SUM(bookmarks_count), 0),
    COALESCE(SUM(detail_expands_count), 0),
    COALESCE(SUM(link_clicks_count), 0)
  INTO
    v_posts_count, v_pulse_count, v_squad_count, v_reel_count,
    v_post_views_sum, v_total_likes, v_total_replies, v_total_reposts,
    v_total_bookmarks, v_detail_expands, v_link_clicks
  FROM public.posts
  WHERE author_id = v_uid
    AND deleted_at IS NULL
    AND status = 'published'
    AND (scheduled_for IS NULL OR scheduled_for <= now())
    AND COALESCE(published_at, created_at) >= v_start
    AND COALESCE(published_at, created_at) < v_end;

  -- Real time-stamped unique views in window (reconciled so pre-pqv rows never undercount)
  SELECT count(DISTINCT (pqv.post_id, pqv.viewer_id))::bigint
    INTO v_pqv_views
    FROM public.post_qualified_views pqv
    JOIN public.posts p ON p.id = pqv.post_id
   WHERE p.author_id = v_uid
     AND p.deleted_at IS NULL
     AND p.status = 'published'
     AND pqv.viewer_id <> v_uid
     AND pqv.created_at >= v_start
     AND pqv.created_at < v_end;

  v_total_views := GREATEST(v_pqv_views, v_post_views_sum);

  -- Real profile visits & new followers in window
  SELECT count(*)::bigint
    INTO v_total_visits
    FROM public.profile_visits pv
   WHERE pv.profile_id = v_uid
     AND (pv.visitor_id IS NULL OR pv.visitor_id <> v_uid)
     AND pv.visited_at >= v_start
     AND pv.visited_at < v_end;

  SELECT count(*)::bigint
    INTO v_new_followers
    FROM public.follows f
   WHERE f.followee_id = v_uid
     AND f.created_at >= v_start
     AND f.created_at < v_end;

  v_engagements := v_total_likes + v_total_replies + v_total_reposts + v_total_bookmarks + v_detail_expands + v_link_clicks;
  IF v_total_views > 0 THEN
    v_eng_rate := round((v_engagements::numeric * 100.0) / v_total_views::numeric, 1);
  END IF;

  -- Previous period totals for % deltas
  SELECT count(DISTINCT (pqv.post_id, pqv.viewer_id))::bigint
    INTO v_prev_views
    FROM public.post_qualified_views pqv
    JOIN public.posts p ON p.id = pqv.post_id
   WHERE p.author_id = v_uid
     AND p.deleted_at IS NULL
     AND pqv.viewer_id <> v_uid
     AND pqv.created_at >= v_prev_start
     AND pqv.created_at < v_start;

  SELECT (
    (SELECT count(*)::bigint FROM public.post_engagements pe JOIN public.posts p ON p.id = pe.post_id
      WHERE p.author_id = v_uid AND pe.kind IN ('like', 'repost', 'bookmark')
        AND pe.created_at >= v_prev_start AND pe.created_at < v_start)
    + (SELECT count(*)::bigint FROM public.post_comments c JOIN public.posts p ON p.id = c.post_id
        WHERE p.author_id = v_uid AND c.deleted_at IS NULL
          AND c.created_at >= v_prev_start AND c.created_at < v_start)
    + (SELECT count(*)::bigint FROM public.squad_votes sv JOIN public.posts p ON p.id = sv.post_id
        WHERE p.author_id = v_uid AND sv.vote = 1
          AND sv.updated_at >= v_prev_start AND sv.updated_at < v_start)
    + (SELECT count(*)::bigint FROM public.post_analytics_events pae JOIN public.posts p ON p.id = pae.post_id
        WHERE p.author_id = v_uid AND pae.event_kind IN ('detail_expand', 'link_click')
          AND pae.created_at >= v_prev_start AND pae.created_at < v_start)
  ) INTO v_prev_engagements;

  SELECT count(*)::bigint
    INTO v_prev_visits
    FROM public.profile_visits pv
   WHERE pv.profile_id = v_uid
     AND (pv.visitor_id IS NULL OR pv.visitor_id <> v_uid)
     AND pv.visited_at >= v_prev_start
     AND pv.visited_at < v_start;

  SELECT count(*)::bigint
    INTO v_prev_new_followers
    FROM public.follows f
   WHERE f.followee_id = v_uid
     AND f.created_at >= v_prev_start
     AND f.created_at < v_start;

  IF v_prev_views > 0 THEN v_views_pct := round(((v_total_views - v_prev_views)::numeric * 100.0) / v_prev_views::numeric, 1); END IF;
  IF v_prev_engagements > 0 THEN v_eng_pct := round(((v_engagements - v_prev_engagements)::numeric * 100.0) / v_prev_engagements::numeric, 1); END IF;
  IF v_prev_visits > 0 THEN v_visits_pct := round(((v_total_visits - v_prev_visits)::numeric * 100.0) / v_prev_visits::numeric, 1); END IF;
  IF v_prev_new_followers > 0 THEN v_new_fol_pct := round(((v_new_followers - v_prev_new_followers)::numeric * 100.0) / v_prev_new_followers::numeric, 1); END IF;

  -- Real time-bucketed series
  WITH buckets AS (
    SELECT g AS idx, v_start + (g * v_step) AS b_start, v_start + ((g + 1) * v_step) AS b_end
      FROM generate_series(0, v_buckets - 1) AS g
  )
  SELECT COALESCE(jsonb_agg(
    jsonb_build_object(
      'label', CASE
        WHEN v_range = '1Y' THEN to_char(b.b_start, 'Mon')
        WHEN v_range = '7D' THEN to_char(b.b_start, 'Dy')
        ELSE to_char(b.b_start, 'Mon DD')
      END,
      'views', COALESCE(vw.c, 0),
      'impressions', COALESCE(vw.c, 0),
      'likes', COALESCE(eg.likes_c, 0),
      'replies', COALESCE(rp.c, 0),
      'reposts', COALESCE(eg.reposts_c, 0),
      'bookmarks', COALESCE(eg.bookmarks_c, 0),
      'profile_visits', COALESCE(vs.c, 0),
      'new_followers', COALESCE(fl.c, 0),
      'engagements', (COALESCE(eg.likes_c, 0) + COALESCE(rp.c, 0) + COALESCE(eg.reposts_c, 0) + COALESCE(eg.bookmarks_c, 0) + COALESCE(ae.c, 0))
    ) ORDER BY b.idx ASC
  ), '[]'::jsonb)
  INTO v_series
  FROM buckets b
  LEFT JOIN LATERAL (
    SELECT count(DISTINCT (pqv.post_id, pqv.viewer_id))::bigint AS c
      FROM public.post_qualified_views pqv
      JOIN public.posts p ON p.id = pqv.post_id
     WHERE p.author_id = v_uid
       AND p.deleted_at IS NULL
       AND pqv.viewer_id <> v_uid
       AND pqv.created_at >= b.b_start
       AND pqv.created_at < b.b_end
  ) vw ON true
  LEFT JOIN LATERAL (
    SELECT
      count(*) FILTER (WHERE pe.kind = 'like')::bigint AS likes_c,
      count(*) FILTER (WHERE pe.kind = 'repost')::bigint AS reposts_c,
      count(*) FILTER (WHERE pe.kind = 'bookmark')::bigint AS bookmarks_c
      FROM public.post_engagements pe
      JOIN public.posts p ON p.id = pe.post_id
     WHERE p.author_id = v_uid
       AND p.deleted_at IS NULL
       AND pe.created_at >= b.b_start
       AND pe.created_at < b.b_end
  ) eg ON true
  LEFT JOIN LATERAL (
    SELECT count(*)::bigint AS c
      FROM public.post_comments c
      JOIN public.posts p ON p.id = c.post_id
     WHERE p.author_id = v_uid
       AND p.deleted_at IS NULL
       AND c.deleted_at IS NULL
       AND c.created_at >= b.b_start
       AND c.created_at < b.b_end
  ) rp ON true
  LEFT JOIN LATERAL (
    SELECT count(*)::bigint AS c
      FROM public.post_analytics_events pae
      JOIN public.posts p ON p.id = pae.post_id
     WHERE p.author_id = v_uid
       AND p.deleted_at IS NULL
       AND pae.event_kind IN ('detail_expand', 'link_click')
       AND pae.created_at >= b.b_start
       AND pae.created_at < b.b_end
  ) ae ON true
  LEFT JOIN LATERAL (
    SELECT count(*)::bigint AS c
      FROM public.profile_visits pv
     WHERE pv.profile_id = v_uid
       AND (pv.visitor_id IS NULL OR pv.visitor_id <> v_uid)
       AND pv.visited_at >= b.b_start
       AND pv.visited_at < b.b_end
  ) vs ON true
  LEFT JOIN LATERAL (
    SELECT count(*)::bigint AS c
      FROM public.follows f
     WHERE f.followee_id = v_uid
       AND f.created_at >= b.b_start
       AND f.created_at < b.b_end
  ) fl ON true;

  -- Top performing posts in window
  SELECT COALESCE(jsonb_agg(row_json ORDER BY views_sort DESC, likes_sort DESC), '[]'::jsonb)
    INTO v_top_posts
    FROM (
      SELECT
        COALESCE(p.views_count, 0) AS views_sort,
        COALESCE(p.likes_count, 0) AS likes_sort,
        jsonb_build_object(
          'id', p.id,
          'kind', p.kind,
          'title', p.title,
          'body', left(coalesce(p.body, ''), 180),
          'community_slug', p.community_slug,
          'flair', p.flair,
          'views', COALESCE(p.views_count, 0),
          'impressions', COALESCE(p.views_count, 0),
          'likes', COALESCE(p.likes_count, 0) + COALESCE(p.upvotes_count, 0),
          'replies', COALESCE(p.replies_count, 0),
          'reposts', COALESCE(p.reposts_count, 0),
          'bookmarks', COALESCE(p.bookmarks_count, 0),
          'engagements', (COALESCE(p.likes_count, 0) + COALESCE(p.upvotes_count, 0) + COALESCE(p.replies_count, 0) + COALESCE(p.reposts_count, 0) + COALESCE(p.bookmarks_count, 0) + COALESCE(p.detail_expands_count, 0) + COALESCE(p.link_clicks_count, 0)),
          'engagement_rate', CASE
            WHEN COALESCE(p.views_count, 0) > 0 THEN round(((COALESCE(p.likes_count, 0) + COALESCE(p.upvotes_count, 0) + COALESCE(p.replies_count, 0) + COALESCE(p.reposts_count, 0) + COALESCE(p.bookmarks_count, 0) + COALESCE(p.detail_expands_count, 0) + COALESCE(p.link_clicks_count, 0))::numeric * 100.0) / p.views_count::numeric, 1)
            ELSE 0
          END,
          'created_at', COALESCE(p.published_at, p.created_at),
          'media_url', CASE
            WHEN jsonb_typeof(p.media_json) = 'array' AND jsonb_array_length(p.media_json) > 0
              THEN COALESCE(p.media_json -> 0 ->> 'thumbnail_url', p.media_json -> 0 ->> 'url')
            ELSE NULL
          END
        ) AS row_json
      FROM public.posts p
      WHERE p.author_id = v_uid
        AND p.deleted_at IS NULL
        AND p.status = 'published'
        AND (p.scheduled_for IS NULL OR p.scheduled_for <= now())
        AND COALESCE(p.published_at, p.created_at) >= v_start
        AND COALESCE(p.published_at, p.created_at) < v_end
      ORDER BY COALESCE(p.views_count, 0) DESC, (COALESCE(p.likes_count, 0) + COALESCE(p.upvotes_count, 0)) DESC, COALESCE(p.published_at, p.created_at) DESC
      LIMIT 5
    ) tp;

  RETURN jsonb_build_object(
    'ok', true,
    'range', v_range,
    'views', v_total_views,
    'impressions', v_total_views,
    'likes', v_total_likes,
    'replies', v_total_replies,
    'reposts', v_total_reposts,
    'bookmarks', v_total_bookmarks,
    'followers', v_followers,
    'profile_visits', v_total_visits,
    'new_followers', v_new_followers,
    'detail_expands', v_detail_expands,
    'link_clicks', v_link_clicks,
    'engagements', v_engagements,
    'engagement_rate', v_eng_rate,
    'totals', jsonb_build_object(
      'views', v_total_views,
      'impressions', v_total_views,
      'likes', v_total_likes,
      'replies', v_total_replies,
      'reposts', v_total_reposts,
      'bookmarks', v_total_bookmarks,
      'followers', v_followers,
      'profile_visits', v_total_visits,
      'new_followers', v_new_followers,
      'detail_expands', v_detail_expands,
      'link_clicks', v_link_clicks,
      'engagements', v_engagements,
      'engagement_rate', v_eng_rate
    ),
    'previous', jsonb_build_object(
      'views', v_prev_views,
      'engagements', v_prev_engagements,
      'profile_visits', v_prev_visits,
      'new_followers', v_prev_new_followers
    ),
    'deltas', jsonb_build_object(
      'views_pct', v_views_pct,
      'engagements_pct', v_eng_pct,
      'profile_visits_pct', v_visits_pct,
      'new_followers_pct', v_new_fol_pct
    ),
    'content_breakdown', jsonb_build_object(
      'posts_count', v_posts_count,
      'pulse_count', v_pulse_count,
      'squad_count', v_squad_count,
      'reel_count', v_reel_count
    ),
    'top_posts', v_top_posts,
    'series', v_series
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.fetch_my_analytics(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.fetch_my_analytics(text) TO authenticated;

-- ═════════════════════════════════════════════════════════════════════════════
-- 5. X-STYLE PROFILE REPLIES THREAD RPC
-- ═════════════════════════════════════════════════════════════════════════════
CREATE OR REPLACE FUNCTION public.list_profile_replies(
  p_handle text,
  p_limit integer DEFAULT 40
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean text := lower(btrim(regexp_replace(coalesce(p_handle, ''), '^@+', '')));
  v_lim int := GREATEST(1, LEAST(COALESCE(p_limit, 40), 100));
  v_target_id uuid;
  v_target_suspended boolean := false;
  v_out jsonb := '[]'::jsonb;
BEGIN
  IF v_clean = '' THEN
    RETURN '[]'::jsonb;
  END IF;

  SELECT id, (coalesce(is_banned, false) OR coalesce(account_status, 'active') = 'suspended')
    INTO v_target_id, v_target_suspended
    FROM public.profiles
   WHERE lower(handle) = v_clean
   LIMIT 1;

  IF v_target_id IS NULL OR v_target_suspended THEN
    RETURN '[]'::jsonb;
  END IF;

  IF v_uid IS NOT NULL AND EXISTS (
    SELECT 1 FROM public.user_blocks ub
     WHERE (ub.blocker_id = v_uid AND ub.blocked_id = v_target_id)
        OR (ub.blocker_id = v_target_id AND ub.blocked_id = v_uid)
  ) THEN
    RETURN '[]'::jsonb;
  END IF;

  SELECT COALESCE(jsonb_agg(sub.row_json ORDER BY sub.reply_created_at DESC), '[]'::jsonb)
    INTO v_out
    FROM (
      SELECT
        c.created_at AS reply_created_at,
        jsonb_build_object(
          'reply_id', c.id,
          'post_id', c.post_id,
          'parent_comment_id', c.parent_comment_id,
          'created_at', c.created_at,
          'body', c.body,
          'media_url', c.media_url,
          'likes_count', COALESCE(c.likes_count, 0),
          'reposts_count', COALESCE(c.reposts_count, 0),
          'bookmarks_count', COALESCE(c.bookmarks_count, 0),
          'quotes_count', COALESCE(c.quotes_count, 0),
          'viewer_liked', CASE WHEN v_uid IS NULL THEN false ELSE EXISTS (
            SELECT 1 FROM public.comment_engagements x
             WHERE x.comment_id = c.id AND x.user_id = v_uid AND x.kind = 'like'
          ) END,
          'viewer_reposted', CASE WHEN v_uid IS NULL THEN false ELSE EXISTS (
            SELECT 1 FROM public.comment_engagements x
             WHERE x.comment_id = c.id AND x.user_id = v_uid AND x.kind = 'repost'
          ) END,
          'viewer_bookmarked', CASE WHEN v_uid IS NULL THEN false ELSE EXISTS (
            SELECT 1 FROM public.comment_engagements x
             WHERE x.comment_id = c.id AND x.user_id = v_uid AND x.kind = 'bookmark'
          ) END,
          'author', jsonb_build_object(
            'id', ra.id,
            'handle', ra.handle,
            'display_name', COALESCE(nullif(ra.display_name, ''), ra.handle),
            'avatar_url', ra.avatar_url,
            'avatar_shape', COALESCE(ra.avatar_shape, 'circle'),
            'account_tier', COALESCE(ra.account_tier, 'free'),
            'verified_since', ra.verified_since,
            'affiliated_org', ra.affiliated_org,
            'affiliated_org_avatar_url', ra.affiliated_org_avatar_url
          ),
          'parent_post', jsonb_build_object(
            'id', p.id,
            'kind', COALESCE(p.kind, 'pulse'),
            'community_slug', p.community_slug,
            'title', p.title,
            'body', CASE WHEN p.deleted_at IS NOT NULL THEN '' ELSE left(coalesce(p.body, ''), 320) END,
            'flair', p.flair,
            'flair_color', p.flair_color,
            'flair_text_color', p.flair_text_color,
            'media_json', CASE WHEN p.deleted_at IS NOT NULL THEN '[]'::jsonb ELSE COALESCE(p.media_json, '[]'::jsonb) END,
            'created_at', COALESCE(p.published_at, p.created_at),
            'deleted', (p.deleted_at IS NOT NULL),
            'deleted_reason', p.deleted_reason,
            'author', CASE
              WHEN p.deleted_at IS NOT NULL THEN NULL
              WHEN COALESCE(p.anonymous_mask, false) THEN jsonb_build_object(
                'id', NULL,
                'handle', 'anonymous',
                'display_name', 'Anonymous',
                'avatar_url', NULL,
                'avatar_shape', 'circle',
                'account_tier', 'free'
              )
              ELSE jsonb_build_object(
                'id', pa.id,
                'handle', pa.handle,
                'display_name', COALESCE(nullif(pa.display_name, ''), pa.handle),
                'avatar_url', pa.avatar_url,
                'avatar_shape', COALESCE(pa.avatar_shape, 'circle'),
                'account_tier', COALESCE(pa.account_tier, 'free'),
                'verified_since', pa.verified_since,
                'affiliated_org', pa.affiliated_org,
                'affiliated_org_avatar_url', pa.affiliated_org_avatar_url
              )
            END
          ),
          'parent_comment', CASE
            WHEN pc.id IS NULL THEN NULL
            ELSE jsonb_build_object(
              'id', pc.id,
              'body', CASE WHEN pc.deleted_at IS NOT NULL THEN '' ELSE left(coalesce(pc.body, ''), 240) END,
              'created_at', pc.created_at,
              'deleted', (pc.deleted_at IS NOT NULL),
              'author', CASE
                WHEN pc.deleted_at IS NOT NULL THEN NULL
                WHEN COALESCE(pc.anonymous_mask, false) THEN jsonb_build_object(
                  'id', NULL,
                  'handle', 'anonymous',
                  'display_name', 'Anonymous',
                  'avatar_url', NULL,
                  'avatar_shape', 'circle',
                  'account_tier', 'free'
                )
                ELSE jsonb_build_object(
                  'id', pca.id,
                  'handle', pca.handle,
                  'display_name', COALESCE(nullif(pca.display_name, ''), pca.handle),
                  'avatar_url', pca.avatar_url,
                  'avatar_shape', COALESCE(pca.avatar_shape, 'circle'),
                  'account_tier', COALESCE(pca.account_tier, 'free'),
                  'verified_since', pca.verified_since,
                  'affiliated_org', pca.affiliated_org,
                  'affiliated_org_avatar_url', pca.affiliated_org_avatar_url
                )
              END
            )
          END
        ) AS row_json
      FROM public.post_comments c
      JOIN public.profiles ra ON ra.id = c.author_id
      JOIN public.posts p ON p.id = c.post_id
      LEFT JOIN public.profiles pa ON pa.id = p.author_id
      LEFT JOIN public.post_comments pc ON pc.id = c.parent_comment_id
      LEFT JOIN public.profiles pca ON pca.id = pc.author_id
      LEFT JOIN public.communities comm ON lower(comm.slug) = lower(p.community_slug)
      WHERE c.author_id = v_target_id
        AND c.deleted_at IS NULL
        AND COALESCE(c.anonymous_mask, false) = false
        AND (p.status = 'published' OR p.author_id = v_uid)
        AND (
          comm.slug IS NULL
          OR NOT COALESCE(comm.is_private, false)
          OR (v_uid IS NOT NULL AND EXISTS (
            SELECT 1 FROM public.community_members cm
             WHERE lower(cm.community_slug) = lower(comm.slug) AND cm.user_id = v_uid
          ))
        )
        AND (
          v_uid IS NULL
          OR p.deleted_at IS NOT NULL
          OR NOT EXISTS (
            SELECT 1 FROM public.user_blocks ub
             WHERE (ub.blocker_id = v_uid AND ub.blocked_id = p.author_id)
                OR (ub.blocker_id = p.author_id AND ub.blocked_id = v_uid)
          )
        )
      ORDER BY c.created_at DESC
      LIMIT v_lim
    ) sub;

  RETURN v_out;
END;
$function$;

REVOKE ALL ON FUNCTION public.list_profile_replies(text, integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_profile_replies(text, integer) TO anon, authenticated;
