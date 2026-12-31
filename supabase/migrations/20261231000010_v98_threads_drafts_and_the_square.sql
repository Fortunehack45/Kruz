-- =============================================================================
-- v98: Threaded Drafts & Scheduled Posts + The Square (Global Public Chat)
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. Draft link preview column + upgraded update_own_scheduled_post (threads)
-- -----------------------------------------------------------------------------
ALTER TABLE public.post_drafts
  ADD COLUMN IF NOT EXISTS link_preview_json jsonb;

-- Drop previous 10-arg overload so PostgREST resolves cleanly without ambiguity
DROP FUNCTION IF EXISTS public.update_own_scheduled_post(
  uuid, text, text, timestamptz, jsonb, jsonb, text, text, text, jsonb
);

CREATE OR REPLACE FUNCTION public.update_own_scheduled_post(
  p_post_id uuid,
  p_body text DEFAULT NULL::text,
  p_title text DEFAULT NULL::text,
  p_scheduled_for timestamp with time zone DEFAULT NULL::timestamp with time zone,
  p_media_json jsonb DEFAULT NULL::jsonb,
  p_poll_json jsonb DEFAULT NULL::jsonb,
  p_reply_policy text DEFAULT NULL::text,
  p_community_slug text DEFAULT NULL::text,
  p_flair text DEFAULT NULL::text,
  p_link_preview_json jsonb DEFAULT NULL::jsonb,
  p_thread_items_json jsonb DEFAULT NULL::jsonb
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_post public.posts%ROWTYPE;
  v_clean_reply_policy text;
  v_root_id uuid;
  v_next_lp jsonb;
  v_item jsonb;
  v_item_idx integer;
  v_item_id uuid;
  v_item_id_text text;
  v_item_body text;
  v_item_media jsonb;
  v_prev_id uuid;
  v_kept_ids uuid[] := '{}'::uuid[];
  v_existing_child_id uuid;
  v_new_child_id uuid;
  v_thread_out jsonb := '[]'::jsonb;
  v_root_body text;
  v_root_media jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT * INTO v_post
    FROM public.posts
   WHERE id = p_post_id;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Post not found';
  END IF;
  IF v_post.deleted_at IS NOT NULL THEN
    RAISE EXCEPTION 'Post was deleted';
  END IF;
  IF v_post.author_id <> v_uid THEN
    RAISE EXCEPTION 'You can only edit your own scheduled posts';
  END IF;
  IF v_post.status <> 'scheduled' THEN
    RAISE EXCEPTION 'Only scheduled posts can be updated with update_own_scheduled_post';
  END IF;
  IF p_scheduled_for IS NOT NULL AND p_scheduled_for <= now() THEN
    RAISE EXCEPTION 'Scheduled time must be in the future';
  END IF;

  IF p_reply_policy IS NOT NULL THEN
    v_clean_reply_policy := lower(btrim(p_reply_policy));
    IF v_clean_reply_policy = 'mentioned' THEN
      v_clean_reply_policy := 'mentions';
    END IF;
    IF v_clean_reply_policy NOT IN ('everyone', 'following', 'verified', 'mentions') THEN
      RAISE EXCEPTION 'Invalid reply_policy';
    END IF;
  END IF;

  IF p_link_preview_json IS NULL THEN
    v_next_lp := v_post.link_preview_json;
  ELSIF jsonb_typeof(p_link_preview_json) = 'null' OR p_link_preview_json = '{}'::jsonb THEN
    v_next_lp := NULL;
  ELSIF jsonb_typeof(p_link_preview_json) = 'object'
        AND (p_link_preview_json ->> 'url') ~* '^https?://'
        AND octet_length(p_link_preview_json::text) <= 8192 THEN
    v_next_lp := jsonb_strip_nulls(jsonb_build_object(
      'url', left(btrim(p_link_preview_json ->> 'url'), 1024),
      'siteName', left(btrim(coalesce(p_link_preview_json ->> 'siteName', p_link_preview_json ->> 'site_name', '')), 80),
      'title', left(btrim(coalesce(p_link_preview_json ->> 'title', '')), 160),
      'description', left(btrim(coalesce(p_link_preview_json ->> 'description', '')), 300),
      'image', CASE
        WHEN coalesce(p_link_preview_json ->> 'image', '') ~* '^https?://'
          THEN left(btrim(p_link_preview_json ->> 'image'), 1024)
        ELSE NULL
      END
    ));
  ELSE
    RAISE EXCEPTION 'Invalid link preview payload';
  END IF;

  -- Optional root overrides when thread items array is supplied
  v_root_body := CASE WHEN p_body IS NOT NULL THEN left(btrim(p_body), 2000) ELSE v_post.body END;
  v_root_media := coalesce(p_media_json, v_post.media_json);

  IF p_thread_items_json IS NOT NULL
     AND jsonb_typeof(p_thread_items_json) = 'array'
     AND jsonb_array_length(p_thread_items_json) >= 1
     AND v_post.kind = 'pulse'
     AND v_post.thread_root_id IS NULL THEN
    v_item := p_thread_items_json -> 0;
    IF jsonb_typeof(v_item) = 'object' THEN
      IF v_item ? 'text' THEN
        v_root_body := left(btrim(coalesce(v_item ->> 'text', '')), 2000);
      END IF;
      IF v_item ? 'media_items' AND jsonb_typeof(v_item -> 'media_items') = 'array' THEN
        v_root_media := v_item -> 'media_items';
      END IF;
    END IF;
  END IF;

  UPDATE public.posts
     SET body = v_root_body,
         title = CASE WHEN p_title IS NOT NULL THEN NULLIF(left(btrim(p_title), 240), '') ELSE title END,
         scheduled_for = coalesce(p_scheduled_for, scheduled_for),
         media_json = v_root_media,
         link_preview_json = v_next_lp,
         poll_json = CASE WHEN p_poll_json IS NULL THEN poll_json WHEN jsonb_typeof(p_poll_json) = 'null' THEN NULL ELSE p_poll_json END,
         reply_policy = coalesce(v_clean_reply_policy, reply_policy),
         community_slug = CASE WHEN p_community_slug IS NOT NULL THEN NULLIF(btrim(p_community_slug), '') ELSE community_slug END,
         flair = CASE WHEN p_flair IS NOT NULL THEN NULLIF(left(btrim(p_flair), 64), '') ELSE flair END,
         edited_at = now()
   WHERE id = p_post_id
  RETURNING * INTO v_post;

  v_root_id := coalesce(v_post.thread_root_id, v_post.id);

  IF p_thread_items_json IS NOT NULL
     AND jsonb_typeof(p_thread_items_json) = 'array'
     AND v_post.kind = 'pulse'
     AND v_post.thread_root_id IS NULL THEN
    v_prev_id := v_post.id;

    FOR v_item_idx IN 1 .. LEAST(jsonb_array_length(p_thread_items_json) - 1, 14) LOOP
      v_item := p_thread_items_json -> v_item_idx;
      IF jsonb_typeof(v_item) <> 'object' THEN
        CONTINUE;
      END IF;

      v_item_body := left(btrim(coalesce(v_item ->> 'text', '')), 2000);
      v_item_media := CASE
        WHEN jsonb_typeof(v_item -> 'media_items') = 'array' THEN v_item -> 'media_items'
        ELSE '[]'::jsonb
      END;

      IF v_item_body = '' AND jsonb_array_length(v_item_media) = 0 THEN
        CONTINUE;
      END IF;

      v_item_id := NULL;
      v_item_id_text := btrim(coalesce(v_item ->> 'id', ''));
      IF v_item_id_text ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' THEN
        v_item_id := v_item_id_text::uuid;
      END IF;

      v_existing_child_id := NULL;
      IF v_item_id IS NOT NULL THEN
        SELECT id INTO v_existing_child_id
          FROM public.posts
         WHERE id = v_item_id
           AND author_id = v_uid
           AND thread_root_id = v_post.id
           AND status = 'scheduled'
           AND deleted_at IS NULL
         LIMIT 1;
      END IF;

      IF v_existing_child_id IS NOT NULL THEN
        UPDATE public.posts
           SET body = v_item_body,
               media_json = v_item_media,
               parent_post_id = v_prev_id,
               thread_position = v_item_idx,
               scheduled_for = v_post.scheduled_for,
               reply_policy = v_post.reply_policy,
               edited_at = now(),
               deleted_at = NULL
         WHERE id = v_existing_child_id;
        v_prev_id := v_existing_child_id;
        v_kept_ids := array_append(v_kept_ids, v_existing_child_id);
      ELSE
        INSERT INTO public.posts (
          author_id, kind, campus, body, media_json, reply_policy,
          status, scheduled_for, thread_root_id, parent_post_id, thread_position
        )
        VALUES (
          v_uid, 'pulse', v_post.campus, v_item_body, v_item_media, v_post.reply_policy,
          'scheduled', v_post.scheduled_for, v_post.id, v_prev_id, v_item_idx
        )
        RETURNING id INTO v_new_child_id;
        v_prev_id := v_new_child_id;
        v_kept_ids := array_append(v_kept_ids, v_new_child_id);
      END IF;
    END LOOP;

    -- Soft-delete removed child scheduled posts
    UPDATE public.posts
       SET deleted_at = now()
     WHERE author_id = v_uid
       AND thread_root_id = v_post.id
       AND status = 'scheduled'
       AND deleted_at IS NULL
       AND NOT (id = ANY(v_kept_ids));
  ELSIF p_scheduled_for IS NOT NULL THEN
    UPDATE public.posts
       SET scheduled_for = p_scheduled_for,
           edited_at = now()
     WHERE author_id = v_uid
       AND deleted_at IS NULL
       AND (id = v_root_id OR thread_root_id = v_root_id)
       AND id <> p_post_id;
  END IF;

  -- Build ordered thread_items snapshot for client sync
  SELECT coalesce(jsonb_agg(
    jsonb_build_object(
      'id', t.id,
      'text', t.body,
      'media_items', coalesce(t.media_json, '[]'::jsonb),
      'position', t.thread_position
    ) ORDER BY t.thread_position ASC, t.created_at ASC
  ), '[]'::jsonb)
  INTO v_thread_out
  FROM public.posts t
  WHERE t.author_id = v_uid
    AND t.status = 'scheduled'
    AND t.deleted_at IS NULL
    AND (t.id = v_root_id OR t.thread_root_id = v_root_id);

  RETURN jsonb_build_object(
    'ok', true,
    'id', v_post.id,
    'body', v_post.body,
    'title', v_post.title,
    'scheduled_for', v_post.scheduled_for,
    'media_json', v_post.media_json,
    'link_preview_json', v_post.link_preview_json,
    'poll_json', v_post.poll_json,
    'reply_policy', v_post.reply_policy,
    'community_slug', v_post.community_slug,
    'flair', v_post.flair,
    'edited_at', v_post.edited_at,
    'thread_items', v_thread_out
  );
END;
$function$;

GRANT EXECUTE ON FUNCTION public.update_own_scheduled_post(
  uuid, text, text, timestamptz, jsonb, jsonb, text, text, text, jsonb, jsonb
) TO authenticated;

-- -----------------------------------------------------------------------------
-- 2. The Square (Global Public Chat) schema, bans table, indexes & RLS
-- -----------------------------------------------------------------------------
ALTER TABLE public.conversations
  ADD COLUMN IF NOT EXISTS is_global_square boolean NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS slow_mode_seconds integer NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS is_read_only boolean NOT NULL DEFAULT false;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint WHERE conname = 'chk_conversations_slow_mode'
  ) THEN
    ALTER TABLE public.conversations
      ADD CONSTRAINT chk_conversations_slow_mode
      CHECK (slow_mode_seconds IN (0, 5, 15, 30, 60));
  END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS uq_conversations_global_square
  ON public.conversations (is_global_square)
  WHERE is_global_square = true;

