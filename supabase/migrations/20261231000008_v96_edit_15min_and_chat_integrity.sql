-- v96: Fix editing for posts/captions/comments/replies/chats with strict 15-minute window + DM/group integrity fixes

-- 1. Enforce 15-minute edit window on published posts (open to all authors, no paywall block; scheduled posts stay editable anytime before publishing)
CREATE OR REPLACE FUNCTION public.edit_own_post(
  p_post_id uuid,
  p_body text DEFAULT NULL::text,
  p_title text DEFAULT NULL::text,
  p_media_json jsonb DEFAULT NULL::jsonb,
  p_flair text DEFAULT NULL::text,
  p_flair_id uuid DEFAULT NULL::uuid,
  p_sound_title text DEFAULT NULL::text,
  p_link_preview_json jsonb DEFAULT NULL::jsonb
)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_post public.posts%ROWTYPE; v_updated public.posts%ROWTYPE; v_is_scheduled boolean;
  v_next_body text; v_next_title text; v_next_media jsonb; v_next_lp jsonb;
  v_next_flair text; v_next_flair_id uuid; v_next_flair_color text; v_next_flair_text_color text; v_next_sound text;
  v_flair_row record; v_new_ver integer; v_old_mentions text[]; v_mention record; v_actor_name text; v_tab text;
  v_max_edits constant integer := 10;
  v_edit_window constant interval := interval '15 minutes';
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  SELECT * INTO v_post FROM public.posts WHERE id = p_post_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'Post not found'; END IF;
  IF v_post.deleted_at IS NOT NULL THEN RAISE EXCEPTION 'Post was deleted'; END IF;
  IF v_post.author_id <> v_uid THEN RAISE EXCEPTION 'You can only edit your own posts'; END IF;
  v_is_scheduled := (coalesce(v_post.status, 'published') = 'scheduled' OR (v_post.status IS NULL AND v_post.scheduled_for IS NOT NULL AND v_post.scheduled_for > now()));
  IF NOT v_is_scheduled THEN
    IF now() - coalesce(v_post.published_at, v_post.created_at) > v_edit_window THEN
      RAISE EXCEPTION 'Posts can only be edited within 15 minutes of posting';
    END IF;
    SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name FROM public.profiles WHERE id = v_uid;
    IF coalesce(v_post.edit_count, 0) >= v_max_edits THEN RAISE EXCEPTION 'Maximum edit limit reached for this post'; END IF;
  END IF;
  v_next_body := CASE WHEN p_body IS NOT NULL THEN left(btrim(p_body), 2000) ELSE coalesce(v_post.body, '') END;
  v_next_title := CASE WHEN p_title IS NOT NULL THEN NULLIF(left(btrim(p_title), 240), '') ELSE v_post.title END;
  IF p_media_json IS NOT NULL THEN
    IF jsonb_typeof(p_media_json) <> 'array' THEN RAISE EXCEPTION 'Media must be a JSON array'; END IF;
    IF jsonb_array_length(p_media_json) > 4 THEN RAISE EXCEPTION 'You can attach up to 4 media items'; END IF;
    v_next_media := p_media_json;
  ELSE
    v_next_media := coalesce(v_post.media_json, '[]'::jsonb);
  END IF;
  IF p_link_preview_json IS NULL THEN
    v_next_lp := v_post.link_preview_json;
  ELSIF jsonb_typeof(p_link_preview_json) = 'null' OR p_link_preview_json = '{}'::jsonb THEN
    v_next_lp := NULL;
  ELSIF jsonb_typeof(p_link_preview_json) = 'object' THEN
    IF octet_length(p_link_preview_json::text) > 8192 THEN
      RAISE EXCEPTION 'Link preview payload too large';
    END IF;
    IF NOT (p_link_preview_json ? 'url') OR NOT ((p_link_preview_json ->> 'url') ~* '^https?://') THEN
      RAISE EXCEPTION 'Link preview URL must start with http:// or https://';
    END IF;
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
    RAISE EXCEPTION 'Link preview must be a JSON object';
  END IF;
  v_next_flair := v_post.flair; v_next_flair_id := v_post.flair_id; v_next_flair_color := v_post.flair_color; v_next_flair_text_color := v_post.flair_text_color;
  IF p_flair_id IS NOT NULL THEN
    SELECT id, name, bg_color, text_color INTO v_flair_row FROM public.community_flairs WHERE id = p_flair_id AND lower(community_slug) = lower(coalesce(v_post.community_slug, '')) LIMIT 1;
    IF FOUND THEN v_next_flair_id := v_flair_row.id; v_next_flair := v_flair_row.name; v_next_flair_color := v_flair_row.bg_color; v_next_flair_text_color := v_flair_row.text_color; END IF;
  ELSIF p_flair IS NOT NULL THEN
    v_next_flair := NULLIF(left(btrim(p_flair), 64), '');
    IF v_next_flair IS NULL THEN v_next_flair_id := NULL; v_next_flair_color := NULL; v_next_flair_text_color := NULL; END IF;
  END IF;
  v_next_sound := CASE WHEN p_sound_title IS NOT NULL THEN NULLIF(left(btrim(p_sound_title), 120), '') ELSE v_post.sound_title END;
  IF v_post.kind = 'reel' THEN
    IF jsonb_array_length(v_next_media) = 0 AND v_next_body = '' THEN RAISE EXCEPTION 'Reel needs a video or caption'; END IF;
  ELSE
    IF v_next_body = '' AND coalesce(v_next_title, '') = '' AND jsonb_array_length(v_next_media) = 0 THEN RAISE EXCEPTION 'Post cannot be empty'; END IF;
  END IF;
  IF v_next_body = coalesce(v_post.body, '')
     AND v_next_title IS NOT DISTINCT FROM v_post.title
     AND v_next_media = coalesce(v_post.media_json, '[]'::jsonb)
     AND v_next_lp IS NOT DISTINCT FROM v_post.link_preview_json
     AND v_next_flair IS NOT DISTINCT FROM v_post.flair
     AND v_next_flair_id IS NOT DISTINCT FROM v_post.flair_id
     AND v_next_sound IS NOT DISTINCT FROM v_post.sound_title THEN
    RETURN jsonb_build_object(
      'ok', true, 'unchanged', true, 'id', v_post.id, 'kind', v_post.kind,
      'body', v_post.body, 'title', v_post.title, 'media_json', v_post.media_json,
      'link_preview_json', v_post.link_preview_json,
      'flair', v_post.flair, 'flair_id', v_post.flair_id, 'flair_color', v_post.flair_color, 'flair_text_color', v_post.flair_text_color,
      'sound_title', v_post.sound_title, 'edited_at', v_post.edited_at,
      'edit_count', coalesce(v_post.edit_count, 0), 'edits_remaining', greatest(0, v_max_edits - coalesce(v_post.edit_count, 0))
    );
  END IF;
  IF NOT v_is_scheduled THEN
    v_new_ver := coalesce(v_post.edit_count, 0) + 1;
    INSERT INTO public.post_edit_history (post_id, version_number, body, title, flair, flair_id, flair_color, flair_text_color, sound_title, media_json, edited_by, created_at)
    VALUES (v_post.id, v_new_ver, coalesce(v_post.body, ''), v_post.title, v_post.flair, v_post.flair_id, v_post.flair_color, v_post.flair_text_color, v_post.sound_title, coalesce(v_post.media_json, '[]'::jsonb), v_uid, coalesce(v_post.edited_at, v_post.published_at, v_post.created_at))
    ON CONFLICT (post_id, version_number) DO NOTHING;
  END IF;
  PERFORM set_config('app.kruz_allow_content_edit', '1', true);
  UPDATE public.posts
     SET body = v_next_body,
         title = v_next_title,
         media_json = v_next_media,
         link_preview_json = v_next_lp,
         flair = v_next_flair,
         flair_id = v_next_flair_id,
         flair_color = v_next_flair_color,
         flair_text_color = v_next_flair_text_color,
         sound_title = v_next_sound,
         edited_at = CASE WHEN v_is_scheduled THEN edited_at ELSE now() END,
         edit_count = CASE WHEN v_is_scheduled THEN edit_count ELSE coalesce(edit_count, 0) + 1 END
   WHERE id = p_post_id
  RETURNING * INTO v_updated;
  PERFORM set_config('app.kruz_allow_content_edit', '0', true);
  IF NOT v_is_scheduled AND NOT coalesce(v_updated.anonymous_mask, false) THEN
    SELECT coalesce(array_agg(DISTINCT lower(m[1])), ARRAY[]::text[]) INTO v_old_mentions FROM regexp_matches(coalesce(v_post.body, '') || ' ' || coalesce(v_post.title, ''), '@([A-Za-z0-9_]{2,32})', 'g') m;
    v_tab := CASE WHEN v_updated.kind = 'squad' THEN 'squads' WHEN v_updated.kind = 'reel' THEN 'reels' ELSE 'pulse' END;
    FOR v_mention IN
      SELECT DISTINCT pr.id AS uid FROM regexp_matches(coalesce(v_updated.body, '') || ' ' || coalesce(v_updated.title, ''), '@([A-Za-z0-9_]{2,32})', 'g') m
      JOIN public.profiles pr ON lower(pr.handle) = lower(m[1])
      WHERE NOT (lower(m[1]) = ANY(v_old_mentions)) AND pr.id <> v_uid
        AND NOT EXISTS (SELECT 1 FROM public.user_blocks ub WHERE (ub.blocker_id = v_uid AND ub.blocked_id = pr.id) OR (ub.blocker_id = pr.id AND ub.blocked_id = v_uid))
      LIMIT 20
    LOOP
      PERFORM private.enqueue_kruz_notification(v_mention.uid, v_uid, 'mention', coalesce(v_actor_name, 'Someone') || ' mentioned you', left(coalesce(nullif(v_updated.body, ''), v_updated.title, ''), 110), v_tab, v_updated.id, 'kruz_social_v2', jsonb_strip_nulls(jsonb_build_object('post_kind', v_updated.kind, 'community_slug', NULLIF(v_updated.community_slug, ''), 'edited', true)));
    END LOOP;
  END IF;
  RETURN jsonb_build_object(
    'ok', true, 'id', v_updated.id, 'kind', v_updated.kind,
    'body', v_updated.body, 'title', v_updated.title, 'media_json', v_updated.media_json,
    'link_preview_json', v_updated.link_preview_json,
    'flair', v_updated.flair, 'flair_id', v_updated.flair_id, 'flair_color', v_updated.flair_color, 'flair_text_color', v_updated.flair_text_color,
    'sound_title', v_updated.sound_title, 'edited_at', v_updated.edited_at,
    'edit_count', coalesce(v_updated.edit_count, 0), 'edits_remaining', greatest(0, v_max_edits - coalesce(v_updated.edit_count, 0))
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.edit_own_post(uuid, text, text, jsonb, text, uuid, text, jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.edit_own_post(uuid, text, text, jsonb, text, uuid, text, jsonb) TO authenticated, service_role;

-- 2. Enforce 15-minute edit window on comments and replies (open to all authors)
CREATE OR REPLACE FUNCTION public.edit_own_comment(
  p_comment_id uuid,
  p_body text DEFAULT NULL::text,
  p_media_url text DEFAULT NULL::text,
  p_clear_media boolean DEFAULT false
)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid()); v_actor_name text; v_row public.post_comments%ROWTYPE;
  v_post_deleted timestamptz; v_post_kind text; v_next_body text; v_next_media text;
  v_new_ver integer; v_old_mentions text[]; v_mention record; v_tab text;
  v_max_edits constant integer := 10;
  v_edit_window constant interval := interval '15 minutes';
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  SELECT * INTO v_row FROM public.post_comments WHERE id = p_comment_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'Comment not found'; END IF;
  IF v_row.deleted_at IS NOT NULL THEN RAISE EXCEPTION 'Comment was deleted'; END IF;
  IF v_row.author_id <> v_uid THEN RAISE EXCEPTION 'You can only edit your own comments'; END IF;
  IF now() - v_row.created_at > v_edit_window THEN
    RAISE EXCEPTION 'Comments and replies can only be edited within 15 minutes';
  END IF;
  SELECT deleted_at, kind INTO v_post_deleted, v_post_kind FROM public.posts WHERE id = v_row.post_id;
  IF v_post_deleted IS NOT NULL THEN RAISE EXCEPTION 'Parent post was deleted'; END IF;
  IF coalesce(v_row.edit_count, 0) >= v_max_edits THEN RAISE EXCEPTION 'Maximum edit limit reached for this comment'; END IF;
  SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name FROM public.profiles WHERE id = v_uid;
  v_next_body := CASE WHEN p_body IS NOT NULL THEN left(btrim(p_body), 1200) ELSE coalesce(v_row.body, '') END;
  v_next_media := CASE WHEN coalesce(p_clear_media, false) THEN NULL WHEN p_media_url IS NOT NULL THEN NULLIF(btrim(p_media_url), '') ELSE v_row.media_url END;
  IF v_next_body = '' AND v_next_media IS NULL THEN RAISE EXCEPTION 'Comment cannot be empty'; END IF;
  IF v_next_body = coalesce(v_row.body, '') AND v_next_media IS NOT DISTINCT FROM v_row.media_url THEN
    RETURN jsonb_build_object('ok', true, 'unchanged', true, 'id', v_row.id, 'post_id', v_row.post_id, 'body', v_row.body, 'media_url', v_row.media_url, 'edited_at', v_row.edited_at, 'edit_count', coalesce(v_row.edit_count, 0), 'edits_remaining', greatest(0, v_max_edits - coalesce(v_row.edit_count, 0)));
  END IF;
  v_new_ver := coalesce(v_row.edit_count, 0) + 1;
  INSERT INTO public.comment_edit_history (comment_id, post_id, version_number, body, media_url, edited_by, created_at)
  VALUES (v_row.id, v_row.post_id, v_new_ver, coalesce(v_row.body, ''), v_row.media_url, v_uid, coalesce(v_row.edited_at, v_row.created_at))
  ON CONFLICT (comment_id, version_number) DO NOTHING;
  SELECT coalesce(array_agg(DISTINCT lower(m[1])), ARRAY[]::text[]) INTO v_old_mentions FROM regexp_matches(coalesce(v_row.body, ''), '@([A-Za-z0-9_]{2,32})', 'g') m;
  PERFORM set_config('app.kruz_allow_content_edit', '1', true);
  UPDATE public.post_comments SET body = v_next_body, media_url = v_next_media, edited_at = now(), edit_count = coalesce(edit_count, 0) + 1 WHERE id = p_comment_id RETURNING * INTO v_row;
  PERFORM set_config('app.kruz_allow_content_edit', '0', true);
  IF NOT coalesce(v_row.anonymous_mask, false) THEN
    v_tab := CASE WHEN v_post_kind = 'squad' THEN 'squads' WHEN v_post_kind = 'reel' THEN 'reels' ELSE 'pulse' END;
    FOR v_mention IN
      SELECT DISTINCT pr.id AS uid FROM regexp_matches(coalesce(v_row.body, ''), '@([A-Za-z0-9_]{2,32})', 'g') m
      JOIN public.profiles pr ON lower(pr.handle) = lower(m[1])
      WHERE NOT (lower(m[1]) = ANY(v_old_mentions)) AND pr.id <> v_uid
        AND NOT EXISTS (SELECT 1 FROM public.user_blocks ub WHERE (ub.blocker_id = v_uid AND ub.blocked_id = pr.id) OR (ub.blocker_id = pr.id AND ub.blocked_id = v_uid))
      LIMIT 15
    LOOP
      PERFORM private.enqueue_kruz_notification(v_mention.uid, v_uid, 'mention', coalesce(v_actor_name, 'Someone') || ' mentioned you', left(coalesce(v_row.body, ''), 110), v_tab, v_row.post_id, 'kruz_social_v2', jsonb_strip_nulls(jsonb_build_object('comment_id', v_row.id, 'post_id', v_row.post_id, 'post_kind', v_post_kind, 'edited', true)));
    END LOOP;
  END IF;
  RETURN jsonb_build_object('ok', true, 'id', v_row.id, 'post_id', v_row.post_id, 'body', v_row.body, 'media_url', v_row.media_url, 'edited_at', v_row.edited_at, 'edit_count', coalesce(v_row.edit_count, 0), 'edits_remaining', greatest(0, v_max_edits - coalesce(v_row.edit_count, 0)));
END;
$function$;

REVOKE ALL ON FUNCTION public.edit_own_comment(uuid, text, text, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.edit_own_comment(uuid, text, text, boolean) TO authenticated, service_role;

-- 3. New RPC + BEFORE UPDATE guard trigger for DM & Group Chat messages (strict 15-minute edit window + tamper protection)
CREATE OR REPLACE FUNCTION public.edit_chat_message(
  p_message_id uuid,
  p_body text
)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_msg public.messages%ROWTYPE;
  v_clean text := left(btrim(coalesce(p_body, '')), 4000);
  v_edit_window constant interval := interval '15 minutes';
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF v_clean = '' THEN RAISE EXCEPTION 'Message cannot be empty'; END IF;

  SELECT * INTO v_msg FROM public.messages WHERE id = p_message_id FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'Message not found'; END IF;
  IF v_msg.sender_id <> v_uid THEN RAISE EXCEPTION 'You can only edit your own messages'; END IF;
  IF v_msg.unsent_at IS NOT NULL THEN RAISE EXCEPTION 'Cannot edit an unsent message'; END IF;
  IF coalesce(v_msg.media_type, '') = 'system' THEN RAISE EXCEPTION 'System messages cannot be edited'; END IF;
  IF now() - v_msg.created_at > v_edit_window THEN
    RAISE EXCEPTION 'Messages can only be edited within 15 minutes of sending';
  END IF;

  PERFORM set_config('app.kruz_allow_msg_edit', '1', true);
  UPDATE public.messages
     SET body = v_clean,
         edited_at = now()
   WHERE id = p_message_id
  RETURNING * INTO v_msg;
  PERFORM set_config('app.kruz_allow_msg_edit', '0', true);

  RETURN jsonb_build_object(
    'ok', true,
    'id', v_msg.id,
    'conversation_id', v_msg.conversation_id,
    'body', v_msg.body,
    'edited_at', v_msg.edited_at
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.edit_chat_message(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.edit_chat_message(uuid, text) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION private.trg_guard_message_update()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
BEGIN
  IF current_setting('app.kruz_allow_msg_edit', true) = '1' THEN RETURN NEW; END IF;
  IF current_user IN ('postgres', 'supabase_admin', 'service_role') THEN RETURN NEW; END IF;

  -- Prevent tampering with immutable identity/timestamps
  IF NEW.sender_id IS DISTINCT FROM OLD.sender_id
     OR NEW.conversation_id IS DISTINCT FROM OLD.conversation_id
     OR NEW.created_at IS DISTINCT FROM OLD.created_at THEN
    RAISE EXCEPTION 'Message metadata cannot be modified';
  END IF;

  -- Allow unsending (clearing body + setting unsent_at)
  IF NEW.unsent_at IS NOT NULL AND OLD.unsent_at IS NULL THEN
    RETURN NEW;
  END IF;

  -- Enforce 15-minute edit window on direct client body/edited_at PATCH too
  IF NEW.body IS DISTINCT FROM OLD.body OR NEW.edited_at IS DISTINCT FROM OLD.edited_at THEN
    IF OLD.unsent_at IS NOT NULL THEN
      RAISE EXCEPTION 'Cannot edit an unsent message';
    END IF;
    IF coalesce(OLD.media_type, '') = 'system' THEN
      RAISE EXCEPTION 'System messages cannot be edited';
    END IF;
    IF now() - OLD.created_at > interval '15 minutes' THEN
      RAISE EXCEPTION 'Messages can only be edited within 15 minutes of sending';
    END IF;
  END IF;

  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_messages_guard_edit ON public.messages;
CREATE TRIGGER trg_messages_guard_edit
  BEFORE UPDATE ON public.messages
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_guard_message_update();

-- 4. Fix DM members_count (was defaulting to 1 instead of 2) and backfill existing conversations
CREATE OR REPLACE FUNCTION public.start_or_get_dm(p_other_user_id uuid)
 RETURNS uuid
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_conv_id uuid;
  v_existing_other_status text;
  v_check jsonb;
  v_route text;
  v_reason text;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF p_other_user_id IS NULL OR p_other_user_id = v_uid THEN
    RAISE EXCEPTION 'invalid_recipient';
  END IF;

  SELECT c.id, m2.request_status
    INTO v_conv_id, v_existing_other_status
    FROM public.conversations c
    JOIN public.conversation_members m1 ON m1.conversation_id = c.id AND m1.user_id = v_uid
    JOIN public.conversation_members m2 ON m2.conversation_id = c.id AND m2.user_id = p_other_user_id
   WHERE c.kind = 'dm'
   LIMIT 1;

  IF v_conv_id IS NOT NULL THEN
    v_check := private.can_message_user(
      v_uid,
      p_other_user_id,
      coalesce(v_existing_other_status, 'accepted') = 'accepted'
    );
    IF NOT coalesce((v_check ->> 'allowed')::boolean, false) THEN
      RAISE EXCEPTION '%', coalesce(v_check ->> 'code', 'dm_closed');
    END IF;
    RETURN v_conv_id;
  END IF;

  v_check := private.can_message_user(v_uid, p_other_user_id, false);
  IF NOT coalesce((v_check ->> 'allowed')::boolean, false) THEN
    RAISE EXCEPTION '%', coalesce(v_check ->> 'code', 'dm_closed');
  END IF;

  v_route := coalesce(v_check ->> 'route', 'accepted');
  v_reason := v_check ->> 'reason_tag';

  INSERT INTO public.conversations (kind, created_by, members_count, updated_at)
  VALUES ('dm', v_uid, 2, now())
  RETURNING id INTO v_conv_id;

  INSERT INTO public.conversation_members (conversation_id, user_id, request_status, request_updated_at)
  VALUES (v_conv_id, v_uid, 'accepted', now());

  INSERT INTO public.conversation_members (conversation_id, user_id, request_status, dm_request_reason, request_updated_at)
  VALUES (
    v_conv_id,
    p_other_user_id,
    CASE WHEN v_route = 'pending' THEN 'pending' ELSE 'accepted' END,
    CASE WHEN v_route = 'pending' THEN v_reason ELSE NULL END,
    now()
  );

  RETURN v_conv_id;
END;
$function$;

CREATE OR REPLACE FUNCTION private.is_conversation_admin(p_conv_id uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
  select exists (
    select 1
    from public.conversation_members m
    where m.conversation_id = p_conv_id
      and m.user_id = (select auth.uid())
      and lower(coalesce(m.role, 'member')) in ('owner', 'admin')
  );
$function$;

UPDATE public.conversations c
SET members_count = sub.cnt
FROM (
  SELECT conversation_id, count(*)::int AS cnt
  FROM public.conversation_members
  GROUP BY conversation_id
) sub
WHERE c.id = sub.conversation_id
  AND c.members_count IS DISTINCT FROM sub.cnt;
