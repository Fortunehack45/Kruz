-- v60: Notification Privacy & RPC Privilege Hardening
-- 1. Mask anonymous comments (anonymous_mask = true) in private.trg_notify_comment() and skip follower fanout
-- 2. Exclude private-community posts from public.dispatch_suggested_post_notifications()
-- 3. Revoke anon EXECUTE privileges on v59/v60 public RPCs and restrict dispatch_suggested_post_notifications to service_role

-- ============================================================================
-- 1. Anonymous comment masking in private.trg_notify_comment()
-- ============================================================================

CREATE OR REPLACE FUNCTION private.trg_notify_comment()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_is_anon boolean := coalesce(NEW.anonymous_mask, false);
  v_post_author uuid;
  v_parent_author uuid;
  v_post_kind text;
  v_actor_id uuid;
  v_actor_name text;
  v_actor_handle text;
  v_actor_avatar_url text;
  v_sub record;
  v_mention record;
  v_tab text;
  v_extra jsonb;
  v_notified uuid[] := ARRAY[NEW.author_id];
BEGIN
  SELECT author_id, kind INTO v_post_author, v_post_kind
    FROM public.posts
   WHERE id = NEW.post_id;

  v_tab := CASE WHEN v_post_kind = 'squad' THEN 'squads' WHEN v_post_kind = 'reel' THEN 'reels' ELSE 'pulse' END;

  IF v_is_anon THEN
    v_actor_id := NULL;
    v_actor_name := 'Anonymous';
    v_actor_handle := NULL;
    v_actor_avatar_url := NULL;

    v_extra := jsonb_strip_nulls(jsonb_build_object(
      'comment_id', NEW.id,
      'parent_comment_id', NEW.parent_comment_id,
      'post_id', NEW.post_id,
      'post_kind', v_post_kind,
      'actor_name', 'Anonymous',
      'actor_is_square', false
    ));
  ELSE
    v_actor_id := NEW.author_id;
    SELECT coalesce(nullif(display_name, ''), handle, 'Someone'), nullif(handle, ''), nullif(avatar_url, '')
      INTO v_actor_name, v_actor_handle, v_actor_avatar_url
      FROM public.profiles
     WHERE id = NEW.author_id;

    v_extra := jsonb_strip_nulls(jsonb_build_object(
      'comment_id', NEW.id,
      'parent_comment_id', NEW.parent_comment_id,
      'post_id', NEW.post_id,
      'post_kind', v_post_kind,
      'actor_handle', v_actor_handle,
      'actor_avatar_url', v_actor_avatar_url
    ));
  END IF;

  IF NEW.parent_comment_id IS NOT NULL THEN
    SELECT author_id INTO v_parent_author FROM public.post_comments WHERE id = NEW.parent_comment_id;
    IF v_parent_author IS NOT NULL AND NOT (v_parent_author = ANY(v_notified))
       AND NOT EXISTS (
         SELECT 1 FROM public.user_blocks ub
          WHERE (ub.blocker_id = NEW.author_id AND ub.blocked_id = v_parent_author)
             OR (ub.blocker_id = v_parent_author AND ub.blocked_id = NEW.author_id)
       ) THEN
      PERFORM private.enqueue_kruz_notification(
        v_parent_author,
        v_actor_id,
        'comment_reply',
        v_actor_name || ' replied to your comment',
        left(coalesce(NEW.body, ''), 110),
        v_tab,
        NEW.post_id,
        'kruz_social',
        v_extra
      );
      v_notified := array_append(v_notified, v_parent_author);
    END IF;
  END IF;

  IF v_post_author IS NOT NULL AND NOT (v_post_author = ANY(v_notified))
     AND NOT EXISTS (
       SELECT 1 FROM public.user_blocks ub
        WHERE (ub.blocker_id = NEW.author_id AND ub.blocked_id = v_post_author)
           OR (ub.blocker_id = v_post_author AND ub.blocked_id = NEW.author_id)
     ) THEN
    PERFORM private.enqueue_kruz_notification(
      v_post_author,
      v_actor_id,
      CASE WHEN v_post_kind = 'pulse' THEN 'reply' ELSE 'comment' END,
      v_actor_name || CASE WHEN v_post_kind = 'pulse' THEN ' replied to your post' ELSE ' commented on your post' END,
      left(coalesce(NEW.body, ''), 110),
      v_tab,
      NEW.post_id,
      'kruz_social',
      v_extra
    );
    v_notified := array_append(v_notified, v_post_author);
  END IF;

  FOR v_mention IN
    SELECT DISTINCT pr.id AS uid
      FROM regexp_matches(coalesce(NEW.body, ''), '@([A-Za-z0-9_]{2,32})', 'g') m
      JOIN public.profiles pr ON lower(pr.handle) = lower(m[1])
     WHERE NOT (pr.id = ANY(v_notified))
       AND NOT EXISTS (
         SELECT 1 FROM public.user_blocks ub
          WHERE (ub.blocker_id = NEW.author_id AND ub.blocked_id = pr.id)
             OR (ub.blocker_id = pr.id AND ub.blocked_id = NEW.author_id)
       )
     LIMIT 25
  LOOP
    PERFORM private.enqueue_kruz_notification(
      v_mention.uid,
      v_actor_id,
      'mention',
      v_actor_name || ' mentioned you',
      left(coalesce(NEW.body, ''), 110),
      v_tab,
      NEW.post_id,
      'kruz_social',
      v_extra
    );
    v_notified := array_append(v_notified, v_mention.uid);
  END LOOP;

  IF NOT v_is_anon THEN
    FOR v_sub IN
      SELECT s.subscriber_id
        FROM public.post_notification_subscriptions s
       WHERE s.author_id = NEW.author_id
         AND s.mode = 'all_posts_and_replies'
         AND NOT (s.subscriber_id = ANY(v_notified))
         AND NOT EXISTS (
           SELECT 1 FROM public.user_blocks ub
            WHERE (ub.blocker_id = NEW.author_id AND ub.blocked_id = s.subscriber_id)
               OR (ub.blocker_id = s.subscriber_id AND ub.blocked_id = NEW.author_id)
         )
       LIMIT 200
    LOOP
      PERFORM private.enqueue_kruz_notification(
        v_sub.subscriber_id,
        v_actor_id,
        'reply',
        v_actor_name || ' replied',
        left(coalesce(NEW.body, ''), 110),
        v_tab,
        NEW.post_id,
        'kruz_social',
        v_extra
      );
    END LOOP;
  END IF;

  RETURN NEW;