ALTER TABLE public.conversation_members
  ADD COLUMN IF NOT EXISTS muted_until timestamptz NULL;

CREATE INDEX IF NOT EXISTS idx_conversation_members_conv_user
  ON public.conversation_members (conversation_id, user_id);

CREATE INDEX IF NOT EXISTS idx_messages_conv_sender_created
  ON public.messages (conversation_id, sender_id, created_at DESC);

CREATE TABLE IF NOT EXISTS public.conversation_bans (
  conversation_id uuid NOT NULL REFERENCES public.conversations(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  banned_by uuid NULL REFERENCES public.profiles(id) ON DELETE SET NULL,
  reason text NOT NULL DEFAULT '',
  banned_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (conversation_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_conversation_bans_user_id
  ON public.conversation_bans (user_id);

CREATE INDEX IF NOT EXISTS idx_conversation_bans_banned_by
  ON public.conversation_bans (banned_by);

ALTER TABLE public.conversation_bans ENABLE ROW LEVEL SECURITY;

GRANT SELECT ON public.conversation_bans TO authenticated;

CREATE OR REPLACE FUNCTION private.can_manage_square(
  p_conv_id uuid,
  p_require_admin boolean DEFAULT false
)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
  SELECT (
    private.is_kruz_admin()
    OR EXISTS (
      SELECT 1
      FROM public.conversations c
      WHERE c.id = p_conv_id
        AND c.created_by = (SELECT auth.uid())
    )
    OR EXISTS (
      SELECT 1
      FROM public.conversation_members m
      WHERE m.conversation_id = p_conv_id
        AND m.user_id = (SELECT auth.uid())
        AND (
          lower(coalesce(m.role, 'member')) IN ('owner', 'admin')
          OR (NOT p_require_admin AND lower(coalesce(m.role, 'member')) = 'mod')
        )
    )
  );
$function$;

DROP POLICY IF EXISTS conv_bans_select_policy ON public.conversation_bans;
CREATE POLICY conv_bans_select_policy
  ON public.conversation_bans
  FOR SELECT
  TO authenticated
  USING (
    user_id = (SELECT auth.uid())
    OR private.can_manage_square(conversation_id, false)
  );

-- Disallow leaving The Square via direct DELETE RLS
DROP POLICY IF EXISTS conv_members_delete_self ON public.conversation_members;
CREATE POLICY conv_members_delete_self
  ON public.conversation_members
  FOR DELETE
  TO authenticated
  USING (
    user_id = (SELECT auth.uid())
    AND NOT EXISTS (
      SELECT 1
      FROM public.conversations c
      WHERE c.id = conversation_members.conversation_id
        AND c.is_global_square = true
    )
  );

-- -----------------------------------------------------------------------------
-- 3. Seed The Square idempotently & backfill eligible accounts
-- -----------------------------------------------------------------------------
DO $$
DECLARE
  v_kruz_id uuid;
  v_fortune_id uuid;
  v_square_id uuid;
  v_count integer;
BEGIN
  SELECT id INTO v_kruz_id FROM public.profiles WHERE lower(handle) = 'kruz' LIMIT 1;
  SELECT id INTO v_fortune_id FROM public.profiles WHERE lower(handle) = 'fortune' LIMIT 1;
  IF v_kruz_id IS NULL THEN v_kruz_id := v_fortune_id; END IF;
  IF v_kruz_id IS NULL THEN
    SELECT id INTO v_kruz_id FROM public.profiles ORDER BY created_at ASC LIMIT 1;
  END IF;

  SELECT id INTO v_square_id
    FROM public.conversations
   WHERE is_global_square = true
   LIMIT 1;

  IF v_square_id IS NULL THEN
    INSERT INTO public.conversations (
      kind, title, topic, description, rules, accent_color,
      is_public, is_global_square, slow_mode_seconds, is_read_only, created_by
    )
    VALUES (
      'group',
      'The Square',
      'Global public chat for everyone on Kruz.',
      'The public town square for everyone on Kruz. Be respectful and follow community guidelines.',
      '["Be respectful to everyone", "No spam or self-promotion floods", "Follow Kruz community guidelines"]'::jsonb,
      '#FF4F04',
      true,
      true,
      0,
      false,
      v_kruz_id
    )
    RETURNING id INTO v_square_id;
  END IF;

  IF v_kruz_id IS NOT NULL THEN
    INSERT INTO public.conversation_members (conversation_id, user_id, role, pinned, request_status)
    VALUES (v_square_id, v_kruz_id, 'admin', true, 'accepted')
    ON CONFLICT (conversation_id, user_id) DO UPDATE
      SET role = 'admin', pinned = true, request_status = 'accepted';
  END IF;

  IF v_fortune_id IS NOT NULL THEN
    INSERT INTO public.conversation_members (conversation_id, user_id, role, pinned, request_status)
    VALUES (v_square_id, v_fortune_id, 'admin', true, 'accepted')
    ON CONFLICT (conversation_id, user_id) DO UPDATE
      SET role = 'admin', pinned = true, request_status = 'accepted';
  END IF;

  -- Backfill all eligible non-banned profiles not banned from The Square
  INSERT INTO public.conversation_members (conversation_id, user_id, role, pinned, request_status)
  SELECT v_square_id, p.id, 'member', true, 'accepted'
    FROM public.profiles p
   WHERE coalesce(p.is_banned, false) = false
     AND coalesce(p.account_status, 'active') <> 'suspended'
     AND NOT EXISTS (
       SELECT 1 FROM public.conversation_bans b
        WHERE b.conversation_id = v_square_id AND b.user_id = p.id
     )
  ON CONFLICT (conversation_id, user_id) DO UPDATE
    SET pinned = true, request_status = 'accepted';

  SELECT count(*)::integer INTO v_count
    FROM public.conversation_members
   WHERE conversation_id = v_square_id;

  UPDATE public.conversations
     SET members_count = v_count, updated_at = now()
   WHERE id = v_square_id;
END $$;

-- -----------------------------------------------------------------------------
-- 4. Auto-join trigger + ensure_the_square_membership RPC
-- -----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION private.trg_profiles_auto_join_square()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_square_id uuid;
  v_count integer;
BEGIN
  IF coalesce(NEW.is_banned, false) OR coalesce(NEW.account_status, 'active') = 'suspended' THEN
    RETURN NEW;
  END IF;

  SELECT id INTO v_square_id FROM public.conversations WHERE is_global_square = true LIMIT 1;
  IF v_square_id IS NULL THEN
    RETURN NEW;
  END IF;

  IF EXISTS (
    SELECT 1 FROM public.conversation_bans
     WHERE conversation_id = v_square_id AND user_id = NEW.id
  ) THEN
    RETURN NEW;
  END IF;

  INSERT INTO public.conversation_members (conversation_id, user_id, role, pinned, request_status)
  VALUES (v_square_id, NEW.id, 'member', true, 'accepted')
  ON CONFLICT (conversation_id, user_id) DO NOTHING;

  SELECT count(*)::integer INTO v_count
    FROM public.conversation_members
   WHERE conversation_id = v_square_id;

  UPDATE public.conversations SET members_count = v_count WHERE id = v_square_id;
  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_profiles_auto_join_square ON public.profiles;
CREATE TRIGGER trg_profiles_auto_join_square
  AFTER INSERT ON public.profiles
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_profiles_auto_join_square();

CREATE OR REPLACE FUNCTION public.ensure_the_square_membership()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_conv public.conversations%ROWTYPE;
  v_prof public.profiles%ROWTYPE;
  v_ban_reason text;
  v_banned boolean := false;
  v_member public.conversation_members%ROWTYPE;
  v_count integer;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_authenticated');
  END IF;

  SELECT * INTO v_conv FROM public.conversations WHERE is_global_square = true LIMIT 1;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'square_missing');
  END IF;

  SELECT * INTO v_prof FROM public.profiles WHERE id = v_uid;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'profile_missing');
  END IF;

  SELECT reason INTO v_ban_reason
    FROM public.conversation_bans
   WHERE conversation_id = v_conv.id AND user_id = v_uid;
  v_banned := FOUND;

  IF v_banned OR coalesce(v_prof.is_banned, false) OR coalesce(v_prof.account_status, 'active') = 'suspended' THEN
    RETURN jsonb_build_object(
      'ok', true,
      'conversation_id', v_conv.id,
      'banned', true,
      'ban_reason', coalesce(v_ban_reason, CASE WHEN v_prof.is_banned THEN v_prof.ban_reason ELSE 'Account restricted' END),
      'is_member', false,
      'slow_mode_seconds', v_conv.slow_mode_seconds,
      'is_read_only', v_conv.is_read_only
    );
  END IF;

  SELECT * INTO v_member
    FROM public.conversation_members
   WHERE conversation_id = v_conv.id AND user_id = v_uid;

  IF NOT FOUND THEN
    INSERT INTO public.conversation_members (conversation_id, user_id, role, pinned, request_status)
    VALUES (
      v_conv.id,
      v_uid,
      CASE WHEN private.is_kruz_admin() THEN 'admin' ELSE 'member' END,
      true,
      'accepted'
    )
    ON CONFLICT (conversation_id, user_id) DO UPDATE SET pinned = true, request_status = 'accepted'
    RETURNING * INTO v_member;

    SELECT count(*)::integer INTO v_count
      FROM public.conversation_members
     WHERE conversation_id = v_conv.id;

    UPDATE public.conversations SET members_count = v_count WHERE id = v_conv.id;
  ELSIF NOT coalesce(v_member.pinned, false) THEN
    UPDATE public.conversation_members SET pinned = true
     WHERE conversation_id = v_conv.id AND user_id = v_uid
     RETURNING * INTO v_member;
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'conversation_id', v_conv.id,
    'banned', false,
    'is_member', true,
    'role', coalesce(v_member.role, 'member'),
    'muted_until', v_member.muted_until,
    'slow_mode_seconds', v_conv.slow_mode_seconds,
    'is_read_only', v_conv.is_read_only
  );
