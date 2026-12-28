-- v59: Notification & Call Overhaul
-- 1. 14-key notification preferences + public.notification_preferences sync & RPC
-- 2. Enriched private.enqueue_kruz_notification with kruz_social_v2 normalization
-- 3. Conversation mute RPC + private.trg_notify_message (mute/snooze check, group last-3 messages)
-- 4. 3-arg toggle_post_engagement + trg_notify_engagement (reel repost notes) + comment_engagements UPDATE RLS
-- 5. Comment count dedup cleanup, enriched comment/post/community/suggested-post triggers, follow dedup
-- 6. Calls conversation_id support, create_call/invite_to_call/list_my_calls metadata (direct/group/multi)

-- ============================================================================
-- A. Notification Preferences (14 keys + sync trigger + RPC)
-- ============================================================================

ALTER TABLE public.profiles
  ALTER COLUMN notification_preferences SET DEFAULT jsonb_build_object(
    'push_enabled', true,
    'posts', true,
    'suggested_posts', true,
    'community_posts', true,
    'profile_visits', true,
    'mentions_replies', true,
    'likes_reposts', true,
    'new_followers', true,
    'direct_messages', true,
    'vibe_calls', true,
    'live_spaces', true,
    'campus_highlights', true,
    'wallet_monetization', true,
    'account_alerts', true
  );

UPDATE public.profiles
SET notification_preferences = jsonb_build_object(
  'push_enabled', true,
  'posts', true,
  'suggested_posts', true,
  'community_posts', true,
  'profile_visits', true,
  'mentions_replies', true,
  'likes_reposts', true,
  'new_followers', true,
  'direct_messages', true,
  'vibe_calls', true,
  'live_spaces', true,
  'campus_highlights', true,
  'wallet_monetization', true,
  'account_alerts', true
) || coalesce(notification_preferences, '{}'::jsonb);

ALTER TABLE public.notification_preferences
  ADD COLUMN IF NOT EXISTS suggested_posts boolean NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS community_posts boolean NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS profile_visits boolean NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS mentions_replies boolean NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS likes_reposts boolean NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS new_followers boolean NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS direct_messages boolean NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS vibe_calls boolean NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS live_spaces boolean NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS campus_highlights boolean NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS wallet_monetization boolean NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS account_alerts boolean NOT NULL DEFAULT true;

GRANT SELECT, INSERT, UPDATE ON public.notification_preferences TO authenticated;

CREATE OR REPLACE FUNCTION private.trg_sync_notification_preferences()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_merged jsonb;
BEGIN
  IF pg_trigger_depth() > 1 THEN
    RETURN NEW;
  END IF;

  v_merged := jsonb_build_object(
    'push_enabled', true,
    'posts', true,
    'suggested_posts', true,
    'community_posts', true,
    'profile_visits', true,
    'mentions_replies', true,
    'likes_reposts', true,
    'new_followers', true,
    'direct_messages', true,
    'vibe_calls', true,
    'live_spaces', true,
    'campus_highlights', true,
    'wallet_monetization', true,
    'account_alerts', true
  ) || coalesce(NEW.notification_preferences, '{}'::jsonb);

  INSERT INTO public.notification_preferences (
    user_id,
    push_enabled,
    posts,
    suggested_posts,
    suggested,
    community_posts,
    profile_visits,
    mentions_replies,
    replies,
    comments,
    likes_reposts,
    likes,
    reposts,
    quotes,
    new_followers,
    direct_messages,
    messages,
    vibe_calls,
    calls,
    live_spaces,
    live,
    campus_highlights,
    wallet_monetization,
    account_alerts,
    verification,
    affiliate,
    updated_at
  )
  VALUES (
    NEW.id,
    coalesce((v_merged ->> 'push_enabled')::boolean, true),
    coalesce((v_merged ->> 'posts')::boolean, true),
    coalesce((v_merged ->> 'suggested_posts')::boolean, true),
    coalesce((v_merged ->> 'suggested_posts')::boolean, true),
    coalesce((v_merged ->> 'community_posts')::boolean, true),
    coalesce((v_merged ->> 'profile_visits')::boolean, true),
    coalesce((v_merged ->> 'mentions_replies')::boolean, true),
    coalesce((v_merged ->> 'mentions_replies')::boolean, true),
    coalesce((v_merged ->> 'mentions_replies')::boolean, true),
    coalesce((v_merged ->> 'likes_reposts')::boolean, true),
    coalesce((v_merged ->> 'likes_reposts')::boolean, true),
    coalesce((v_merged ->> 'likes_reposts')::boolean, true),
    coalesce((v_merged ->> 'likes_reposts')::boolean, true),
    coalesce((v_merged ->> 'new_followers')::boolean, true),
    coalesce((v_merged ->> 'direct_messages')::boolean, true),
    coalesce((v_merged ->> 'direct_messages')::boolean, true),
    coalesce((v_merged ->> 'vibe_calls')::boolean, true),
    coalesce((v_merged ->> 'vibe_calls')::boolean, true),
    coalesce((v_merged ->> 'live_spaces')::boolean, true),
    coalesce((v_merged ->> 'live_spaces')::boolean, true),
    coalesce((v_merged ->> 'campus_highlights')::boolean, true),
    coalesce((v_merged ->> 'wallet_monetization')::boolean, true),
    coalesce((v_merged ->> 'account_alerts')::boolean, true),
    coalesce((v_merged ->> 'account_alerts')::boolean, true),
    coalesce((v_merged ->> 'account_alerts')::boolean, true),
    now()
  )
  ON CONFLICT (user_id) DO UPDATE SET
    push_enabled = EXCLUDED.push_enabled,
    posts = EXCLUDED.posts,
    suggested_posts = EXCLUDED.suggested_posts,
    suggested = EXCLUDED.suggested,
    community_posts = EXCLUDED.community_posts,
    profile_visits = EXCLUDED.profile_visits,
    mentions_replies = EXCLUDED.mentions_replies,
    replies = EXCLUDED.replies,
    comments = EXCLUDED.comments,
    likes_reposts = EXCLUDED.likes_reposts,
    likes = EXCLUDED.likes,
    reposts = EXCLUDED.reposts,
    quotes = EXCLUDED.quotes,
    new_followers = EXCLUDED.new_followers,
    direct_messages = EXCLUDED.direct_messages,
    messages = EXCLUDED.messages,
    vibe_calls = EXCLUDED.vibe_calls,
    calls = EXCLUDED.calls,
    live_spaces = EXCLUDED.live_spaces,
    live = EXCLUDED.live,
    campus_highlights = EXCLUDED.campus_highlights,
    wallet_monetization = EXCLUDED.wallet_monetization,
    account_alerts = EXCLUDED.account_alerts,
    verification = EXCLUDED.verification,
    affiliate = EXCLUDED.affiliate,
    updated_at = now();

  RETURN NEW;