END;
$$;

-- ============================================================================
-- 2. Exclude private communities from dispatch_suggested_post_notifications()
-- ============================================================================

CREATE OR REPLACE FUNCTION public.dispatch_suggested_post_notifications(p_post_id uuid DEFAULT NULL)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_post public.posts%ROWTYPE;
  v_is_anon boolean;
  v_actor_id uuid;
  v_actor_name text;
  v_tab text;
  v_extra jsonb;
  v_rec record;
  v_sent int := 0;
BEGIN
  IF p_post_id IS NOT NULL THEN
    SELECT * INTO v_post
      FROM public.posts
     WHERE id = p_post_id;
  ELSE
    SELECT p.* INTO v_post
      FROM public.posts p
     WHERE p.created_at > now() - interval '48 hours'
       AND (p.scheduled_for IS NULL OR p.scheduled_for <= now())
       AND (coalesce(p.likes_count, 0) + coalesce(p.reposts_count, 0) + coalesce(p.upvotes_count, 0)) >= 3
       AND NOT EXISTS (
         SELECT 1 FROM public.communities c
          WHERE lower(c.slug) = lower(p.community_slug)
            AND coalesce(c.is_private, false) = true
       )
     ORDER BY (coalesce(p.likes_count, 0) + coalesce(p.reposts_count, 0) + coalesce(p.upvotes_count, 0)) DESC,
              p.created_at DESC
     LIMIT 1;
  END IF;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', true, 'sent', 0, 'reason', 'no_eligible_post');
  END IF;

  IF v_post.created_at <= now() - interval '48 hours'
     OR (v_post.scheduled_for IS NOT NULL AND v_post.scheduled_for > now())
     OR EXISTS (
       SELECT 1 FROM public.communities c
        WHERE lower(c.slug) = lower(v_post.community_slug)
          AND coalesce(c.is_private, false) = true
     ) THEN
    RETURN jsonb_build_object('ok', true, 'sent', 0, 'post_id', v_post.id, 'reason', 'post_not_eligible');
  END IF;

  v_is_anon := coalesce(v_post.anonymous_mask, false);
  IF v_is_anon THEN
    v_actor_id := NULL;
    v_actor_name := 'Anonymous';
  ELSE
    v_actor_id := v_post.author_id;
    SELECT coalesce(nullif(display_name, ''), handle, 'Someone')
      INTO v_actor_name
      FROM public.profiles
     WHERE id = v_post.author_id;
    v_actor_name := coalesce(v_actor_name, 'Someone');
  END IF;

  v_tab := CASE
    WHEN v_post.kind = 'squad' THEN 'squads'
    WHEN v_post.kind = 'reel' THEN 'reels'
    ELSE 'pulse'
  END;

  v_extra := jsonb_strip_nulls(jsonb_build_object(
    'post_kind', v_post.kind,
    'suggested', true,
    'actor_name', v_actor_name,
    'actor_is_square', CASE WHEN v_is_anon THEN false ELSE NULL END
  ));

  FOR v_rec IN
    SELECT pr.id AS uid
      FROM public.profiles pr
     WHERE pr.id <> v_post.author_id
       AND coalesce(pr.is_banned, false) = false
       AND NOT EXISTS (
         SELECT 1 FROM public.user_blocks ub
          WHERE (ub.blocker_id = v_post.author_id AND ub.blocked_id = pr.id)
             OR (ub.blocker_id = pr.id AND ub.blocked_id = v_post.author_id)
       )
       AND NOT EXISTS (
         SELECT 1 FROM public.notifications n
          WHERE n.user_id = pr.id
            AND n.kind = 'suggested_post'
            AND n.created_at > now() - interval '12 hours'
       )
       AND NOT EXISTS (
         SELECT 1 FROM public.notifications n
          WHERE n.user_id = pr.id
            AND n.target_post_id = v_post.id
       )
     ORDER BY (pr.campus = v_post.campus OR v_post.campus = 'ALL') DESC,
              pr.last_seen_at DESC
     LIMIT 50
  LOOP
    PERFORM private.enqueue_kruz_notification(
      v_rec.uid,
      v_actor_id,
      'suggested_post',
      'Suggested · ' || v_actor_name,
      left(coalesce(nullif(v_post.title, ''), nullif(v_post.body, ''), 'Trending on Kruz'), 110),
      v_tab,
      v_post.id,
      'kruz_social',
      v_extra
    );
    v_sent := v_sent + 1;
  END LOOP;

  RETURN jsonb_build_object('ok', true, 'post_id', v_post.id, 'sent', v_sent);