END;
$function$;

GRANT EXECUTE ON FUNCTION public.ensure_the_square_membership() TO authenticated;

-- -----------------------------------------------------------------------------
-- 5. Scalability triggers & moderation enforcement trigger
-- -----------------------------------------------------------------------------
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
    FROM public.conversations WHERE id = NEW.conversation_id;

  IF v_kind <> 'group' OR v_is_square THEN
    RETURN NEW;
  END IF;

  SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name
    FROM public.profiles WHERE id = NEW.user_id;

  FOR v_rec IN
    SELECT DISTINCT uid FROM (
      SELECT v_creator_id AS uid WHERE v_creator_id IS NOT NULL
      UNION
      SELECT user_id AS uid FROM public.conversation_members
       WHERE conversation_id = NEW.conversation_id AND lower(coalesce(role, 'member')) IN ('owner', 'admin')
    ) admins
    WHERE admins.uid <> NEW.user_id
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

CREATE OR REPLACE FUNCTION private.trg_messages_increment_unread()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_is_square boolean := false;
BEGIN
  IF NEW.unsent_at IS NOT NULL THEN
    RETURN NEW;
  END IF;

  SELECT coalesce(is_global_square, false) INTO v_is_square
    FROM public.conversations
   WHERE id = NEW.conversation_id;

  IF v_is_square THEN
    UPDATE public.conversation_members
       SET unread_count = LEAST(COALESCE(unread_count, 0) + 1, 99)
     WHERE conversation_id = NEW.conversation_id
       AND user_id <> NEW.sender_id
       AND coalesce(muted, false) = false
       AND coalesce(request_status, 'accepted') = 'accepted'
       AND COALESCE(unread_count, 0) < 99;
  ELSE
    UPDATE public.conversation_members
       SET unread_count = COALESCE(unread_count, 0) + 1
     WHERE conversation_id = NEW.conversation_id
       AND user_id <> NEW.sender_id
       AND coalesce(request_status, 'accepted') = 'accepted';
  END IF;

  UPDATE public.conversations
     SET updated_at = now()
   WHERE id = NEW.conversation_id;

  RETURN NEW;
