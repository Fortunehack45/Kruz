-- v57: Profile visit notifications (6h dedup) + comprehensive real-time triggers
-- for follows, story likes, comment likes/replies, message reactions, pinned messages,
-- community/group joins, P2P transfers, creator tips, subscriptions & market trades.

-- 1. Profile visits table with strict RLS
CREATE TABLE IF NOT EXISTS public.profile_visits (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  profile_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  visitor_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  visited_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_profile_visits_target_visitor_at
  ON public.profile_visits (profile_id, visitor_id, visited_at DESC);

ALTER TABLE public.profile_visits ENABLE ROW LEVEL SECURITY;

GRANT SELECT, INSERT ON public.profile_visits TO authenticated;

DROP POLICY IF EXISTS "profile_visits_select_participant" ON public.profile_visits;
CREATE POLICY "profile_visits_select_participant"
  ON public.profile_visits FOR SELECT
  TO authenticated
  USING (
    profile_id = (select auth.uid())
    OR visitor_id = (select auth.uid())
  );

DROP POLICY IF EXISTS "profile_visits_insert_self" ON public.profile_visits;
CREATE POLICY "profile_visits_insert_self"
  ON public.profile_visits FOR INSERT
  TO authenticated
  WITH CHECK (
    visitor_id = (select auth.uid())
    AND profile_id <> (select auth.uid())
  );

-- 2. Upgrade enqueue_kruz_notification preference mapping for all notification kinds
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
  v_pref_key text;
  v_push_enabled boolean;
  v_conv_id uuid;
  v_comm_slug text;
BEGIN
  IF p_user_id IS NULL THEN RETURN; END IF;
  IF p_actor_id IS NOT NULL AND p_actor_id = p_user_id THEN RETURN; END IF;

  SELECT coalesce(notification_preferences, '{}'::jsonb)
    INTO v_prefs
    FROM public.profiles
   WHERE id = p_user_id;

  v_prefs := coalesce(v_prefs, '{}'::jsonb);

  v_pref_key := CASE lower(coalesce(p_kind, ''))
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
    WHEN 'post' THEN 'campus_highlights'
    WHEN 'campus' THEN 'campus_highlights'
    WHEN 'community_join' THEN 'campus_highlights'
    WHEN 'tip' THEN 'wallet_monetization'
    WHEN 'transfer' THEN 'wallet_monetization'
    WHEN 'subscribe' THEN 'wallet_monetization'
    WHEN 'market_trade' THEN 'wallet_monetization'
    WHEN 'verification' THEN 'account_alerts'
    WHEN 'affiliate' THEN 'account_alerts'
    WHEN 'account' THEN 'account_alerts'
    ELSE NULL
  END;

  IF v_pref_key IS NOT NULL AND coalesce((v_prefs ->> v_pref_key)::boolean, true) = false THEN
    RETURN;
  END IF;

  v_conv_id := CASE
    WHEN (p_extra ->> 'conversation_id') ~ '^[0-9a-fA-F-]{36}$'
      THEN (p_extra ->> 'conversation_id')::uuid
    ELSE NULL
  END;
  v_comm_slug := NULLIF(p_extra ->> 'community_slug', '');

  INSERT INTO public.notifications (
    user_id, actor_id, kind, title, body, target_tab, target_post_id,
    target_conversation_id, target_community_slug, metadata
  )
  VALUES (
    p_user_id, p_actor_id, p_kind, p_title, p_body, p_target_tab, p_target_post_id,
    v_conv_id, v_comm_slug, COALESCE(p_extra, '{}'::jsonb)
  );

  v_push_enabled := coalesce((v_prefs ->> 'push_enabled')::boolean, true);
  IF v_push_enabled THEN
    INSERT INTO public.push_outbox (user_id, kind, title, body, channel, data_json)
    VALUES (
      p_user_id,
      p_kind,
      p_title,
      p_body,
      p_channel,
      jsonb_build_object(
        'kind', p_kind,
        'target_tab', p_target_tab,
        'target_post_id', p_target_post_id,
        'target_conversation_id', v_conv_id,
        'target_community_slug', v_comm_slug
      ) || COALESCE(p_extra, '{}'::jsonb)
    );
  END IF;
END;
$$;

-- 3. Record profile visit RPC with 6-hour dedup cooldown
CREATE OR REPLACE FUNCTION public.record_profile_visit(
  p_target_handle text DEFAULT NULL,
  p_target_user_id uuid DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_uid uuid := (select auth.uid());
  v_target_id uuid := p_target_user_id;
  v_clean text := lower(btrim(regexp_replace(coalesce(p_target_handle, ''), '^@', '')));
  v_actor_name text;
  v_actor_handle text;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'notified', false);
  END IF;

  IF v_target_id IS NULL AND v_clean <> '' THEN
    SELECT id INTO v_target_id
    FROM public.profiles
    WHERE lower(handle) = v_clean
    LIMIT 1;
  END IF;

  IF v_target_id IS NULL OR v_target_id = v_uid THEN
    RETURN jsonb_build_object('ok', true, 'notified', false);
  END IF;

  IF EXISTS (
    SELECT 1 FROM public.profile_visits pv
    WHERE pv.profile_id = v_target_id
      AND pv.visitor_id = v_uid
      AND pv.visited_at > now() - interval '6 hours'
  ) THEN
    RETURN jsonb_build_object('ok', true, 'notified', false);
  END IF;

  INSERT INTO public.profile_visits (profile_id, visitor_id)
  VALUES (v_target_id, v_uid);

  SELECT coalesce(nullif(display_name, ''), handle, 'Someone'), coalesce(handle, '')
    INTO v_actor_name, v_actor_handle
    FROM public.profiles
   WHERE id = v_uid;

  PERFORM private.enqueue_kruz_notification(
    v_target_id,
    v_uid,
    'profile_visit',
    v_actor_name || ' visited your profile',
    CASE WHEN v_actor_handle <> '' THEN 'Tap to view @' || v_actor_handle ELSE 'Tap to view profile' END,
    'profile',
    NULL,
    'kruz_social',
    jsonb_build_object('visitor_handle', v_actor_handle)
  );

  RETURN jsonb_build_object('ok', true, 'notified', true);
END;
$$;

REVOKE ALL ON FUNCTION public.record_profile_visit(text, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.record_profile_visit(text, uuid) TO authenticated;

-- 4. Follow trigger
CREATE OR REPLACE FUNCTION private.trg_notify_follow()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_actor_name text;
  v_actor_handle text;
BEGIN
  IF NEW.follower_id IS NULL OR NEW.followee_id IS NULL OR NEW.follower_id = NEW.followee_id THEN
    RETURN NEW;
  END IF;
  SELECT coalesce(nullif(display_name, ''), handle, 'Someone'), coalesce(handle, '')
    INTO v_actor_name, v_actor_handle
    FROM public.profiles WHERE id = NEW.follower_id;

  PERFORM private.enqueue_kruz_notification(
    NEW.followee_id,
    NEW.follower_id,
    'follow',
    v_actor_name || ' started following you',
    CASE WHEN v_actor_handle <> '' THEN '@' || v_actor_handle ELSE 'Tap to view profile' END,
    'profile',
    NULL,
    'kruz_social',
    jsonb_build_object('follower_handle', v_actor_handle)
  );
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_follows_notify ON public.follows;
CREATE TRIGGER trg_follows_notify
  AFTER INSERT ON public.follows
  FOR EACH ROW EXECUTE FUNCTION private.trg_notify_follow();

-- 5. Story like trigger
CREATE OR REPLACE FUNCTION private.trg_notify_story_like()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_author_id uuid;
  v_snippet text;
  v_actor_name text;
BEGIN
  IF coalesce(NEW.liked, false) = false THEN RETURN NEW; END IF;
  IF TG_OP = 'UPDATE' AND coalesce(OLD.liked, false) = true THEN RETURN NEW; END IF;

  SELECT author_id, left(coalesce(nullif(caption, ''), nullif(text_overlay, ''), 'View your story'), 90)
    INTO v_author_id, v_snippet
    FROM public.stories WHERE id = NEW.story_id;
  IF v_author_id IS NULL OR v_author_id = NEW.viewer_id THEN RETURN NEW; END IF;

  SELECT coalesce(nullif(display_name, ''), handle, 'Someone')
    INTO v_actor_name
    FROM public.profiles WHERE id = NEW.viewer_id;

  PERFORM private.enqueue_kruz_notification(
    v_author_id,
    NEW.viewer_id,
    'story_like',
    v_actor_name || ' liked your story',
    v_snippet,
    'pulse',
    NULL,
    'kruz_social',
    jsonb_build_object('story_id', NEW.story_id)
  );
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_story_views_notify_like ON public.story_views;
CREATE TRIGGER trg_story_views_notify_like
  AFTER INSERT OR UPDATE OF liked ON public.story_views
  FOR EACH ROW EXECUTE FUNCTION private.trg_notify_story_like();

-- 6. Upgrade comment trigger to also notify parent comment author on replies
CREATE OR REPLACE FUNCTION private.trg_notify_comment()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_post_author uuid;
  v_parent_author uuid;
  v_post_kind text;
  v_actor_name text;
  v_sub record;
  v_mention record;
  v_tab text;
  v_notified uuid[] := ARRAY[NEW.author_id];
BEGIN
  SELECT author_id, kind INTO v_post_author, v_post_kind FROM public.posts WHERE id = NEW.post_id;
  SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name
  FROM public.profiles WHERE id = NEW.author_id;

  v_tab := CASE WHEN v_post_kind = 'squad' THEN 'squads' WHEN v_post_kind = 'reel' THEN 'reels' ELSE 'pulse' END;

  IF NEW.parent_comment_id IS NOT NULL THEN
    SELECT author_id INTO v_parent_author FROM public.post_comments WHERE id = NEW.parent_comment_id;
    IF v_parent_author IS NOT NULL AND NOT (v_parent_author = ANY(v_notified)) THEN
      PERFORM private.enqueue_kruz_notification(
        v_parent_author,
        NEW.author_id,
        'comment_reply',
        v_actor_name || ' replied to your comment',
        left(coalesce(NEW.body, ''), 110),
        v_tab,
        NEW.post_id,
        'kruz_social'
      );
      v_notified := array_append(v_notified, v_parent_author);
    END IF;
  END IF;

  IF v_post_author IS NOT NULL AND NOT (v_post_author = ANY(v_notified)) THEN
    PERFORM private.enqueue_kruz_notification(
      v_post_author,
      NEW.author_id,
      CASE WHEN v_post_kind = 'pulse' THEN 'reply' ELSE 'comment' END,
      v_actor_name || CASE WHEN v_post_kind = 'pulse' THEN ' replied to your post' ELSE ' commented on your post' END,
      left(coalesce(NEW.body, ''), 110),
      v_tab,
      NEW.post_id,
      'kruz_social'
    );
    v_notified := array_append(v_notified, v_post_author);
  END IF;

  FOR v_mention IN
    SELECT DISTINCT pr.id AS uid
      FROM regexp_matches(coalesce(NEW.body, ''), '@([A-Za-z0-9_]{2,32})', 'g') m
      JOIN public.profiles pr ON lower(pr.handle) = lower(m[1])
     WHERE NOT (pr.id = ANY(v_notified))
     LIMIT 25
  LOOP
    PERFORM private.enqueue_kruz_notification(
      v_mention.uid,
      NEW.author_id,
      'mention',
      v_actor_name || ' mentioned you',
      left(coalesce(NEW.body, ''), 110),
      v_tab,
      NEW.post_id,
      'kruz_social'
    );
    v_notified := array_append(v_notified, v_mention.uid);
  END LOOP;

  FOR v_sub IN
    SELECT subscriber_id
    FROM public.post_notification_subscriptions
    WHERE author_id = NEW.author_id
      AND mode = 'all_posts_and_replies'
      AND NOT (subscriber_id = ANY(v_notified))
    LIMIT 200
  LOOP
    PERFORM private.enqueue_kruz_notification(
      v_sub.subscriber_id,
      NEW.author_id,
      'reply',
      v_actor_name || ' replied',
      left(coalesce(NEW.body, ''), 110),
      v_tab,
      NEW.post_id,
      'kruz_social'
    );
  END LOOP;

  RETURN NEW;
END;
$$;

-- 7. Comment likes & comment engagements triggers
CREATE OR REPLACE FUNCTION private.trg_notify_comment_engagement()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_comment_author uuid;
  v_post_id uuid;
  v_post_kind text;
  v_body text;
  v_actor_name text;
  v_tab text;
BEGIN
  IF NEW.kind NOT IN ('like', 'repost') THEN RETURN NEW; END IF;
  SELECT c.author_id, c.post_id, left(coalesce(c.body, ''), 90), p.kind
    INTO v_comment_author, v_post_id, v_body, v_post_kind
    FROM public.post_comments c
    JOIN public.posts p ON p.id = c.post_id
   WHERE c.id = NEW.comment_id;
  IF v_comment_author IS NULL OR v_comment_author = NEW.user_id THEN RETURN NEW; END IF;

  v_tab := CASE WHEN v_post_kind = 'squad' THEN 'squads' WHEN v_post_kind = 'reel' THEN 'reels' ELSE 'pulse' END;
  SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name
    FROM public.profiles WHERE id = NEW.user_id;

  PERFORM private.enqueue_kruz_notification(
    v_comment_author,
    NEW.user_id,
    CASE WHEN NEW.kind = 'repost' THEN 'repost' ELSE 'comment_like' END,
    v_actor_name || CASE WHEN NEW.kind = 'repost' THEN ' reposted your comment' ELSE ' liked your comment' END,
    v_body,
    v_tab,
    v_post_id,
    'kruz_social'
  );
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_comment_engagements_notify ON public.comment_engagements;
CREATE TRIGGER trg_comment_engagements_notify
  AFTER INSERT ON public.comment_engagements
  FOR EACH ROW EXECUTE FUNCTION private.trg_notify_comment_engagement();

CREATE OR REPLACE FUNCTION private.trg_notify_comment_like()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_comment_author uuid;
  v_post_id uuid;
  v_post_kind text;
  v_body text;
  v_actor_name text;
  v_tab text;
BEGIN
  SELECT c.author_id, c.post_id, left(coalesce(c.body, ''), 90), p.kind
    INTO v_comment_author, v_post_id, v_body, v_post_kind
    FROM public.post_comments c
    JOIN public.posts p ON p.id = c.post_id
   WHERE c.id = NEW.comment_id;
  IF v_comment_author IS NULL OR v_comment_author = NEW.user_id THEN RETURN NEW; END IF;

  v_tab := CASE WHEN v_post_kind = 'squad' THEN 'squads' WHEN v_post_kind = 'reel' THEN 'reels' ELSE 'pulse' END;
  SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name
    FROM public.profiles WHERE id = NEW.user_id;

  PERFORM private.enqueue_kruz_notification(
    v_comment_author,
    NEW.user_id,
    'comment_like',
    v_actor_name || ' liked your comment',
    v_body,
    v_tab,
    v_post_id,
    'kruz_social'
  );
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_comment_likes_notify ON public.comment_likes;
CREATE TRIGGER trg_comment_likes_notify
  AFTER INSERT ON public.comment_likes
  FOR EACH ROW EXECUTE FUNCTION private.trg_notify_comment_like();

-- 8. Message reaction & pinned message triggers
CREATE OR REPLACE FUNCTION private.trg_notify_message_reaction()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_sender_id uuid;
  v_conv_id uuid;
  v_body text;
  v_actor_name text;
BEGIN
  SELECT sender_id, conversation_id, left(coalesce(nullif(body, ''), 'Message'), 80)
    INTO v_sender_id, v_conv_id, v_body
    FROM public.messages WHERE id = NEW.message_id;
  IF v_sender_id IS NULL OR v_sender_id = NEW.user_id THEN RETURN NEW; END IF;

  SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name
    FROM public.profiles WHERE id = NEW.user_id;

  PERFORM private.enqueue_kruz_notification(
    v_sender_id,
    NEW.user_id,
    'message_reaction',
    v_actor_name || ' reacted ' || coalesce(NEW.emoji, '❤️') || ' to your message',
    v_body,
    'chat',
    NULL,
    'kruz_messages',
    jsonb_build_object('conversation_id', v_conv_id, 'message_id', NEW.message_id)
  );
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_message_reactions_notify ON public.message_reactions;
CREATE TRIGGER trg_message_reactions_notify
  AFTER INSERT ON public.message_reactions
  FOR EACH ROW EXECUTE FUNCTION private.trg_notify_message_reaction();

CREATE OR REPLACE FUNCTION private.trg_notify_pinned_message()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_actor_name text;
  v_body text;
  v_member record;
BEGIN
  SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name
    FROM public.profiles WHERE id = NEW.pinned_by;
  SELECT left(coalesce(nullif(body, ''), 'Pinned message'), 90) INTO v_body
    FROM public.messages WHERE id = NEW.message_id;

  FOR v_member IN
    SELECT user_id FROM public.conversation_members
     WHERE conversation_id = NEW.conversation_id AND user_id <> NEW.pinned_by
  LOOP
    PERFORM private.enqueue_kruz_notification(
      v_member.user_id,
      NEW.pinned_by,
      'pinned_message',
      v_actor_name || ' pinned a message',
      coalesce(v_body, 'Pinned message'),
      'chat',
      NULL,
      'kruz_messages',
      jsonb_build_object('conversation_id', NEW.conversation_id, 'message_id', NEW.message_id)
    );
  END LOOP;
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_pinned_messages_notify ON public.pinned_messages;
CREATE TRIGGER trg_pinned_messages_notify
  AFTER INSERT ON public.pinned_messages
  FOR EACH ROW EXECUTE FUNCTION private.trg_notify_pinned_message();

-- 9. Community & Group join triggers
CREATE OR REPLACE FUNCTION private.trg_notify_community_join()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_creator_id uuid;
  v_comm_name text;
  v_actor_name text;
BEGIN
  SELECT creator_id, coalesce(nullif(name, ''), NEW.community_slug)
    INTO v_creator_id, v_comm_name
    FROM public.communities WHERE slug = NEW.community_slug;
  IF v_creator_id IS NULL OR v_creator_id = NEW.user_id THEN RETURN NEW; END IF;

  SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name
    FROM public.profiles WHERE id = NEW.user_id;

  PERFORM private.enqueue_kruz_notification(
    v_creator_id,
    NEW.user_id,
    'community_join',
    v_actor_name || ' joined ' || v_comm_name,
    'Tap to open community',
    'squads',
    NULL,
    'kruz_social',
    jsonb_build_object('community_slug', NEW.community_slug)
  );
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_community_members_notify_join ON public.community_members;
CREATE TRIGGER trg_community_members_notify_join
  AFTER INSERT ON public.community_members
  FOR EACH ROW EXECUTE FUNCTION private.trg_notify_community_join();

CREATE OR REPLACE FUNCTION private.trg_notify_group_join()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_kind text;
  v_title text;
  v_creator_id uuid;
  v_actor_name text;
  v_rec record;
BEGIN
  SELECT kind, coalesce(nullif(title, ''), 'your group'), created_by
    INTO v_kind, v_title, v_creator_id
    FROM public.conversations WHERE id = NEW.conversation_id;
  IF v_kind <> 'group' THEN RETURN NEW; END IF;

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
$$;

DROP TRIGGER IF EXISTS trg_conversation_members_notify_group_join ON public.conversation_members;
CREATE TRIGGER trg_conversation_members_notify_group_join
  AFTER INSERT ON public.conversation_members
  FOR EACH ROW EXECUTE FUNCTION private.trg_notify_group_join();

-- 10. Wallet P2P transfer, Tip, Creator Subscription & Market Trade triggers
CREATE OR REPLACE FUNCTION private.trg_notify_p2p_transfer()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_actor_name text;
BEGIN
  IF NEW.recipient_id IS NULL OR NEW.recipient_id = NEW.sender_id THEN RETURN NEW; END IF;
  SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name
    FROM public.profiles WHERE id = NEW.sender_id;

  PERFORM private.enqueue_kruz_notification(
    NEW.recipient_id,
    NEW.sender_id,
    'transfer',
    v_actor_name || ' sent you ₦' || to_char(NEW.amount_kobo / 100.0, 'FM999,999,990.00'),
    coalesce(nullif(NEW.note, ''), 'Added to your Kruz Wallet'),
    'wallet',
    NULL,
    'kruz_account',
    jsonb_build_object('amount_kobo', NEW.amount_kobo, 'reference', NEW.reference)
  );
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_wallet_p2p_transfers_notify ON public.wallet_p2p_transfers;
CREATE TRIGGER trg_wallet_p2p_transfers_notify
  AFTER INSERT ON public.wallet_p2p_transfers
  FOR EACH ROW EXECUTE FUNCTION private.trg_notify_p2p_transfer();

CREATE OR REPLACE FUNCTION private.trg_notify_creator_earning()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
BEGIN
  IF lower(coalesce(NEW.entry_type, '')) <> 'tip' OR coalesce(NEW.amount_kobo, 0) <= 0 THEN
    RETURN NEW;
  END IF;
  PERFORM private.enqueue_kruz_notification(
    NEW.user_id,
    NULL,
    'tip',
    'You received a ₦' || to_char(NEW.amount_kobo / 100.0, 'FM999,999,990.00') || ' tip',
    coalesce(nullif(NEW.subtitle, ''), nullif(NEW.title, ''), 'Added to your creator balance'),
    'wallet',
    NULL,
    'kruz_account',
    jsonb_build_object('amount_kobo', NEW.amount_kobo, 'entry_type', NEW.entry_type)
  );
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_creator_earnings_notify_tip ON public.creator_earnings_ledger;
CREATE TRIGGER trg_creator_earnings_notify_tip
  AFTER INSERT ON public.creator_earnings_ledger
  FOR EACH ROW EXECUTE FUNCTION private.trg_notify_creator_earning();

CREATE OR REPLACE FUNCTION private.trg_notify_creator_subscription()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_actor_name text;
BEGIN
  IF NEW.creator_id IS NULL OR NEW.creator_id = NEW.subscriber_id THEN RETURN NEW; END IF;
  SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name
    FROM public.profiles WHERE id = NEW.subscriber_id;

  PERFORM private.enqueue_kruz_notification(
    NEW.creator_id,
    NEW.subscriber_id,
    'subscribe',
    v_actor_name || ' subscribed to you',
    'Monthly creator membership active',
    'wallet',
    NULL,
    'kruz_account',
    jsonb_build_object('plan_price_kobo', NEW.plan_price_kobo)
  );
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_creator_subscriptions_notify ON public.creator_subscriptions;
CREATE TRIGGER trg_creator_subscriptions_notify
  AFTER INSERT ON public.creator_subscriptions
  FOR EACH ROW EXECUTE FUNCTION private.trg_notify_creator_subscription();

CREATE OR REPLACE FUNCTION private.trg_notify_market_trade()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_post_id uuid;
  v_author_id uuid;
  v_actor_name text;
BEGIN
  IF lower(coalesce(NEW.side, '')) <> 'buy' THEN RETURN NEW; END IF;
  SELECT pm.post_id, p.author_id
    INTO v_post_id, v_author_id
    FROM public.post_markets pm
    JOIN public.posts p ON p.id = pm.post_id
   WHERE pm.id = NEW.market_id;
  IF v_author_id IS NULL OR v_author_id = NEW.user_id THEN RETURN NEW; END IF;

  SELECT coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_actor_name
    FROM public.profiles WHERE id = NEW.user_id;

  PERFORM private.enqueue_kruz_notification(
    v_author_id,
    NEW.user_id,
    'market_trade',
    v_actor_name || ' invested in your post',
    round(coalesce(NEW.kz_amount, 0)::numeric, 2)::text || ' KZ trade on your post',
    'pulse',
    v_post_id,
    'kruz_social',
    jsonb_build_object('market_id', NEW.market_id, 'kz_amount', NEW.kz_amount)
  );
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_market_trades_notify ON public.market_trades;
CREATE TRIGGER trg_market_trades_notify
  AFTER INSERT ON public.market_trades
  FOR EACH ROW EXECUTE FUNCTION private.trg_notify_market_trade();