END;
$$;

CREATE OR REPLACE TRIGGER trg_profiles_sync_notification_preferences
  AFTER INSERT OR UPDATE OF notification_preferences ON public.profiles
  FOR EACH ROW EXECUTE FUNCTION private.trg_sync_notification_preferences();

CREATE OR REPLACE FUNCTION public.update_notification_preferences(p_prefs jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_cur jsonb;
  v_in jsonb := coalesce(p_prefs, '{}'::jsonb);
  v_merged jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  SELECT coalesce(notification_preferences, '{}'::jsonb)
    INTO v_cur
    FROM public.profiles
   WHERE id = v_uid;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Profile not found';
  END IF;

  v_merged := jsonb_build_object(
    'push_enabled', true,
    'posts', true,
    'suggested_posts', true,
    'community_posts', true,
    'profile_visits', true,
    'mentions_replies', true,
    'likes_reposts', true,
    'new_followers', true,
    'direct_messages', true,
    'vibe_calls', true,
    'live_spaces', true,
    'campus_highlights', true,
    'wallet_monetization', true,
    'account_alerts', true
  ) || coalesce(v_cur, '{}'::jsonb);

  v_merged := jsonb_build_object(
    'push_enabled', CASE WHEN jsonb_typeof(v_in -> 'push_enabled') = 'boolean' THEN (v_in ->> 'push_enabled')::boolean ELSE coalesce((v_merged ->> 'push_enabled')::boolean, true) END,
    'posts', CASE WHEN jsonb_typeof(v_in -> 'posts') = 'boolean' THEN (v_in ->> 'posts')::boolean ELSE coalesce((v_merged ->> 'posts')::boolean, true) END,
    'suggested_posts', CASE
      WHEN jsonb_typeof(v_in -> 'suggested_posts') = 'boolean' THEN (v_in ->> 'suggested_posts')::boolean
      WHEN jsonb_typeof(v_in -> 'suggested') = 'boolean' THEN (v_in ->> 'suggested')::boolean
      ELSE coalesce((v_merged ->> 'suggested_posts')::boolean, true)
    END,
    'community_posts', CASE WHEN jsonb_typeof(v_in -> 'community_posts') = 'boolean' THEN (v_in ->> 'community_posts')::boolean ELSE coalesce((v_merged ->> 'community_posts')::boolean, true) END,
    'profile_visits', CASE WHEN jsonb_typeof(v_in -> 'profile_visits') = 'boolean' THEN (v_in ->> 'profile_visits')::boolean ELSE coalesce((v_merged ->> 'profile_visits')::boolean, true) END,
    'mentions_replies', CASE
      WHEN jsonb_typeof(v_in -> 'mentions_replies') = 'boolean' THEN (v_in ->> 'mentions_replies')::boolean
      WHEN jsonb_typeof(v_in -> 'replies') = 'boolean' THEN (v_in ->> 'replies')::boolean
      WHEN jsonb_typeof(v_in -> 'comments') = 'boolean' THEN (v_in ->> 'comments')::boolean
      ELSE coalesce((v_merged ->> 'mentions_replies')::boolean, true)
    END,
    'likes_reposts', CASE
      WHEN jsonb_typeof(v_in -> 'likes_reposts') = 'boolean' THEN (v_in ->> 'likes_reposts')::boolean
      WHEN jsonb_typeof(v_in -> 'likes') = 'boolean' THEN (v_in ->> 'likes')::boolean
      WHEN jsonb_typeof(v_in -> 'reposts') = 'boolean' THEN (v_in ->> 'reposts')::boolean
      WHEN jsonb_typeof(v_in -> 'quotes') = 'boolean' THEN (v_in ->> 'quotes')::boolean
      ELSE coalesce((v_merged ->> 'likes_reposts')::boolean, true)
    END,
    'new_followers', CASE WHEN jsonb_typeof(v_in -> 'new_followers') = 'boolean' THEN (v_in ->> 'new_followers')::boolean ELSE coalesce((v_merged ->> 'new_followers')::boolean, true) END,
    'direct_messages', CASE
      WHEN jsonb_typeof(v_in -> 'direct_messages') = 'boolean' THEN (v_in ->> 'direct_messages')::boolean
      WHEN jsonb_typeof(v_in -> 'messages') = 'boolean' THEN (v_in ->> 'messages')::boolean
      ELSE coalesce((v_merged ->> 'direct_messages')::boolean, true)
    END,
    'vibe_calls', CASE
      WHEN jsonb_typeof(v_in -> 'vibe_calls') = 'boolean' THEN (v_in ->> 'vibe_calls')::boolean
      WHEN jsonb_typeof(v_in -> 'calls') = 'boolean' THEN (v_in ->> 'calls')::boolean
      ELSE coalesce((v_merged ->> 'vibe_calls')::boolean, true)
    END,
    'live_spaces', CASE
      WHEN jsonb_typeof(v_in -> 'live_spaces') = 'boolean' THEN (v_in ->> 'live_spaces')::boolean
      WHEN jsonb_typeof(v_in -> 'live') = 'boolean' THEN (v_in ->> 'live')::boolean
      ELSE coalesce((v_merged ->> 'live_spaces')::boolean, true)
    END,
    'campus_highlights', CASE WHEN jsonb_typeof(v_in -> 'campus_highlights') = 'boolean' THEN (v_in ->> 'campus_highlights')::boolean ELSE coalesce((v_merged ->> 'campus_highlights')::boolean, true) END,
    'wallet_monetization', CASE WHEN jsonb_typeof(v_in -> 'wallet_monetization') = 'boolean' THEN (v_in ->> 'wallet_monetization')::boolean ELSE coalesce((v_merged ->> 'wallet_monetization')::boolean, true) END,
    'account_alerts', CASE
      WHEN jsonb_typeof(v_in -> 'account_alerts') = 'boolean' THEN (v_in ->> 'account_alerts')::boolean
      WHEN jsonb_typeof(v_in -> 'verification') = 'boolean' THEN (v_in ->> 'verification')::boolean
      WHEN jsonb_typeof(v_in -> 'affiliate') = 'boolean' THEN (v_in ->> 'affiliate')::boolean
      ELSE coalesce((v_merged ->> 'account_alerts')::boolean, true)
    END
  );

  UPDATE public.profiles
     SET notification_preferences = v_merged
   WHERE id = v_uid;

  INSERT INTO public.notification_preferences (
    user_id,
    push_enabled,
    posts,
    suggested_posts,
    suggested,
    community_posts,
    profile_visits,
    mentions_replies,
    replies,
    comments,
    likes_reposts,
    likes,
    reposts,
    quotes,
    new_followers,
    direct_messages,
    messages,
    vibe_calls,
    calls,
    live_spaces,
    live,
    campus_highlights,
    wallet_monetization,
    account_alerts,
    verification,
    affiliate,
    updated_at
  )
  VALUES (
    v_uid,
    (v_merged ->> 'push_enabled')::boolean,
    (v_merged ->> 'posts')::boolean,
    (v_merged ->> 'suggested_posts')::boolean,
    CASE WHEN jsonb_typeof(v_in -> 'suggested') = 'boolean' THEN (v_in ->> 'suggested')::boolean ELSE (v_merged ->> 'suggested_posts')::boolean END,
    (v_merged ->> 'community_posts')::boolean,
    (v_merged ->> 'profile_visits')::boolean,
    (v_merged ->> 'mentions_replies')::boolean,
    CASE WHEN jsonb_typeof(v_in -> 'replies') = 'boolean' THEN (v_in ->> 'replies')::boolean ELSE (v_merged ->> 'mentions_replies')::boolean END,
    CASE WHEN jsonb_typeof(v_in -> 'comments') = 'boolean' THEN (v_in ->> 'comments')::boolean ELSE (v_merged ->> 'mentions_replies')::boolean END,
    (v_merged ->> 'likes_reposts')::boolean,
    CASE WHEN jsonb_typeof(v_in -> 'likes') = 'boolean' THEN (v_in ->> 'likes')::boolean ELSE (v_merged ->> 'likes_reposts')::boolean END,
    CASE WHEN jsonb_typeof(v_in -> 'reposts') = 'boolean' THEN (v_in ->> 'reposts')::boolean ELSE (v_merged ->> 'likes_reposts')::boolean END,
    CASE WHEN jsonb_typeof(v_in -> 'quotes') = 'boolean' THEN (v_in ->> 'quotes')::boolean ELSE (v_merged ->> 'likes_reposts')::boolean END,
    (v_merged ->> 'new_followers')::boolean,
    (v_merged ->> 'direct_messages')::boolean,
    CASE WHEN jsonb_typeof(v_in -> 'messages') = 'boolean' THEN (v_in ->> 'messages')::boolean ELSE (v_merged ->> 'direct_messages')::boolean END,
    (v_merged ->> 'vibe_calls')::boolean,
    CASE WHEN jsonb_typeof(v_in -> 'calls') = 'boolean' THEN (v_in ->> 'calls')::boolean ELSE (v_merged ->> 'vibe_calls')::boolean END,
    (v_merged ->> 'live_spaces')::boolean,
    CASE WHEN jsonb_typeof(v_in -> 'live') = 'boolean' THEN (v_in ->> 'live')::boolean ELSE (v_merged ->> 'live_spaces')::boolean END,
    (v_merged ->> 'campus_highlights')::boolean,
    (v_merged ->> 'wallet_monetization')::boolean,
    (v_merged ->> 'account_alerts')::boolean,
    CASE WHEN jsonb_typeof(v_in -> 'verification') = 'boolean' THEN (v_in ->> 'verification')::boolean ELSE (v_merged ->> 'account_alerts')::boolean END,
    CASE WHEN jsonb_typeof(v_in -> 'affiliate') = 'boolean' THEN (v_in ->> 'affiliate')::boolean ELSE (v_merged ->> 'account_alerts')::boolean END,
    now()
  )
  ON CONFLICT (user_id) DO UPDATE SET
    push_enabled = EXCLUDED.push_enabled,
    posts = EXCLUDED.posts,
    suggested_posts = EXCLUDED.suggested_posts,
    suggested = EXCLUDED.suggested,
    community_posts = EXCLUDED.community_posts,
    profile_visits = EXCLUDED.profile_visits,
    mentions_replies = EXCLUDED.mentions_replies,
    replies = EXCLUDED.replies,
    comments = EXCLUDED.comments,
    likes_reposts = EXCLUDED.likes_reposts,
    likes = EXCLUDED.likes,
    reposts = EXCLUDED.reposts,
    quotes = EXCLUDED.quotes,
    new_followers = EXCLUDED.new_followers,
    direct_messages = EXCLUDED.direct_messages,
    messages = EXCLUDED.messages,
    vibe_calls = EXCLUDED.vibe_calls,
    calls = EXCLUDED.calls,
    live_spaces = EXCLUDED.live_spaces,
    live = EXCLUDED.live,
    campus_highlights = EXCLUDED.campus_highlights,
    wallet_monetization = EXCLUDED.wallet_monetization,
    account_alerts = EXCLUDED.account_alerts,
    verification = EXCLUDED.verification,
    affiliate = EXCLUDED.affiliate,
    updated_at = now();

  RETURN v_merged;
END;
$$;

REVOKE ALL ON FUNCTION public.update_notification_preferences(jsonb) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.update_notification_preferences(jsonb) TO authenticated;

-- ============================================================================
-- B. Enriched private.enqueue_kruz_notification(...)
-- ============================================================================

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
    WHEN 'market_trade' THEN 'wallet_monetization'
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
    ELSIF v_kind IN ('tip', 'transfer', 'subscribe', 'market_trade') AND coalesce(v_np.wallet_monetization, true) = false THEN RETURN;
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

-- ============================================================================
-- C. Conversation Mute RPC & Enriched DM/Group Message Trigger
-- ============================================================================

CREATE OR REPLACE FUNCTION public.set_conversation_muted(
  p_conversation_id uuid,
  p_muted boolean DEFAULT true,
  p_snooze_hours integer DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_muted boolean;
  v_snoozed_until timestamptz;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM public.conversation_members
     WHERE conversation_id = p_conversation_id AND user_id = v_uid
  ) THEN
    RAISE EXCEPTION 'Not a member of this conversation';
  END IF;

  IF p_snooze_hours IS NOT NULL AND p_snooze_hours > 0 THEN
    v_muted := false;
    v_snoozed_until := now() + make_interval(hours => p_snooze_hours);
  ELSE
    v_muted := coalesce(p_muted, true);
    v_snoozed_until := NULL;
  END IF;

  UPDATE public.conversation_members
     SET muted = v_muted,
         snoozed_until = v_snoozed_until
   WHERE conversation_id = p_conversation_id
     AND user_id = v_uid;

  RETURN jsonb_build_object(
    'ok', true,
    'conversation_id', p_conversation_id,
    'muted', v_muted,
    'snoozed_until', v_snoozed_until
  );
END;
$$;

REVOKE ALL ON FUNCTION public.set_conversation_muted(uuid, boolean, integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.set_conversation_muted(uuid, boolean, integer) TO authenticated;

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

-- ============================================================================
-- D. 3-Arg toggle_post_engagement, Engagement Trigger (Reel Reposts) & RLS
-- ============================================================================

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_policies
     WHERE schemaname = 'public'
       AND tablename = 'comment_engagements'
       AND policyname = 'comment_engagements_update_own'
  ) THEN
    CREATE POLICY "comment_engagements_update_own"
      ON public.comment_engagements FOR UPDATE
      TO authenticated
      USING (user_id = (SELECT auth.uid()))
      WITH CHECK (user_id = (SELECT auth.uid()));
  END IF;
END;
$$;

CREATE OR REPLACE FUNCTION public.toggle_post_engagement(
  p_post_id uuid,
  p_kind text,
  p_note text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_kind text := lower(btrim(coalesce(p_kind, '')));
  v_clean_note text := NULLIF(btrim(p_note), '');
  v_active boolean;
  v_likes int := 0;
  v_reposts int := 0;
  v_bookmarks int := 0;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF v_kind NOT IN ('like', 'repost', 'bookmark', 'hide', 'skip') THEN
    RAISE EXCEPTION 'Invalid engagement kind: %', v_kind;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM public.posts WHERE id = p_post_id) THEN
    RAISE EXCEPTION 'Post not found';
  END IF;

  IF v_kind = 'repost' AND p_note IS NOT NULL THEN
    INSERT INTO public.post_engagements (post_id, user_id, kind, note)
    VALUES (p_post_id, v_uid, v_kind, v_clean_note)
    ON CONFLICT (post_id, user_id, kind)
    DO UPDATE SET note = EXCLUDED.note;
    v_active := true;
  ELSIF EXISTS (
    SELECT 1 FROM public.post_engagements
    WHERE post_id = p_post_id AND user_id = v_uid AND kind = v_kind
  ) THEN
    DELETE FROM public.post_engagements
    WHERE post_id = p_post_id AND user_id = v_uid AND kind = v_kind;
    v_active := false;
  ELSE
    INSERT INTO public.post_engagements (post_id, user_id, kind, note)
    VALUES (p_post_id, v_uid, v_kind, CASE WHEN v_kind = 'repost' THEN v_clean_note ELSE NULL END)
    ON CONFLICT (post_id, user_id, kind) DO NOTHING;
    v_active := true;
  END IF;

  SELECT coalesce(likes_count, 0), coalesce(reposts_count, 0), coalesce(bookmarks_count, 0)
    INTO v_likes, v_reposts, v_bookmarks
    FROM public.posts
   WHERE id = p_post_id;

  RETURN jsonb_build_object(
    'ok', true,
    'active', v_active,
    'likes_count', v_likes,
    'reposts_count', v_reposts,
    'bookmarks_count', v_bookmarks
  );
END;
$$;

REVOKE ALL ON FUNCTION public.toggle_post_engagement(uuid, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.toggle_post_engagement(uuid, text, text) TO authenticated;

CREATE OR REPLACE FUNCTION public.toggle_post_engagement(
  p_post_id uuid,
  p_kind text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
BEGIN
  RETURN public.toggle_post_engagement(p_post_id, p_kind, NULL::text);
END;
$$;

REVOKE ALL ON FUNCTION public.toggle_post_engagement(uuid, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.toggle_post_engagement(uuid, text) TO authenticated;

CREATE OR REPLACE FUNCTION private.trg_notify_engagement()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_author_id uuid;
  v_kind text;
  v_tab text;
  v_actor_name text;
  v_snippet text;
  v_clean_note text := NULLIF(btrim(NEW.note), '');
  v_old_note text;
  v_title text;
  v_body text;
BEGIN
  IF NEW.kind NOT IN ('like', 'repost') THEN RETURN NEW; END IF;

  IF TG_OP = 'UPDATE' THEN
    v_old_note := NULLIF(btrim(OLD.note), '');
    IF NEW.kind <> 'repost' OR v_clean_note IS NOT DISTINCT FROM v_old_note OR v_clean_note IS NULL THEN
      RETURN NEW;
    END IF;
  END IF;

  SELECT author_id, kind, left(coalesce(nullif(body, ''), title, ''), 90)
    INTO v_author_id, v_kind, v_snippet
    FROM public.posts
   WHERE id = NEW.post_id;

  IF v_author_id IS NULL OR v_author_id = NEW.user_id THEN RETURN NEW; END IF;

  v_tab := CASE
    WHEN v_kind = 'squad' THEN 'squads'
    WHEN v_kind = 'reel' THEN 'reels'
    ELSE 'pulse'
  END;

  SELECT coalesce(nullif(display_name, ''), handle, 'Someone')
    INTO v_actor_name
    FROM public.profiles
   WHERE id = NEW.user_id;

  IF NEW.kind = 'like' THEN
    v_title := v_actor_name || ' liked your post';
    v_body := coalesce(v_snippet, '');
  ELSIF v_kind = 'reel' THEN
    IF v_clean_note IS NULL THEN
      v_title := v_actor_name || ' reposted this video';
      v_body := coalesce(v_snippet, '');
    ELSE
      v_title := v_actor_name || ' reposted this video and said ' || left(v_clean_note, 120);
      v_body := left(v_clean_note, 120);
    END IF;
  ELSE
    v_title := v_actor_name || ' reposted your post';
    v_body := coalesce(left(v_clean_note, 120), v_snippet, '');
  END IF;

  PERFORM private.enqueue_kruz_notification(
    v_author_id,
    NEW.user_id,
    NEW.kind,
    v_title,
    v_body,
    v_tab,
    NEW.post_id,
    'kruz_social',
    jsonb_strip_nulls(jsonb_build_object(
      'post_kind', v_kind,
      'repost_note', CASE WHEN NEW.kind = 'repost' THEN v_clean_note ELSE NULL END
    ))
  );
  RETURN NEW;
END;
$$;

CREATE OR REPLACE TRIGGER trg_engagements_notify_note_update
  AFTER UPDATE OF note ON public.post_engagements
  FOR EACH ROW EXECUTE FUNCTION private.trg_notify_engagement();

-- ============================================================================
-- E. Comment Dedup Cleanup, Enriched Comment/Post/Community/Suggested Triggers
-- ============================================================================

CREATE OR REPLACE FUNCTION public.sync_post_comment_counts()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $$
BEGIN
  IF TG_OP = 'INSERT' THEN
    UPDATE public.posts SET replies_count = replies_count + 1 WHERE id = NEW.post_id;
  ELSIF TG_OP = 'DELETE' THEN
    UPDATE public.posts SET replies_count = greatest(0, replies_count - 1) WHERE id = OLD.post_id;
  END IF;
  RETURN NULL;
END;
$$;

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
  v_actor_handle text;
  v_actor_avatar_url text;
  v_sub record;
  v_mention record;
  v_tab text;
  v_extra jsonb;
  v_notified uuid[] := ARRAY[NEW.author_id];
BEGIN
  SELECT author_id, kind INTO v_post_author, v_post_kind FROM public.posts WHERE id = NEW.post_id;
  SELECT coalesce(nullif(display_name, ''), handle, 'Someone'), nullif(handle, ''), nullif(avatar_url, '')
    INTO v_actor_name, v_actor_handle, v_actor_avatar_url
    FROM public.profiles
   WHERE id = NEW.author_id;

  v_tab := CASE WHEN v_post_kind = 'squad' THEN 'squads' WHEN v_post_kind = 'reel' THEN 'reels' ELSE 'pulse' END;

  v_extra := jsonb_strip_nulls(jsonb_build_object(
    'comment_id', NEW.id,
    'parent_comment_id', NEW.parent_comment_id,
    'post_id', NEW.post_id,
    'post_kind', v_post_kind,
    'actor_handle', v_actor_handle,
    'actor_avatar_url', v_actor_avatar_url
  ));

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
        NEW.author_id,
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
      NEW.author_id,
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
      NEW.author_id,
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
      NEW.author_id,
      'reply',
      v_actor_name || ' replied',
      left(coalesce(NEW.body, ''), 110),
      v_tab,
      NEW.post_id,
      'kruz_social',
      v_extra
    );
  END LOOP;

  RETURN NEW;
END;
$$;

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

  IF EXISTS (
    SELECT 1 FROM public.notifications
     WHERE user_id = NEW.followee_id
       AND actor_id = NEW.follower_id
       AND kind = 'follow'
       AND created_at > now() - interval '10 minutes'
  ) THEN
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

CREATE OR REPLACE FUNCTION private.trg_notify_new_post()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_is_anon boolean := coalesce(NEW.anonymous_mask, false);
  v_actor_id uuid;
  v_actor_name text;
  v_actor_handle text;
  v_actor_avatar_url text;
  v_quoted_author uuid;
  v_sub record;
  v_mention record;
  v_comm record;
  v_comm_name text;
  v_comm_icon_url text;
  v_is_live boolean := coalesce(NEW.is_live_pk, false) OR NEW.space_id IS NOT NULL;
  v_tab text := CASE WHEN NEW.kind = 'squad' THEN 'squads' WHEN NEW.kind = 'reel' THEN 'reels' ELSE 'pulse' END;
  v_notified uuid[] := ARRAY[NEW.author_id];
  v_base_extra jsonb;
  v_comm_extra jsonb;
BEGIN
  IF v_is_anon THEN
    v_actor_id := NULL;
    v_actor_name := 'Anonymous';
    v_actor_handle := NULL;
    v_actor_avatar_url := NULL;
  ELSE
    v_actor_id := NEW.author_id;
    SELECT coalesce(nullif(display_name, ''), handle, 'Someone'), nullif(handle, ''), nullif(avatar_url, '')
      INTO v_actor_name, v_actor_handle, v_actor_avatar_url
      FROM public.profiles
     WHERE id = NEW.author_id;
  END IF;

  v_base_extra := jsonb_strip_nulls(jsonb_build_object(
    'post_kind', NEW.kind,
    'community_slug', NULLIF(NEW.community_slug, ''),
    'actor_name', v_actor_name,
    'actor_is_square', CASE WHEN v_is_anon THEN false ELSE NULL END
  ));

  IF NEW.quoted_post_id IS NOT NULL THEN
    SELECT author_id INTO v_quoted_author FROM public.posts WHERE id = NEW.quoted_post_id;
    IF v_quoted_author IS NOT NULL AND v_quoted_author <> NEW.author_id
       AND NOT EXISTS (
         SELECT 1 FROM public.user_blocks ub
          WHERE (ub.blocker_id = NEW.author_id AND ub.blocked_id = v_quoted_author)
             OR (ub.blocker_id = v_quoted_author AND ub.blocked_id = NEW.author_id)
       ) THEN
      PERFORM private.enqueue_kruz_notification(
        v_quoted_author,
        v_actor_id,
        'quote',
        v_actor_name || ' quoted your post',
        left(coalesce(NEW.body, ''), 110),
        v_tab,
        NEW.id,
        'kruz_social',
        v_base_extra
      );
      v_notified := array_append(v_notified, v_quoted_author);
    END IF;
  END IF;

  FOR v_mention IN
    SELECT DISTINCT pr.id AS uid
      FROM regexp_matches(coalesce(NEW.body, '') || ' ' || coalesce(NEW.title, ''), '@([A-Za-z0-9_]{2,32})', 'g') m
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
      left(coalesce(nullif(NEW.body, ''), NEW.title, ''), 110),
      v_tab,
      NEW.id,
      'kruz_social',
      v_base_extra
    );
    v_notified := array_append(v_notified, v_mention.uid);
  END LOOP;

  IF NOT v_is_anon THEN
    FOR v_sub IN
      SELECT s.subscriber_id
        FROM public.post_notification_subscriptions s
       WHERE s.author_id = NEW.author_id
         AND NOT (s.subscriber_id = ANY(v_notified))
         AND NOT EXISTS (
           SELECT 1 FROM public.user_blocks ub
            WHERE (ub.blocker_id = NEW.author_id AND ub.blocked_id = s.subscriber_id)
               OR (ub.blocker_id = s.subscriber_id AND ub.blocked_id = NEW.author_id)
         )
         AND (
           (v_is_live AND s.mode IN ('all_posts', 'all_posts_and_replies', 'live_only'))
           OR (NOT v_is_live AND s.mode IN ('all_posts', 'all_posts_and_replies'))
         )
    LOOP
      PERFORM private.enqueue_kruz_notification(
        v_sub.subscriber_id,
        v_actor_id,
        CASE WHEN v_is_live THEN 'live' ELSE 'post' END,
        CASE WHEN v_is_live THEN v_actor_name || ' is live now' ELSE 'New post from ' || v_actor_name END,
        left(coalesce(nullif(NEW.title, ''), NEW.body, ''), 110),
        v_tab,
        NEW.id,
        'kruz_social',
        v_base_extra
      );
      v_notified := array_append(v_notified, v_sub.subscriber_id);
    END LOOP;
  END IF;

  IF NULLIF(btrim(coalesce(NEW.community_slug, '')), '') IS NOT NULL THEN
    SELECT coalesce(nullif(name, ''), NEW.community_slug), nullif(icon_url, '')
      INTO v_comm_name, v_comm_icon_url
      FROM public.communities
     WHERE lower(slug) = lower(NEW.community_slug)
     LIMIT 1;

    v_comm_name := coalesce(v_comm_name, NEW.community_slug);
    v_comm_extra := jsonb_strip_nulls(jsonb_build_object(
      'community_slug', NEW.community_slug,
      'community_name', v_comm_name,
      'community_icon_url', v_comm_icon_url,
      'post_kind', NEW.kind,
      'actor_name', v_actor_name,
      'actor_is_square', CASE WHEN v_is_anon THEN false ELSE NULL END
    ));

    FOR v_comm IN
      SELECT cm.user_id
        FROM public.community_members cm
       WHERE lower(cm.community_slug) = lower(NEW.community_slug)
         AND cm.user_id <> NEW.author_id
         AND NOT (cm.user_id = ANY(v_notified))
         AND NOT EXISTS (
           SELECT 1 FROM public.user_blocks ub
            WHERE (ub.blocker_id = NEW.author_id AND ub.blocked_id = cm.user_id)
               OR (ub.blocker_id = cm.user_id AND ub.blocked_id = NEW.author_id)
         )
       LIMIT 250
    LOOP
      PERFORM private.enqueue_kruz_notification(
        v_comm.user_id,
        v_actor_id,
        'community_post',
        'New post in ' || v_comm_name,
        v_actor_name || ': ' || left(coalesce(nullif(NEW.title, ''), NEW.body, ''), 100),
        'squads',
        NEW.id,
        'kruz_social',
        v_comm_extra
      );
      v_notified := array_append(v_notified, v_comm.user_id);
    END LOOP;
  END IF;

  RETURN NEW;
END;
$$;

CREATE INDEX IF NOT EXISTS idx_notifications_suggested_user_created
  ON public.notifications (user_id, created_at DESC)
  WHERE kind = 'suggested_post';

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
    SELECT * INTO v_post
      FROM public.posts
     WHERE created_at > now() - interval '48 hours'
       AND (scheduled_for IS NULL OR scheduled_for <= now())
       AND (coalesce(likes_count, 0) + coalesce(reposts_count, 0) + coalesce(upvotes_count, 0)) >= 3
     ORDER BY (coalesce(likes_count, 0) + coalesce(reposts_count, 0) + coalesce(upvotes_count, 0)) DESC,
              created_at DESC
     LIMIT 1;
  END IF;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', true, 'sent', 0, 'reason', 'no_eligible_post');
  END IF;

  IF v_post.created_at <= now() - interval '48 hours'
     OR (v_post.scheduled_for IS NOT NULL AND v_post.scheduled_for > now()) THEN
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

REVOKE ALL ON FUNCTION public.dispatch_suggested_post_notifications(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.dispatch_suggested_post_notifications(uuid) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION private.trg_notify_suggested_post()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_old_score int := coalesce(OLD.likes_count, 0) + coalesce(OLD.reposts_count, 0) + coalesce(OLD.upvotes_count, 0);
  v_new_score int := coalesce(NEW.likes_count, 0) + coalesce(NEW.reposts_count, 0) + coalesce(NEW.upvotes_count, 0);
BEGIN
  IF v_old_score < 3 AND v_new_score >= 3 AND NEW.created_at > now() - interval '48 hours' THEN
    PERFORM public.dispatch_suggested_post_notifications(NEW.id);
  END IF;
  RETURN NULL;
END;
$$;

CREATE OR REPLACE TRIGGER trg_posts_notify_suggested
  AFTER UPDATE OF likes_count, reposts_count, upvotes_count ON public.posts
  FOR EACH ROW EXECUTE FUNCTION private.trg_notify_suggested_post();

-- ============================================================================
-- F. Calls conversation_id + create_call / invite_to_call / list_my_calls
-- ============================================================================

ALTER TABLE public.calls
  ADD COLUMN IF NOT EXISTS conversation_id uuid NULL REFERENCES public.conversations(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_calls_conversation_id
  ON public.calls (conversation_id)
  WHERE conversation_id IS NOT NULL;

CREATE OR REPLACE FUNCTION public.create_call(
  p_call_type text,
  p_title text,
  p_invitee_ids uuid[],
  p_scheduled_for timestamptz,
  p_conversation_id uuid
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_host_name text;
  v_host_handle text;
  v_host_avatar_url text;
  v_conv_kind text;
  v_conv_title text;
  v_conv_avatar_url text;
  v_group_id uuid := NULL;
  v_group_name text := NULL;
  v_group_avatar_url text := NULL;
  v_invitee_ids uuid[] := '{}';
  v_call_id uuid;
  v_invite_code text;
  v_mode text;
  v_call_mode text;
  v_status text;
  v_total_invitees int := 0;
  v_participant_count int := 1;
  v_participant_avatars jsonb;
  v_inv uuid;
  v_extra jsonb;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF p_call_type NOT IN ('voice', 'video') THEN RAISE EXCEPTION 'Invalid call type'; END IF;

  SELECT coalesce(nullif(display_name, ''), handle, 'Kruz User'), coalesce(handle, ''), nullif(avatar_url, '')
    INTO v_host_name, v_host_handle, v_host_avatar_url
    FROM public.profiles
   WHERE id = v_uid;

  IF p_conversation_id IS NOT NULL THEN
    IF NOT EXISTS (
      SELECT 1 FROM public.conversation_members
       WHERE conversation_id = p_conversation_id AND user_id = v_uid
    ) THEN
      RAISE EXCEPTION 'Not a member of this conversation';
    END IF;

    SELECT kind, nullif(btrim(title), ''), nullif(avatar_url, '')
      INTO v_conv_kind, v_conv_title, v_conv_avatar_url
      FROM public.conversations
     WHERE id = p_conversation_id;

    IF v_conv_kind = 'group' THEN
      v_group_id := p_conversation_id;
      v_group_name := coalesce(v_conv_title, nullif(btrim(p_title), ''), 'Group Call');
      v_group_avatar_url := v_conv_avatar_url;
    END IF;

    IF coalesce(array_length(p_invitee_ids, 1), 0) = 0 THEN
      SELECT coalesce(array_agg(cm.user_id ORDER BY cm.joined_at ASC), '{}')
        INTO v_invitee_ids
        FROM public.conversation_members cm
       WHERE cm.conversation_id = p_conversation_id
         AND cm.user_id <> v_uid;
    ELSE
      SELECT coalesce(array_agg(DISTINCT u), '{}')
        INTO v_invitee_ids
        FROM unnest(p_invitee_ids) AS u
       WHERE u IS NOT NULL AND u <> v_uid;

      FOREACH v_inv IN ARRAY v_invitee_ids
      LOOP
        IF NOT EXISTS (
          SELECT 1 FROM public.conversation_members
           WHERE conversation_id = p_conversation_id AND user_id = v_inv
        ) THEN
          RAISE EXCEPTION 'Invitee is not a member of this conversation';
        END IF;
      END LOOP;
    END IF;
  ELSE
    SELECT coalesce(array_agg(DISTINCT u), '{}')
      INTO v_invitee_ids
      FROM unnest(coalesce(p_invitee_ids, '{}')) AS u
     WHERE u IS NOT NULL AND u <> v_uid;

    FOREACH v_inv IN ARRAY v_invitee_ids
    LOOP
      IF NOT public.are_mutual_friends(v_uid, v_inv) THEN
        RAISE EXCEPTION 'You can only invite friends (mutual followers) to a call';
      END IF;
    END LOOP;
  END IF;

  v_total_invitees := coalesce(array_length(v_invitee_ids, 1), 0);
  v_participant_count := 1 + v_total_invitees;

  v_mode := CASE
    WHEN p_scheduled_for IS NOT NULL THEN 'scheduled'
    WHEN v_group_id IS NOT NULL OR v_total_invitees > 1 THEN 'group'
    ELSE 'direct'
  END;

  v_call_mode := CASE
    WHEN v_group_id IS NOT NULL THEN 'group'
    WHEN v_total_invitees > 1 THEN 'multi'
    ELSE 'direct'
  END;

  v_status := CASE WHEN p_scheduled_for IS NOT NULL THEN 'scheduled' ELSE 'ringing' END;

  INSERT INTO public.calls (host_id, call_type, mode, title, status, scheduled_for, started_at, conversation_id)
  VALUES (
    v_uid,
    p_call_type,
    v_mode,
    coalesce(
      nullif(btrim(p_title), ''),
      v_group_name,
      CASE WHEN v_mode = 'group' THEN 'Group ' || initcap(p_call_type) || ' Call' ELSE initcap(p_call_type) || ' Call' END
    ),
    v_status,
    p_scheduled_for,
    CASE WHEN p_scheduled_for IS NULL THEN now() ELSE NULL END,
    p_conversation_id
  )
  RETURNING id, invite_code INTO v_call_id, v_invite_code;

  INSERT INTO public.call_participants (call_id, user_id, role, status, joined_at)
  VALUES (
    v_call_id,
    v_uid,
    'host',
    CASE WHEN p_scheduled_for IS NULL THEN 'joined' ELSE 'invited' END,
    CASE WHEN p_scheduled_for IS NULL THEN now() ELSE NULL END
  );

  FOREACH v_inv IN ARRAY v_invitee_ids
  LOOP
    INSERT INTO public.call_participants (call_id, user_id, role, status)
    VALUES (v_call_id, v_inv, 'participant', CASE WHEN p_scheduled_for IS NULL THEN 'ringing' ELSE 'invited' END)
    ON CONFLICT (call_id, user_id) DO NOTHING;

    SELECT coalesce(jsonb_agg(item), '[]'::jsonb)
      INTO v_participant_avatars
      FROM (
        SELECT item FROM (
          SELECT 0 AS ord, jsonb_strip_nulls(jsonb_build_object(
            'user_id', v_uid,
            'name', v_host_name,
            'handle', nullif(v_host_handle, ''),
            'avatar_url', v_host_avatar_url
          )) AS item
          UNION ALL
          SELECT 1 AS ord, jsonb_strip_nulls(jsonb_build_object(
            'user_id', pr.id,
            'name', coalesce(nullif(pr.display_name, ''), pr.handle, 'Kruz User'),
            'handle', nullif(pr.handle, ''),
            'avatar_url', nullif(pr.avatar_url, '')
          )) AS item
          FROM public.profiles pr
          WHERE pr.id = ANY(v_invitee_ids)
            AND pr.id <> v_inv
        ) combined
        ORDER BY ord ASC
        LIMIT 2
      ) top_two;

    v_extra := jsonb_strip_nulls(jsonb_build_object(
      'call_id', v_call_id,
      'call_type', p_call_type,
      'call_mode', v_call_mode,
      'invite_code', v_invite_code,
      'scheduled', p_scheduled_for IS NOT NULL,
      'conversation_id', p_conversation_id,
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
      v_inv,
      v_uid,
      'call',
      CASE
        WHEN p_scheduled_for IS NOT NULL THEN v_host_name || ' scheduled a ' || p_call_type || ' call'
        WHEN v_group_name IS NOT NULL THEN 'Incoming ' || p_call_type || ' call in ' || v_group_name
        ELSE 'Incoming ' || p_call_type || ' call from ' || v_host_name
      END,
      coalesce(nullif(btrim(p_title), ''), v_group_name, 'Tap to join call · Code ' || v_invite_code),
      'chat',
      NULL,
      'kruz_calls',
      v_extra
    );
  END LOOP;

  RETURN jsonb_build_object(
    'id', v_call_id,
    'invite_code', v_invite_code,
    'call_type', p_call_type,
    'mode', v_mode,
    'call_mode', v_call_mode,
    'status', v_status,
    'conversation_id', p_conversation_id
  );
END;
$$;

REVOKE ALL ON FUNCTION public.create_call(text, text, uuid[], timestamptz, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.create_call(text, text, uuid[], timestamptz, uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.create_call(
  p_call_type text,
  p_title text DEFAULT ''::text,
  p_invitee_ids uuid[] DEFAULT '{}'::uuid[],
  p_scheduled_for timestamptz DEFAULT NULL::timestamptz
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
BEGIN
  RETURN public.create_call(p_call_type, p_title, p_invitee_ids, p_scheduled_for, NULL::uuid);
END;
$$;

REVOKE ALL ON FUNCTION public.create_call(text, text, uuid[], timestamptz) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.create_call(text, text, uuid[], timestamptz) TO authenticated;

CREATE OR REPLACE FUNCTION public.invite_to_call(p_call_id uuid, p_invitee_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_call record;
  v_inviter_name text;
  v_inviter_handle text;
  v_inviter_avatar_url text;
  v_group_id uuid := NULL;
  v_group_name text := NULL;
  v_group_avatar_url text := NULL;
  v_conv_kind text;
  v_conv_title text;
  v_conv_avatar_url text;
  v_participant_count int := 2;
  v_call_mode text;
  v_participant_avatars jsonb;
  v_extra jsonb;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  SELECT * INTO v_call FROM public.calls WHERE id = p_call_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'Call not found'; END IF;

  IF NOT EXISTS (SELECT 1 FROM public.call_participants WHERE call_id = p_call_id AND user_id = v_uid) THEN
    RAISE EXCEPTION 'Only call participants can invite others';
  END IF;

  IF v_call.conversation_id IS NOT NULL THEN
    IF NOT EXISTS (
      SELECT 1 FROM public.conversation_members
       WHERE conversation_id = v_call.conversation_id AND user_id = p_invitee_id
    ) AND NOT public.are_mutual_friends(v_uid, p_invitee_id) THEN
      RAISE EXCEPTION 'You can only invite conversation members or mutual friends to this call';
    END IF;
  ELSE
    IF NOT public.are_mutual_friends(v_uid, p_invitee_id) THEN
      RAISE EXCEPTION 'You can only invite friends (mutual followers) to a call';
    END IF;
  END IF;

  UPDATE public.calls SET mode = 'group' WHERE id = p_call_id AND mode = 'direct';

  INSERT INTO public.call_participants (call_id, user_id, role, status)
  VALUES (p_call_id, p_invitee_id, 'participant', CASE WHEN v_call.status = 'scheduled' THEN 'invited' ELSE 'ringing' END)
  ON CONFLICT (call_id, user_id) DO UPDATE SET status = EXCLUDED.status;

  SELECT coalesce(nullif(display_name, ''), handle, 'Someone'), coalesce(handle, ''), nullif(avatar_url, '')
    INTO v_inviter_name, v_inviter_handle, v_inviter_avatar_url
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
        AND cp.user_id <> p_invitee_id
      ORDER BY (cp.user_id = v_uid) DESC, (cp.role = 'host') DESC, cp.created_at ASC
      LIMIT 2
    ) top_two;

  v_extra := jsonb_strip_nulls(jsonb_build_object(
    'call_id', p_call_id,
    'call_type', v_call.call_type,
    'call_mode', v_call_mode,
    'invite_code', v_call.invite_code,
    'scheduled', v_call.status = 'scheduled',
    'conversation_id', v_call.conversation_id,
    'caller_id', v_uid,
    'caller_name', v_inviter_name,
    'caller_handle', nullif(v_inviter_handle, ''),
    'caller_avatar_url', v_inviter_avatar_url,
    'group_id', v_group_id,
    'group_name', v_group_name,
    'group_avatar_url', v_group_avatar_url,
    'participant_count', v_participant_count,
    'participant_avatars', v_participant_avatars
  ));

  PERFORM private.enqueue_kruz_notification(
    p_invitee_id,
    v_uid,
    'call',
    CASE
      WHEN v_group_name IS NOT NULL THEN v_inviter_name || ' invited you to ' || v_group_name
      ELSE v_inviter_name || ' invited you to a ' || v_call.call_type || ' call'
    END,
    coalesce(nullif(btrim(v_call.title), ''), 'Call') || ' · Code ' || v_call.invite_code,
    'chat',
    NULL,
    'kruz_calls',
    v_extra
  );

  RETURN jsonb_build_object('ok', true, 'call_id', p_call_id, 'call_mode', v_call_mode);
END;
$$;

REVOKE ALL ON FUNCTION public.invite_to_call(uuid, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.invite_to_call(uuid, uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.list_my_calls()
RETURNS jsonb
LANGUAGE sql
STABLE SECURITY DEFINER
SET search_path TO 'public'
AS $$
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
$$;

REVOKE ALL ON FUNCTION public.list_my_calls() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_my_calls() TO authenticated;