END;
$function$;

CREATE OR REPLACE FUNCTION private.trg_notify_message()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_conv_kind text := 'dm';
  v_is_square boolean := false;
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
  v_reply_owner uuid;
  v_extra jsonb;
  v_msg_count int := 0;
BEGIN
  IF NEW.unsent_at IS NOT NULL THEN
    RETURN NEW;
  END IF;

  IF coalesce(current_setting('app.kruz_skip_msg_notify', true), '') = '1'
     OR v_att_kind = 'wallet_transfer' THEN
    RETURN NEW;
  END IF;

  SELECT coalesce(kind, 'dm'), coalesce(is_global_square, false), nullif(btrim(title), ''), nullif(avatar_url, '')
    INTO v_conv_kind, v_is_square, v_group_title, v_group_avatar_url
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

  -- Global Square: avoid full-room fan-out; only notify direct reply target if unmuted
  IF v_is_square THEN
    IF NEW.reply_to_id IS NOT NULL THEN
      SELECT m.sender_id INTO v_reply_owner
        FROM public.messages m
       WHERE m.id = NEW.reply_to_id
         AND m.conversation_id = NEW.conversation_id
         AND m.unsent_at IS NULL
         AND m.sender_id <> NEW.sender_id;

      IF v_reply_owner IS NOT NULL AND EXISTS (
        SELECT 1 FROM public.conversation_members cm
         WHERE cm.conversation_id = NEW.conversation_id
           AND cm.user_id = v_reply_owner
           AND coalesce(cm.muted, false) = false
           AND (cm.snoozed_until IS NULL OR cm.snoozed_until <= now())
      ) THEN
        PERFORM private.enqueue_kruz_notification(
          v_reply_owner,
          NEW.sender_id,
          'message',
          coalesce(v_group_title, 'The Square'),
          v_sender_name || ' replied: ' || v_body,
          'chat',
          NULL,
          'kruz_messages',
          jsonb_strip_nulls(jsonb_build_object(
            'conversation_id', NEW.conversation_id,
            'conversation_kind', 'group',
            'is_global_square', true,
            'group_title', coalesce(v_group_title, 'The Square'),
            'group_avatar_url', v_group_avatar_url,
            'message_id', NEW.id,
            'sender_name', v_sender_name,
            'sender_handle', nullif(v_sender_handle, ''),
            'sender_avatar_url', v_sender_avatar_url
          ))
        );
      END IF;
    END IF;
    RETURN NEW;
  END IF;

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
    SELECT cm.user_id, coalesce(cm.request_status, 'accepted') AS req_status
      FROM public.conversation_members cm
     WHERE cm.conversation_id = NEW.conversation_id
       AND cm.user_id <> NEW.sender_id
       AND coalesce(cm.muted, false) = false
       AND coalesce(cm.request_status, 'accepted') NOT IN ('declined', 'blocked')
       AND (cm.snoozed_until IS NULL OR cm.snoozed_until <= now())
  LOOP
    IF v_member.req_status = 'pending' THEN
      SELECT count(*)::int INTO v_msg_count
        FROM public.messages m
       WHERE m.conversation_id = NEW.conversation_id
         AND m.unsent_at IS NULL;
      IF v_msg_count <= 1 THEN
        PERFORM private.enqueue_kruz_notification(
          v_member.user_id,
          NEW.sender_id,
          'message',
          v_sender_name || ' sent a message request',
          'Review in Requests before replying.',
          'chat',
          NULL,
          'kruz_messages',
          v_extra || jsonb_build_object('is_message_request', true)
        );
      END IF;
    ELSE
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
    END IF;
  END LOOP;

  RETURN NEW;