END;
$$;

-- ============================================================================
-- 3. Harden EXECUTE grants (revoke anon & PUBLIC; restrict dispatch to service_role)
-- ============================================================================

REVOKE ALL ON FUNCTION public.dispatch_suggested_post_notifications(uuid) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.dispatch_suggested_post_notifications(uuid) TO service_role;

REVOKE ALL ON FUNCTION public.update_notification_preferences(jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.update_notification_preferences(jsonb) TO authenticated, service_role;

REVOKE ALL ON FUNCTION public.set_conversation_muted(uuid, boolean, integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.set_conversation_muted(uuid, boolean, integer) TO authenticated, service_role;

REVOKE ALL ON FUNCTION public.toggle_post_engagement(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.toggle_post_engagement(uuid, text) TO authenticated, service_role;

REVOKE ALL ON FUNCTION public.toggle_post_engagement(uuid, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.toggle_post_engagement(uuid, text, text) TO authenticated, service_role;

REVOKE ALL ON FUNCTION public.create_call(text, text, uuid[], timestamptz) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.create_call(text, text, uuid[], timestamptz) TO authenticated, service_role;

REVOKE ALL ON FUNCTION public.create_call(text, text, uuid[], timestamptz, uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.create_call(text, text, uuid[], timestamptz, uuid) TO authenticated, service_role;

REVOKE ALL ON FUNCTION public.invite_to_call(uuid, uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.invite_to_call(uuid, uuid) TO authenticated, service_role;

REVOKE ALL ON FUNCTION public.list_my_calls() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.list_my_calls() TO authenticated, service_role;