END;
$function$;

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
  v_is_staff boolean := false;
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

  IF NOT FOUND OR NOT coalesce(v_conv.is_global_square, false) THEN
    RETURN NEW;
  END IF;

  SELECT role, muted_until INTO v_role, v_muted_until
    FROM public.conversation_members
   WHERE conversation_id = NEW.conversation_id
     AND user_id = NEW.sender_id;

  v_is_staff := (
    private.is_kruz_admin()
    OR v_conv.created_by = NEW.sender_id
    OR lower(coalesce(v_role, 'member')) IN ('owner', 'admin', 'mod')
  );

  IF v_is_staff THEN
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
        RAISE EXCEPTION 'square_slow_mode: Wait %s before sending another message.', v_remaining;
      END IF;
    END IF;
  END IF;

  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_enforce_square_moderation ON public.messages;
CREATE TRIGGER trg_enforce_square_moderation
  BEFORE INSERT ON public.messages
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_enforce_square_moderation();

-- -----------------------------------------------------------------------------
-- 6. Guard leave_group_chat, toggle_pin_conversation, toggle_pin_message
-- -----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.leave_group_chat(p_conversation_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_is_square boolean := false;
  v_count integer;
  v_next_admin uuid;
  v_actor text;
  v_was_member boolean := false;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;

  SELECT coalesce(is_global_square, false) INTO v_is_square
    FROM public.conversations
   WHERE id = p_conversation_id;

  IF v_is_square THEN
    RETURN jsonb_build_object('ok', false, 'error', 'cannot_leave_square');
  END IF;

  DELETE FROM public.conversation_members
   WHERE conversation_id = p_conversation_id AND user_id = v_uid
  RETURNING true INTO v_was_member;

  SELECT count(*)::integer INTO v_count
    FROM public.conversation_members
   WHERE conversation_id = p_conversation_id;

  IF v_count > 0 AND NOT EXISTS (
    SELECT 1 FROM public.conversation_members
     WHERE conversation_id = p_conversation_id AND role = 'admin'
  ) THEN
    SELECT user_id INTO v_next_admin
      FROM public.conversation_members
     WHERE conversation_id = p_conversation_id
     ORDER BY joined_at ASC LIMIT 1;
    IF v_next_admin IS NOT NULL THEN
      UPDATE public.conversation_members SET role = 'admin'
       WHERE conversation_id = p_conversation_id AND user_id = v_next_admin;
    END IF;
  END IF;

  IF coalesce(v_was_member, false) AND v_count > 0 THEN
    SELECT coalesce(nullif(btrim(display_name), ''), nullif(btrim(handle), ''), 'Member')
      INTO v_actor
      FROM public.profiles WHERE id = v_uid;

    INSERT INTO public.messages (conversation_id, sender_id, body, media_type, status)
    VALUES (p_conversation_id, v_uid, coalesce(v_actor, 'Member') || ' left', 'system', 'seen');
  END IF;

  UPDATE public.conversations SET members_count = v_count, updated_at = now()
   WHERE id = p_conversation_id;
  RETURN jsonb_build_object('ok', true, 'conversation_id', p_conversation_id, 'members_count', v_count);
END;
$function$;

CREATE OR REPLACE FUNCTION public.toggle_pin_conversation(p_conversation_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_tier text;
  v_limit int;
  v_count int;
  v_cur_pinned boolean;
  v_is_square boolean := false;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_authenticated');
  END IF;

  SELECT coalesce(c.is_global_square, false) INTO v_is_square
    FROM public.conversations c
   WHERE c.id = p_conversation_id;

  IF v_is_square THEN
    RETURN jsonb_build_object('ok', false, 'error', 'square_always_pinned', 'pinned', true);
  END IF;

  SELECT cm.pinned INTO v_cur_pinned
    FROM public.conversation_members cm
   WHERE cm.conversation_id = p_conversation_id AND cm.user_id = v_uid;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_a_member');
  END IF;

  SELECT coalesce(p.account_tier, 'free') INTO v_tier
    FROM public.profiles p
   WHERE p.id = v_uid;

  v_limit := public.kruz_pin_chat_limit(v_tier);

  IF coalesce(v_cur_pinned, false) THEN
    UPDATE public.conversation_members
       SET pinned = false
     WHERE conversation_id = p_conversation_id AND user_id = v_uid;

    SELECT count(*)::int INTO v_count
      FROM public.conversation_members cm
      JOIN public.conversations c ON c.id = cm.conversation_id
     WHERE cm.user_id = v_uid AND cm.pinned = true AND coalesce(c.is_global_square, false) = false;

    RETURN jsonb_build_object('ok', true, 'pinned', false, 'count', v_count, 'limit', v_limit, 'tier', coalesce(v_tier, 'free'));
  END IF;

  SELECT count(*)::int INTO v_count
    FROM public.conversation_members cm
    JOIN public.conversations c ON c.id = cm.conversation_id
   WHERE cm.user_id = v_uid AND cm.pinned = true AND coalesce(c.is_global_square, false) = false;

  IF v_count >= v_limit THEN
    RETURN jsonb_build_object('ok', false, 'error', 'limit_reached', 'count', v_count, 'limit', v_limit, 'tier', coalesce(v_tier, 'free'));
  END IF;

  UPDATE public.conversation_members
     SET pinned = true
   WHERE conversation_id = p_conversation_id AND user_id = v_uid;

  SELECT count(*)::int INTO v_count
    FROM public.conversation_members cm
    JOIN public.conversations c ON c.id = cm.conversation_id
   WHERE cm.user_id = v_uid AND cm.pinned = true AND coalesce(c.is_global_square, false) = false;

  RETURN jsonb_build_object('ok', true, 'pinned', true, 'count', v_count, 'limit', v_limit, 'tier', coalesce(v_tier, 'free'));
END;
$function$;

CREATE OR REPLACE FUNCTION public.toggle_pin_message(p_conversation_id uuid, p_message_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_tier text;
  v_limit int;
  v_count int;
  v_exists boolean;
  v_msg_ok boolean;
  v_is_square boolean := false;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'not_authenticated');
  END IF;

  SELECT coalesce(c.is_global_square, false) INTO v_is_square
    FROM public.conversations c
   WHERE c.id = p_conversation_id;

  IF v_is_square THEN
    IF NOT private.can_manage_square(p_conversation_id, false) THEN
      RETURN jsonb_build_object('ok', false, 'error', 'mod_only');
    END IF;
    v_limit := 10;
  ELSE
    IF NOT EXISTS (
      SELECT 1 FROM public.conversation_members cm
       WHERE cm.conversation_id = p_conversation_id AND cm.user_id = v_uid
    ) THEN
      RETURN jsonb_build_object('ok', false, 'error', 'not_a_member');
    END IF;
    SELECT coalesce(p.account_tier, 'free') INTO v_tier
      FROM public.profiles p
     WHERE p.id = v_uid;
    v_limit := public.kruz_pin_message_limit(v_tier);
  END IF;

  SELECT EXISTS (
    SELECT 1 FROM public.messages m
     WHERE m.id = p_message_id
       AND m.conversation_id = p_conversation_id
       AND m.unsent_at IS NULL
  ) INTO v_msg_ok;

  IF NOT v_msg_ok THEN
    RETURN jsonb_build_object('ok', false, 'error', 'message_not_found');
  END IF;

  SELECT EXISTS (
    SELECT 1 FROM public.pinned_messages pm
     WHERE pm.conversation_id = p_conversation_id AND pm.message_id = p_message_id
  ) INTO v_exists;

  IF v_exists THEN
    DELETE FROM public.pinned_messages
     WHERE conversation_id = p_conversation_id AND message_id = p_message_id;

    SELECT count(*)::int INTO v_count
      FROM public.pinned_messages
     WHERE conversation_id = p_conversation_id;

    RETURN jsonb_build_object('ok', true, 'pinned', false, 'count', v_count, 'limit', v_limit, 'tier', coalesce(v_tier, 'free'));
  END IF;

  SELECT count(*)::int INTO v_count
    FROM public.pinned_messages
   WHERE conversation_id = p_conversation_id;

  IF v_count >= v_limit THEN
    RETURN jsonb_build_object('ok', false, 'error', 'limit_reached', 'count', v_count, 'limit', v_limit, 'tier', coalesce(v_tier, 'free'));
  END IF;

  INSERT INTO public.pinned_messages (conversation_id, message_id, pinned_by)
  VALUES (p_conversation_id, p_message_id, v_uid)
  ON CONFLICT (conversation_id, message_id) DO NOTHING;

  SELECT count(*)::int INTO v_count
    FROM public.pinned_messages
   WHERE conversation_id = p_conversation_id;

  RETURN jsonb_build_object('ok', true, 'pinned', true, 'count', v_count, 'limit', v_limit, 'tier', coalesce(v_tier, 'free'));
END;
$function$;

-- -----------------------------------------------------------------------------
-- 7. The Square Management RPCs (Admin Panel + In-App Manage Sheet)
-- -----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.get_the_square_admin_overview(
  p_msg_limit integer DEFAULT 60,
  p_member_query text DEFAULT '',
  p_member_limit integer DEFAULT 80
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_conv public.conversations%ROWTYPE;
  v_q text := lower(btrim(coalesce(p_member_query, '')));
  v_msgs jsonb;
  v_members jsonb;
  v_bans jsonb;
  v_mod_count integer := 0;
  v_ban_count integer := 0;
  v_member_count integer := 0;
BEGIN
  SELECT * INTO v_conv FROM public.conversations WHERE is_global_square = true LIMIT 1;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'The Square has not been initialized.');
  END IF;

  IF NOT private.can_manage_square(v_conv.id, false) THEN
    RAISE EXCEPTION 'Moderator or admin access required';
  END IF;

  SELECT count(*)::integer INTO v_member_count
    FROM public.conversation_members WHERE conversation_id = v_conv.id;

  SELECT count(*)::integer INTO v_mod_count
    FROM public.conversation_members
   WHERE conversation_id = v_conv.id
     AND lower(coalesce(role, 'member')) IN ('owner', 'admin', 'mod');

  SELECT count(*)::integer INTO v_ban_count
    FROM public.conversation_bans WHERE conversation_id = v_conv.id;

  SELECT coalesce(jsonb_agg(row_to_json(m)::jsonb), '[]'::jsonb)
    INTO v_msgs
    FROM (
      SELECT
        msg.id,
        msg.sender_id,
        coalesce(p.handle, '') AS sender_handle,
        coalesce(nullif(p.display_name, ''), p.handle, 'User') AS sender_name,
        p.avatar_url AS sender_avatar_url,
        coalesce(cm.role, 'member') AS sender_role,
        msg.body,
        msg.media_url,
        msg.media_type,
        msg.is_voice_note,
        msg.unsent_at,
        msg.created_at,
        EXISTS (
          SELECT 1 FROM public.pinned_messages pm
           WHERE pm.conversation_id = v_conv.id AND pm.message_id = msg.id
        ) AS is_pinned
      FROM public.messages msg
      LEFT JOIN public.profiles p ON p.id = msg.sender_id
      LEFT JOIN public.conversation_members cm
        ON cm.conversation_id = v_conv.id AND cm.user_id = msg.sender_id
      WHERE msg.conversation_id = v_conv.id
        AND msg.unsent_at IS NULL
        AND coalesce(msg.media_type, '') <> 'system'
      ORDER BY msg.created_at DESC
      LIMIT GREATEST(1, LEAST(coalesce(p_msg_limit, 60), 150))
    ) m;

  SELECT coalesce(jsonb_agg(row_to_json(mb)::jsonb), '[]'::jsonb)
    INTO v_members
    FROM (
      SELECT
        cm.user_id,
        coalesce(p.handle, '') AS handle,
        coalesce(nullif(p.display_name, ''), p.handle, 'User') AS display_name,
        p.avatar_url,
        coalesce(p.account_tier, 'free') AS account_tier,
        coalesce(cm.role, 'member') AS role,
        cm.muted_until,
        cm.joined_at
      FROM public.conversation_members cm
      JOIN public.profiles p ON p.id = cm.user_id
      WHERE cm.conversation_id = v_conv.id
        AND (
          v_q = ''
          OR lower(coalesce(p.handle, '')) LIKE '%' || v_q || '%'
          OR lower(coalesce(p.display_name, '')) LIKE '%' || v_q || '%'
        )
      ORDER BY
        CASE lower(coalesce(cm.role, 'member'))
          WHEN 'owner' THEN 0
          WHEN 'admin' THEN 1
          WHEN 'mod' THEN 2
          ELSE 3
        END,
        (cm.muted_until IS NOT NULL AND cm.muted_until > now()) DESC,
        cm.joined_at DESC
      LIMIT GREATEST(1, LEAST(coalesce(p_member_limit, 80), 200))
    ) mb;

  SELECT coalesce(jsonb_agg(row_to_json(bn)::jsonb), '[]'::jsonb)
    INTO v_bans
    FROM (
      SELECT
        b.user_id,
        coalesce(p.handle, '') AS handle,
        coalesce(nullif(p.display_name, ''), p.handle, 'User') AS display_name,
        p.avatar_url,
        b.reason,
        b.banned_at,
        coalesce(bp.handle, '') AS banned_by_handle
      FROM public.conversation_bans b
      JOIN public.profiles p ON p.id = b.user_id
      LEFT JOIN public.profiles bp ON bp.id = b.banned_by
      WHERE b.conversation_id = v_conv.id
      ORDER BY b.banned_at DESC
      LIMIT 150
    ) bn;

  RETURN jsonb_build_object(
    'ok', true,
    'square', jsonb_build_object(
      'id', v_conv.id,
      'title', v_conv.title,
      'description', v_conv.description,
      'avatar_url', v_conv.avatar_url,
      'slow_mode_seconds', v_conv.slow_mode_seconds,
      'is_read_only', v_conv.is_read_only,
      'members_count', v_member_count,
      'moderators_count', v_mod_count,
      'banned_count', v_ban_count,
      'updated_at', v_conv.updated_at
    ),
    'can_admin', private.can_manage_square(v_conv.id, true),
    'messages', v_msgs,
    'members', v_members,
    'bans', v_bans
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.update_the_square_settings(
  p_title text DEFAULT NULL,
  p_description text DEFAULT NULL,
  p_avatar_url text DEFAULT NULL,
  p_slow_mode_seconds integer DEFAULT NULL,
  p_is_read_only boolean DEFAULT NULL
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

  IF p_slow_mode_seconds IS NOT NULL AND p_slow_mode_seconds NOT IN (0, 5, 15, 30, 60) THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Slow mode must be 0, 5, 15, 30, or 60 seconds.');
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

CREATE OR REPLACE FUNCTION public.manage_square_member(
  p_target_user_id uuid,
  p_action text,
  p_duration_minutes integer DEFAULT NULL,
  p_reason text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_conv public.conversations%ROWTYPE;
  v_action text := lower(btrim(coalesce(p_action, '')));
  v_is_admin boolean := false;
  v_is_mod boolean := false;
  v_target_role text;
  v_muted_until timestamptz;
  v_count integer;
  v_clean_reason text := left(btrim(coalesce(p_reason, '')), 240);
BEGIN
  SELECT * INTO v_conv FROM public.conversations WHERE is_global_square = true LIMIT 1;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'The Square has not been initialized.');
  END IF;

  v_is_admin := private.can_manage_square(v_conv.id, true);
  v_is_mod := private.can_manage_square(v_conv.id, false);
  IF NOT v_is_mod THEN
    RAISE EXCEPTION 'Moderator or admin access required';
  END IF;

  IF p_target_user_id IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Target user is required.');
  END IF;

  SELECT role INTO v_target_role
    FROM public.conversation_members
   WHERE conversation_id = v_conv.id AND user_id = p_target_user_id;

  IF v_action IN ('promote_mod', 'demote_mod') THEN
    IF NOT v_is_admin THEN
      RAISE EXCEPTION 'Only Square admins can promote or demote moderators';
    END IF;
    IF p_target_user_id = v_conv.created_by OR lower(coalesce(v_target_role, '')) IN ('owner', 'admin') THEN
      RETURN jsonb_build_object('ok', false, 'error', 'Cannot change an admin role.');
    END IF;
    UPDATE public.conversation_members
       SET role = CASE WHEN v_action = 'promote_mod' THEN 'mod' ELSE 'member' END
     WHERE conversation_id = v_conv.id AND user_id = p_target_user_id;

  ELSIF v_action = 'mute' THEN
    IF p_target_user_id = v_conv.created_by OR lower(coalesce(v_target_role, '')) IN ('owner', 'admin') THEN
      RETURN jsonb_build_object('ok', false, 'error', 'Cannot time out a Square admin.');
    END IF;
    IF lower(coalesce(v_target_role, '')) = 'mod' AND NOT v_is_admin THEN
      RETURN jsonb_build_object('ok', false, 'error', 'Only admins can time out a moderator.');
    END IF;
    v_muted_until := now() + make_interval(mins => GREATEST(1, LEAST(coalesce(p_duration_minutes, 60), 43200)));
    UPDATE public.conversation_members
       SET muted_until = v_muted_until
     WHERE conversation_id = v_conv.id AND user_id = p_target_user_id;

  ELSIF v_action = 'unmute' THEN
    UPDATE public.conversation_members
       SET muted_until = NULL
     WHERE conversation_id = v_conv.id AND user_id = p_target_user_id;

  ELSIF v_action = 'ban' THEN
    IF p_target_user_id = v_conv.created_by OR lower(coalesce(v_target_role, '')) IN ('owner', 'admin') THEN
      RETURN jsonb_build_object('ok', false, 'error', 'Cannot ban a Square admin.');
    END IF;
    IF lower(coalesce(v_target_role, '')) = 'mod' AND NOT v_is_admin THEN
      RETURN jsonb_build_object('ok', false, 'error', 'Only admins can ban a moderator.');
    END IF;

    INSERT INTO public.conversation_bans (conversation_id, user_id, banned_by, reason, banned_at)
    VALUES (v_conv.id, p_target_user_id, v_uid, v_clean_reason, now())
    ON CONFLICT (conversation_id, user_id) DO UPDATE
      SET banned_by = v_uid, reason = v_clean_reason, banned_at = now();

    DELETE FROM public.conversation_members
     WHERE conversation_id = v_conv.id AND user_id = p_target_user_id;

  ELSIF v_action = 'unban' THEN
    IF NOT v_is_admin AND NOT v_is_mod THEN
      RAISE EXCEPTION 'Moderator or admin access required';
    END IF;
    DELETE FROM public.conversation_bans
     WHERE conversation_id = v_conv.id AND user_id = p_target_user_id;

    -- Re-join automatically if profile is not globally banned/suspended
    IF EXISTS (
      SELECT 1 FROM public.profiles p
       WHERE p.id = p_target_user_id
         AND coalesce(p.is_banned, false) = false
         AND coalesce(p.account_status, 'active') <> 'suspended'
    ) THEN
      INSERT INTO public.conversation_members (conversation_id, user_id, role, pinned, request_status)
      VALUES (v_conv.id, p_target_user_id, 'member', true, 'accepted')
      ON CONFLICT (conversation_id, user_id) DO UPDATE
        SET pinned = true, request_status = 'accepted';
    END IF;

  ELSE
    RETURN jsonb_build_object('ok', false, 'error', 'Unsupported action: ' || v_action);
  END IF;

  SELECT count(*)::integer INTO v_count
    FROM public.conversation_members
   WHERE conversation_id = v_conv.id;

  UPDATE public.conversations SET members_count = v_count, updated_at = now()
   WHERE id = v_conv.id;

  IF private.is_kruz_admin() AND v_uid IS NOT NULL THEN
    INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
    VALUES (
      v_uid,
      coalesce((SELECT email FROM auth.users WHERE id = v_uid), 'admin@kruz'),
      'square_' || v_action,
      'profile',
      p_target_user_id::text,
      jsonb_strip_nulls(jsonb_build_object(
        'conversation_id', v_conv.id,
        'duration_minutes', CASE WHEN v_action = 'mute' THEN p_duration_minutes ELSE NULL END,
        'reason', nullif(v_clean_reason, '')
      ))
    );
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'action', v_action,
    'user_id', p_target_user_id,
    'muted_until', v_muted_until,
    'members_count', v_count
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.square_delete_message(p_message_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_conv public.conversations%ROWTYPE;
  v_msg public.messages%ROWTYPE;
BEGIN
  SELECT * INTO v_conv FROM public.conversations WHERE is_global_square = true LIMIT 1;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'The Square has not been initialized.');
  END IF;

  IF NOT private.can_manage_square(v_conv.id, false) THEN
    RAISE EXCEPTION 'Moderator or admin access required';
  END IF;

  SELECT * INTO v_msg
    FROM public.messages
   WHERE id = p_message_id AND conversation_id = v_conv.id;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Message not found in The Square.');
  END IF;

  PERFORM set_config('app.kruz_allow_msg_edit', '1', true);
  UPDATE public.messages
     SET unsent_at = now(),
         body = ''
   WHERE id = p_message_id;
  PERFORM set_config('app.kruz_allow_msg_edit', '', true);

  DELETE FROM public.pinned_messages
   WHERE conversation_id = v_conv.id AND message_id = p_message_id;

  IF private.is_kruz_admin() AND v_uid IS NOT NULL THEN
    INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
    VALUES (
      v_uid,
      coalesce((SELECT email FROM auth.users WHERE id = v_uid), 'admin@kruz'),
      'square_delete_message',
      'message',
      p_message_id::text,
      jsonb_build_object('conversation_id', v_conv.id, 'sender_id', v_msg.sender_id)
    );
  END IF;

  RETURN jsonb_build_object('ok', true, 'message_id', p_message_id);
END;
$function$;

CREATE OR REPLACE FUNCTION public.square_pin_message(
  p_message_id uuid,
  p_pin boolean DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_conv public.conversations%ROWTYPE;
  v_exists boolean := false;
  v_count integer;
BEGIN
  SELECT * INTO v_conv FROM public.conversations WHERE is_global_square = true LIMIT 1;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'The Square has not been initialized.');
  END IF;

  IF NOT private.can_manage_square(v_conv.id, false) THEN
    RAISE EXCEPTION 'Moderator or admin access required';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM public.messages
     WHERE id = p_message_id AND conversation_id = v_conv.id AND unsent_at IS NULL
  ) THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Message not found in The Square.');
  END IF;

  SELECT EXISTS (
    SELECT 1 FROM public.pinned_messages
     WHERE conversation_id = v_conv.id AND message_id = p_message_id
  ) INTO v_exists;

  IF p_pin IS FALSE OR (p_pin IS NULL AND v_exists) THEN
    DELETE FROM public.pinned_messages
     WHERE conversation_id = v_conv.id AND message_id = p_message_id;
    SELECT count(*)::integer INTO v_count
      FROM public.pinned_messages WHERE conversation_id = v_conv.id;
    RETURN jsonb_build_object('ok', true, 'pinned', false, 'count', v_count, 'limit', 10);
  END IF;

  SELECT count(*)::integer INTO v_count
    FROM public.pinned_messages WHERE conversation_id = v_conv.id;
  IF NOT v_exists AND v_count >= 10 THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Maximum of 10 pinned messages reached in The Square.');
  END IF;

  INSERT INTO public.pinned_messages (conversation_id, message_id, pinned_by)
  VALUES (v_conv.id, p_message_id, v_uid)
  ON CONFLICT (conversation_id, message_id) DO NOTHING;

  SELECT count(*)::integer INTO v_count
    FROM public.pinned_messages WHERE conversation_id = v_conv.id;

  RETURN jsonb_build_object('ok', true, 'pinned', true, 'count', v_count, 'limit', 10);
END;
$function$;

REVOKE EXECUTE ON FUNCTION public.update_own_scheduled_post(uuid, text, text, timestamptz, jsonb, jsonb, text, text, text, jsonb, jsonb) FROM PUBLIC, anon;
REVOKE EXECUTE ON FUNCTION public.ensure_the_square_membership() FROM PUBLIC, anon;
REVOKE EXECUTE ON FUNCTION public.get_the_square_admin_overview(integer, text, integer) FROM PUBLIC, anon;
REVOKE EXECUTE ON FUNCTION public.update_the_square_settings(text, text, text, integer, boolean) FROM PUBLIC, anon;
REVOKE EXECUTE ON FUNCTION public.manage_square_member(uuid, text, integer, text) FROM PUBLIC, anon;
REVOKE EXECUTE ON FUNCTION public.square_delete_message(uuid) FROM PUBLIC, anon;
REVOKE EXECUTE ON FUNCTION public.square_pin_message(uuid, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_the_square_admin_overview(integer, text, integer) TO authenticated;
GRANT EXECUTE ON FUNCTION public.update_the_square_settings(text, text, text, integer, boolean) TO authenticated;
GRANT EXECUTE ON FUNCTION public.manage_square_member(uuid, text, integer, text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.square_delete_message(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.square_pin_message(uuid, boolean) TO authenticated;
