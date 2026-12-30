-- v77: Reconcile half-applied v73 (phone identities, contacts, symmetric karma),
-- fix edit_own_post + add update_own_scheduled_post, and apply security / auth.uid() InitPlan fixes.

-- 1. Reconcile v73: symmetric Squads karma trigger (preserving v75 1:1 weight)
CREATE OR REPLACE FUNCTION public.sync_squad_vote_counts()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
BEGIN
  IF TG_OP = 'INSERT' THEN
    IF NEW.vote = 1 THEN
      UPDATE public.posts SET upvotes_count = upvotes_count + 1 WHERE id = NEW.post_id;
      UPDATE public.profiles SET karma_score = karma_score + 1 WHERE id = (SELECT author_id FROM public.posts WHERE id = NEW.post_id);
    ELSE
      UPDATE public.posts SET downvotes_count = downvotes_count + 1 WHERE id = NEW.post_id;
      UPDATE public.profiles SET karma_score = karma_score - 1 WHERE id = (SELECT author_id FROM public.posts WHERE id = NEW.post_id);
    END IF;
  ELSIF TG_OP = 'UPDATE' AND OLD.vote <> NEW.vote THEN
    IF NEW.vote = 1 THEN
      UPDATE public.posts SET upvotes_count = upvotes_count + 1, downvotes_count = GREATEST(0, downvotes_count - 1) WHERE id = NEW.post_id;
      UPDATE public.profiles SET karma_score = karma_score + 2 WHERE id = (SELECT author_id FROM public.posts WHERE id = NEW.post_id);
    ELSE
      UPDATE public.posts SET downvotes_count = downvotes_count + 1, upvotes_count = GREATEST(0, upvotes_count - 1) WHERE id = NEW.post_id;
      UPDATE public.profiles SET karma_score = karma_score - 2 WHERE id = (SELECT author_id FROM public.posts WHERE id = NEW.post_id);
    END IF;
  ELSIF TG_OP = 'DELETE' THEN
    IF OLD.vote = 1 THEN
      UPDATE public.posts SET upvotes_count = GREATEST(0, upvotes_count - 1) WHERE id = OLD.post_id;
      UPDATE public.profiles SET karma_score = karma_score - 1 WHERE id = (SELECT author_id FROM public.posts WHERE id = OLD.post_id);
    ELSE
      UPDATE public.posts SET downvotes_count = GREATEST(0, downvotes_count - 1) WHERE id = OLD.post_id;
      UPDATE public.profiles SET karma_score = karma_score + 1 WHERE id = (SELECT author_id FROM public.posts WHERE id = OLD.post_id);
    END IF;
  END IF;
  RETURN NULL;
END;
$function$;

-- 2. Reconcile v73 tables, RLS policies, and grants
CREATE TABLE IF NOT EXISTS public.user_phone_identities (
  user_id uuid PRIMARY KEY REFERENCES public.profiles(id) ON DELETE CASCADE,
  phone_e164 text NOT NULL UNIQUE CHECK (phone_e164 ~ '^\+[1-9][0-9]{6,14}$'),
  phone_hash text NOT NULL UNIQUE,
  country_code text NOT NULL DEFAULT 'NG',
  phone_verified boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

ALTER TABLE public.user_phone_identities ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS user_phone_identities_owner ON public.user_phone_identities;
CREATE POLICY user_phone_identities_owner
  ON public.user_phone_identities
  FOR ALL
  TO authenticated
  USING ((SELECT auth.uid()) = user_id)
  WITH CHECK ((SELECT auth.uid()) = user_id);

REVOKE ALL ON public.user_phone_identities FROM anon;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.user_phone_identities TO authenticated;

CREATE TABLE IF NOT EXISTS public.user_contacts (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  owner_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  contact_phone_hash text NOT NULL,
  contact_name text NOT NULL CHECK (char_length(contact_name) BETWEEN 1 AND 80),
  matched_user_id uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  notified_joined_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (owner_id, contact_phone_hash)
);

CREATE INDEX IF NOT EXISTS idx_user_contacts_phone_hash
  ON public.user_contacts (contact_phone_hash);

CREATE INDEX IF NOT EXISTS idx_user_contacts_owner_matched
  ON public.user_contacts (owner_id, matched_user_id)
  WHERE matched_user_id IS NOT NULL;

ALTER TABLE public.user_contacts ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS user_contacts_owner ON public.user_contacts;
CREATE POLICY user_contacts_owner
  ON public.user_contacts
  FOR ALL
  TO authenticated
  USING ((SELECT auth.uid()) = owner_id)
  WITH CHECK ((SELECT auth.uid()) = owner_id);

REVOKE ALL ON public.user_contacts FROM anon;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.user_contacts TO authenticated;

-- 3. Extend private.enqueue_kruz_notification to support contact_joined while preserving v71 kinds & fields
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
AS $function$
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
  v_recipient_handle text;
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

  SELECT coalesce(notification_preferences, '{}'::jsonb), nullif(handle, '')
    INTO v_prefs, v_recipient_handle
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
    WHEN 'contact_joined' THEN 'contact_joined'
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
    WHEN 'withdrawal' THEN 'wallet_monetization'
    WHEN 'market_trade' THEN 'wallet_monetization'
    WHEN 'kz_reward' THEN 'wallet_monetization'
    WHEN 'verification' THEN 'account_alerts'
    WHEN 'affiliate' THEN 'account_alerts'
    WHEN 'account' THEN 'account_alerts'
    WHEN 'achievement' THEN 'account_alerts'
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
    ELSIF v_pref_key = 'contact_joined' THEN
      v_pref_allowed := coalesce((v_prefs ->> 'contact_joined')::boolean, true);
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
    ELSIF v_kind IN ('tip', 'transfer', 'subscribe', 'withdrawal', 'market_trade', 'kz_reward') AND coalesce(v_np.wallet_monetization, true) = false THEN RETURN;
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
      jsonb_strip_nulls(jsonb_build_object(
        'notification_id', v_notif_id,
        'recipient_user_id', p_user_id,
        'recipient_handle', v_recipient_handle
      )) || v_base
    );
  END IF;
END;
$function$;

-- 4. Reconcile v73 contacts / phone functions and grants
CREATE OR REPLACE FUNCTION private.notify_contacts_user_joined(
  p_new_user_id uuid,
  p_phone_hash text
)
RETURNS integer
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_handle text;
  v_display_name text;
  v_avatar_url text;
  v_is_square boolean := false;
  v_rec record;
  v_count integer := 0;
BEGIN
  IF p_new_user_id IS NULL OR nullif(btrim(p_phone_hash), '') IS NULL THEN
    RETURN 0;
  END IF;

  SELECT
    coalesce(nullif(handle, ''), 'user'),
    coalesce(nullif(display_name, ''), handle, 'Someone'),
    nullif(avatar_url, ''),
    (coalesce(account_tier, '') LIKE 'org_%' AND coalesce(avatar_shape, 'circle') = 'square')
    INTO v_handle, v_display_name, v_avatar_url, v_is_square
    FROM public.profiles
   WHERE id = p_new_user_id;

  IF NOT FOUND THEN
    RETURN 0;
  END IF;

  FOR v_rec IN
    SELECT uc.id, uc.owner_id, uc.contact_name
      FROM public.user_contacts uc
     WHERE uc.contact_phone_hash = p_phone_hash
       AND uc.owner_id <> p_new_user_id
       AND uc.notified_joined_at IS NULL
       AND NOT EXISTS (
         SELECT 1 FROM public.user_blocks b
          WHERE (b.blocker_id = uc.owner_id AND b.blocked_id = p_new_user_id)
             OR (b.blocker_id = p_new_user_id AND b.blocked_id = uc.owner_id)
       )
  LOOP
    UPDATE public.user_contacts
       SET matched_user_id = p_new_user_id,
           notified_joined_at = now(),
           updated_at = now()
     WHERE id = v_rec.id;

    PERFORM private.enqueue_kruz_notification(
      v_rec.owner_id,
      p_new_user_id,
      'contact_joined',
      v_rec.contact_name || ' just joined Kruz!',
      v_rec.contact_name || ' is now on Kruz as @' || v_handle || '. Tap to view profile.',
      'profile',
      NULL,
      'kruz_social_v2',
      jsonb_strip_nulls(jsonb_build_object(
        'actor_handle', v_handle,
        'actor_name', v_display_name,
        'actor_avatar_url', v_avatar_url,
        'actor_is_square', v_is_square,
        'contact_name', v_rec.contact_name,
        'kind', 'contact_joined'
      ))
    );
    v_count := v_count + 1;
  END LOOP;

  RETURN v_count;
END;
$function$;

CREATE OR REPLACE FUNCTION public.register_user_phone(
  p_phone_e164 text,
  p_country_code text DEFAULT 'NG'::text,
  p_verified boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private', 'extensions'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_e164 text;
  v_cc text;
  v_hash text;
  v_existing_owner uuid;
  v_notified integer := 0;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Please sign in first.');
  END IF;

  v_e164 := regexp_replace(btrim(coalesce(p_phone_e164, '')), '[^0-9+]', '', 'g');
  IF v_e164 !~ '^\+[1-9][0-9]{6,14}$' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Enter a valid phone number with country code.');
  END IF;

  v_cc := upper(left(coalesce(nullif(btrim(p_country_code), ''), 'NG'), 4));
  v_hash := encode(extensions.digest('kruz_phone_v1:' || v_e164, 'sha256'), 'hex');

  SELECT user_id INTO v_existing_owner
    FROM public.user_phone_identities
   WHERE phone_e164 = v_e164 OR phone_hash = v_hash
   LIMIT 1;

  IF v_existing_owner IS NOT NULL AND v_existing_owner <> v_uid THEN
    RETURN jsonb_build_object('ok', false, 'error', 'This phone number is already linked to another Kruz account.');
  END IF;

  INSERT INTO public.user_phone_identities (user_id, phone_e164, phone_hash, country_code, phone_verified, updated_at)
  VALUES (v_uid, v_e164, v_hash, v_cc, coalesce(p_verified, false), now())
  ON CONFLICT (user_id) DO UPDATE SET
    phone_e164 = EXCLUDED.phone_e164,
    phone_hash = EXCLUDED.phone_hash,
    country_code = EXCLUDED.country_code,
    phone_verified = EXCLUDED.phone_verified OR public.user_phone_identities.phone_verified,
    updated_at = now();

  v_notified := private.notify_contacts_user_joined(v_uid, v_hash);

  RETURN jsonb_build_object(
    'ok', true,
    'phone_e164', v_e164,
    'country_code', v_cc,
    'notified_contacts', v_notified
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.sync_user_contacts(
  p_contacts jsonb
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_item jsonb;
  v_hash text;
  v_name text;
  v_synced integer := 0;
  v_matches jsonb := '[]'::jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Please sign in first.');
  END IF;

  IF p_contacts IS NULL OR jsonb_typeof(p_contacts) <> 'array' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Could not read your contacts list.');
  END IF;

  FOR v_item IN
    SELECT value
      FROM jsonb_array_elements(p_contacts)
     LIMIT 2000
  LOOP
    v_hash := lower(btrim(coalesce(v_item ->> 'phone_hash', '')));
    v_name := left(btrim(coalesce(v_item ->> 'contact_name', '')), 80);

    IF v_hash ~ '^[0-9a-f]{64}$' AND char_length(v_name) > 0 THEN
      INSERT INTO public.user_contacts (owner_id, contact_phone_hash, contact_name, updated_at)
      VALUES (v_uid, v_hash, v_name, now())
      ON CONFLICT (owner_id, contact_phone_hash) DO UPDATE SET
        contact_name = EXCLUDED.contact_name,
        updated_at = now();
      v_synced := v_synced + 1;
    END IF;
  END LOOP;

  UPDATE public.user_contacts uc
     SET matched_user_id = upi.user_id,
         updated_at = now()
    FROM public.user_phone_identities upi
   WHERE uc.owner_id = v_uid
     AND uc.contact_phone_hash = upi.phone_hash
     AND upi.user_id <> v_uid
     AND (uc.matched_user_id IS NULL OR uc.matched_user_id <> upi.user_id);

  SELECT coalesce(jsonb_agg(row_obj ORDER BY row_obj->>'contact_name'), '[]'::jsonb)
    INTO v_matches
    FROM (
      SELECT DISTINCT ON (pr.id)
        jsonb_strip_nulls(jsonb_build_object(
          'id', pr.id,
          'handle', pr.handle,
          'display_name', coalesce(nullif(pr.display_name, ''), pr.handle, 'Kruz User'),
          'avatar_url', nullif(pr.avatar_url, ''),
          'avatar_shape', coalesce(nullif(pr.avatar_shape, ''), 'circle'),
          'account_tier', coalesce(nullif(pr.account_tier, ''), 'free'),
          'contact_name', uc.contact_name,
          'is_following', EXISTS (
            SELECT 1 FROM public.follows f
             WHERE f.follower_id = v_uid AND f.followee_id = pr.id
          )
        )) AS row_obj
        FROM public.user_contacts uc
        JOIN public.profiles pr ON pr.id = uc.matched_user_id
       WHERE uc.owner_id = v_uid
         AND uc.matched_user_id IS NOT NULL
         AND uc.matched_user_id <> v_uid
         AND coalesce(pr.is_banned, false) = false
         AND NOT EXISTS (
           SELECT 1 FROM public.user_blocks b
            WHERE (b.blocker_id = v_uid AND b.blocked_id = pr.id)
               OR (b.blocker_id = pr.id AND b.blocked_id = v_uid)
         )
       ORDER BY pr.id, uc.updated_at DESC
       LIMIT 200
    ) s;

  RETURN jsonb_build_object(
    'ok', true,
    'synced_count', v_synced,
    'matches', v_matches
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.delete_synced_contacts()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_deleted integer := 0;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Please sign in first.');
  END IF;

  DELETE FROM public.user_contacts WHERE owner_id = v_uid;
  GET DIAGNOSTICS v_deleted = ROW_COUNT;

  RETURN jsonb_build_object('ok', true, 'deleted_count', v_deleted);
END;
$function$;

CREATE OR REPLACE FUNCTION public.get_my_phone_and_contacts_status()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_e164 text;
  v_cc text;
  v_verified boolean := false;
  v_count integer := 0;
  v_masked text := NULL;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Please sign in first.');
  END IF;

  SELECT phone_e164, country_code, phone_verified
    INTO v_e164, v_cc, v_verified
    FROM public.user_phone_identities
   WHERE user_id = v_uid;

  IF v_e164 IS NOT NULL THEN
    v_masked := left(v_e164, greatest(3, char_length(v_e164) - 4))
      || repeat('•', greatest(0, char_length(v_e164) - greatest(3, char_length(v_e164) - 4) - 2))
      || right(v_e164, 2);
  END IF;

  SELECT count(*)::int INTO v_count
    FROM public.user_contacts
   WHERE owner_id = v_uid;

  RETURN jsonb_build_object(
    'ok', true,
    'has_phone', v_e164 IS NOT NULL,
    'phone_masked', v_masked,
    'country_code', coalesce(v_cc, 'NG'),
    'phone_verified', coalesce(v_verified, false),
    'synced_contacts_count', v_count
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.register_user_phone(text, text, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.register_user_phone(text, text, boolean) TO authenticated, service_role;

REVOKE ALL ON FUNCTION public.sync_user_contacts(jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.sync_user_contacts(jsonb) TO authenticated, service_role;

REVOKE ALL ON FUNCTION public.delete_synced_contacts() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.delete_synced_contacts() TO authenticated, service_role;

REVOKE ALL ON FUNCTION public.get_my_phone_and_contacts_status() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_my_phone_and_contacts_status() TO authenticated, service_role;

REVOKE ALL ON FUNCTION private.notify_contacts_user_joined(uuid, text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION private.notify_contacts_user_joined(uuid, text) TO service_role;

-- 5. Fix public.edit_own_post (use verified_since / account_tier, exempt scheduled posts) + add public.update_own_scheduled_post
CREATE OR REPLACE FUNCTION public.edit_own_post(
  p_post_id uuid,
  p_body text,
  p_title text DEFAULT NULL::text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_is_premium boolean;
  v_post record;
  v_post_json jsonb;
  v_is_scheduled boolean;
  v_edit_base timestamptz;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;

  SELECT * INTO v_post FROM public.posts WHERE id = p_post_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'Post not found'; END IF;
  IF v_post.deleted_at IS NOT NULL THEN RAISE EXCEPTION 'Post was deleted'; END IF;
  IF v_post.author_id <> v_uid THEN RAISE EXCEPTION 'You can only edit your own posts'; END IF;

  v_post_json := to_jsonb(v_post);
  v_is_scheduled := (
    (v_post_json ->> 'status') = 'scheduled'
    OR (NOT (v_post_json ? 'status') AND v_post.scheduled_for IS NOT NULL AND v_post.scheduled_for > now())
  );

  IF NOT v_is_scheduled THEN
    SELECT (verified_since IS NOT NULL OR coalesce(account_tier, 'free') <> 'free')
      INTO v_is_premium
      FROM public.profiles
     WHERE id = v_uid;

    IF NOT coalesce(v_is_premium, false) THEN
      RAISE EXCEPTION 'Editing posts is a Kruz Premium feature';
    END IF;

    v_edit_base := coalesce(nullif(v_post_json ->> 'published_at', '')::timestamptz, v_post.created_at);
    IF now() - v_edit_base > interval '15 minutes' THEN
      RAISE EXCEPTION 'Edit window expired (posts can be edited within 15 minutes)';
    END IF;
  END IF;

  UPDATE public.posts
     SET body = left(btrim(coalesce(p_body, body)), 2000),
         title = CASE WHEN p_title IS NOT NULL THEN NULLIF(left(btrim(p_title), 240), '') ELSE title END,
         edited_at = now()
   WHERE id = p_post_id
  RETURNING * INTO v_post;

  RETURN jsonb_build_object(
    'ok', true,
    'id', v_post.id,
    'body', v_post.body,
    'title', v_post.title,
    'edited_at', v_post.edited_at
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.update_own_scheduled_post(
  p_post_id uuid,
  p_body text DEFAULT NULL,
  p_title text DEFAULT NULL,
  p_scheduled_for timestamptz DEFAULT NULL,
  p_media_json jsonb DEFAULT NULL,
  p_poll_json jsonb DEFAULT NULL,
  p_reply_policy text DEFAULT NULL,
  p_community_slug text DEFAULT NULL,
  p_flair text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_post record;
  v_post_json jsonb;
  v_is_scheduled boolean;
  v_clean_reply_policy text;
  v_root_id uuid;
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

  v_post_json := to_jsonb(v_post);
  v_is_scheduled := (
    (v_post_json ->> 'status') = 'scheduled'
    OR (NOT (v_post_json ? 'status') AND v_post.scheduled_for IS NOT NULL AND v_post.scheduled_for > now())
  );

  IF NOT v_is_scheduled THEN
    RAISE EXCEPTION 'Only scheduled posts can be updated with update_own_scheduled_post';
  END IF;

  IF p_scheduled_for IS NOT NULL AND p_scheduled_for <= now() THEN
    RAISE EXCEPTION 'Scheduled time must be in the future';
  END IF;

  IF p_reply_policy IS NOT NULL THEN
    v_clean_reply_policy := lower(btrim(p_reply_policy));
    IF v_clean_reply_policy NOT IN ('everyone', 'following', 'verified', 'mentions') THEN
      RAISE EXCEPTION 'Invalid reply_policy';
    END IF;
  END IF;

  UPDATE public.posts
     SET body = CASE WHEN p_body IS NOT NULL THEN left(btrim(p_body), 2000) ELSE body END,
         title = CASE WHEN p_title IS NOT NULL THEN NULLIF(left(btrim(p_title), 240), '') ELSE title END,
         scheduled_for = coalesce(p_scheduled_for, scheduled_for),
         media_json = coalesce(p_media_json, media_json),
         poll_json = CASE WHEN p_poll_json IS NULL THEN poll_json WHEN jsonb_typeof(p_poll_json) = 'null' THEN NULL ELSE p_poll_json END,
         reply_policy = coalesce(v_clean_reply_policy, reply_policy),
         community_slug = CASE WHEN p_community_slug IS NOT NULL THEN NULLIF(btrim(p_community_slug), '') ELSE community_slug END,
         flair = CASE WHEN p_flair IS NOT NULL THEN NULLIF(left(btrim(p_flair), 64), '') ELSE flair END,
         edited_at = now()
   WHERE id = p_post_id
  RETURNING * INTO v_post;

  IF p_scheduled_for IS NOT NULL THEN
    v_root_id := coalesce(v_post.thread_root_id, v_post.id);
    UPDATE public.posts
       SET scheduled_for = p_scheduled_for,
           edited_at = now()
     WHERE author_id = v_uid
       AND deleted_at IS NULL
       AND (id = v_root_id OR thread_root_id = v_root_id)
       AND id <> p_post_id;
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'id', v_post.id,
    'body', v_post.body,
    'title', v_post.title,
    'scheduled_for', v_post.scheduled_for,
    'media_json', v_post.media_json,
    'poll_json', v_post.poll_json,
    'reply_policy', v_post.reply_policy,
    'community_slug', v_post.community_slug,
    'flair', v_post.flair,
    'edited_at', v_post.edited_at
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.edit_own_post(uuid, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.edit_own_post(uuid, text, text) TO authenticated;

REVOKE ALL ON FUNCTION public.update_own_scheduled_post(uuid, text, text, timestamptz, jsonb, jsonb, text, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.update_own_scheduled_post(uuid, text, text, timestamptz, jsonb, jsonb, text, text, text) TO authenticated;

-- 6. Security & privilege hardening
REVOKE EXECUTE ON FUNCTION public.purge_expired_stories() FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.purge_expired_stories() TO service_role;

CREATE OR REPLACE FUNCTION public.verify_market_ledger_chain(p_post_id uuid DEFAULT NULL::uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private', 'extensions', 'pg_temp'
AS $function$
DECLARE
  v_m RECORD;
  v_t RECORD;
  v_expected_prev TEXT;
  v_expected_hash TEXT;
  v_checked BIGINT := 0;
  v_broken_at BIGINT := NULL;
  v_broken_market UUID := NULL;
  v_head TEXT := 'GENESIS';
BEGIN
  IF p_post_id IS NULL
     AND NOT private.is_service_role()
     AND NOT private.is_kruz_admin() THEN
    RAISE EXCEPTION 'post_id required';
  END IF;

  FOR v_m IN
    SELECT id FROM public.post_markets
    WHERE p_post_id IS NULL OR post_id = p_post_id
    ORDER BY created_at ASC
  LOOP
    v_expected_prev := 'GENESIS';
    FOR v_t IN
      SELECT * FROM public.market_trades
      WHERE market_id = v_m.id AND seq_no IS NOT NULL
      ORDER BY seq_no ASC
    LOOP
      v_checked := v_checked + 1;
      v_expected_hash := private.kz_trade_entry_hash(
        v_t.market_id, v_t.seq_no, v_expected_prev, v_t.user_id, v_t.side,
        v_t.shares, v_t.kz_amount, v_t.fee_kz, v_t.spot_after_kz
      );
      IF v_t.prev_hash <> v_expected_prev OR v_t.entry_hash <> v_expected_hash THEN
        v_broken_at := v_t.seq_no;
        v_broken_market := v_t.market_id;
        EXIT;
      END IF;
      v_expected_prev := v_t.entry_hash;
      v_head := v_t.entry_hash;
    END LOOP;
    EXIT WHEN v_broken_at IS NOT NULL;
  END LOOP;

  RETURN jsonb_build_object(
    'valid', v_broken_at IS NULL,
    'checked', v_checked,
    'broken_at_seq', v_broken_at,
    'broken_market_id', v_broken_market,
    'head_hash', v_head
  );
END;
$function$;

-- Revoke PUBLIC/anon/authenticated execution on private.* functions
-- (preserving authenticated EXECUTE only on the 4 RLS-policy helpers)
DO $$
DECLARE
  v_fn record;
BEGIN
  FOR v_fn IN
    SELECT p.oid::regprocedure AS sig, p.proname
      FROM pg_proc p
      JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'private'
  LOOP
    IF v_fn.proname IN ('is_kruz_admin', 'is_call_member', 'is_conversation_member', 'is_conversation_admin') THEN
      EXECUTE format('REVOKE ALL ON FUNCTION %s FROM PUBLIC, anon', v_fn.sig);
      EXECUTE format('GRANT EXECUTE ON FUNCTION %s TO authenticated, service_role', v_fn.sig);
    ELSE
      EXECUTE format('REVOKE ALL ON FUNCTION %s FROM PUBLIC, anon, authenticated', v_fn.sig);
      EXECUTE format('GRANT EXECUTE ON FUNCTION %s TO service_role', v_fn.sig);
    END IF;
  END LOOP;
END $$;

-- 7. Wrap unwrapped auth.uid() calls in (SELECT auth.uid()) + preserve Who to Follow override
CREATE OR REPLACE FUNCTION public.get_suggested_creators(p_limit integer DEFAULT 10)
RETURNS jsonb
LANGUAGE sql
VOLATILE
SECURITY DEFINER
SET search_path TO ''
AS $function$
  WITH cfg AS (
    SELECT COALESCE(
      (SELECT u.id FROM auth.users u WHERE lower(u.email) = 'fortunedomination@gmail.com' LIMIT 1),
      (SELECT s.featured_creator_id FROM public.app_settings s WHERE s.id = 1 LIMIT 1)
    ) AS pinned_id,
    LEAST(GREATEST(COALESCE(p_limit, 10), 1), 50) AS eff_limit,
    (SELECT auth.uid()) AS viewer_id
  ),
  eligible AS (
    SELECT
      p.id,
      p.handle,
      p.display_name,
      p.bio,
      p.campus,
      p.home_hub,
      p.avatar_url,
      p.avatar_shape,
      p.account_tier,
      p.verified_since,
      p.affiliated_org,
      p.affiliated_org_avatar_url,
      p.followers_count,
      p.created_at,
      (p.id = cfg.pinned_id) AS is_featured,
      CASE WHEN p.id = cfg.pinned_id THEN 0 ELSE 1 END AS feat_rank,
      CASE
        WHEN cfg.viewer_id IS NULL THEN false
        ELSE EXISTS (
          SELECT 1
          FROM public.follows f
          WHERE f.follower_id = cfg.viewer_id
            AND f.followee_id = p.id
        )
      END AS is_following,
      cfg.eff_limit
    FROM public.profiles AS p
    CROSS JOIN cfg
    WHERE COALESCE(p.is_banned, false) = false
      AND COALESCE(p.account_status, 'active') NOT IN ('suspended', 'banned')
      AND (cfg.viewer_id IS NULL OR p.id <> cfg.viewer_id)
      AND (
        cfg.viewer_id IS NULL
        OR NOT EXISTS (
          SELECT 1
          FROM public.user_blocks ub
          WHERE (ub.blocker_id = cfg.viewer_id AND ub.blocked_id = p.id)
             OR (ub.blocker_id = p.id AND ub.blocked_id = cfg.viewer_id)
        )
      )
  ),
  counted AS (
    SELECT count(*)::int AS total_cnt FROM eligible
  ),
  ranked AS (
    SELECT
      e.*,
      row_number() OVER (
        ORDER BY
          e.feat_rank ASC,
          CASE WHEN c.total_cnt > e.eff_limit THEN random() ELSE 0.0 END ASC,
          COALESCE(e.followers_count, 0) DESC,
          (e.verified_since IS NOT NULL) DESC,
          e.created_at ASC
      ) AS ord
    FROM eligible AS e
    CROSS JOIN counted AS c
    ORDER BY ord ASC
    LIMIT (SELECT eff_limit FROM cfg)
  )
  SELECT COALESCE(
    jsonb_agg(
      jsonb_build_object(
        'id', r.id,
        'handle', r.handle,
        'display_name', r.display_name,
        'bio', COALESCE(r.bio, ''),
        'campus', COALESCE(r.campus, 'ALL'),
        'home_hub', COALESCE(r.home_hub, 'Lagos'),
        'avatar_url', r.avatar_url,
        'avatar_shape', COALESCE(r.avatar_shape, 'circle'),
        'account_tier', COALESCE(r.account_tier, 'free'),
        'verified', (r.verified_since IS NOT NULL OR r.account_tier IN ('premium', 'premium_pro', 'gov_school', 'org_starter', 'org_growth', 'org_scale', 'org_custom')),
        'verified_since', r.verified_since,
        'affiliated_org', r.affiliated_org,
        'affiliated_org_avatar_url', r.affiliated_org_avatar_url,
        'followers_count', COALESCE(r.followers_count, 0),
        'is_featured', COALESCE(r.is_featured, false),
        'is_following', COALESCE(r.is_following, false)
      )
      ORDER BY r.ord ASC
    ),
    '[]'::jsonb
  )
  FROM ranked AS r;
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
    JOIN public.call_participants my_cp ON my_cp.call_id = c.id AND my_cp.user_id = (SELECT auth.uid())
    LEFT JOIN public.conversations conv ON conv.id = c.conversation_id
    ORDER BY c.created_at DESC
    LIMIT 60
  ) sub;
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
  WHERE p.id <> (SELECT auth.uid())
    AND EXISTS (SELECT 1 FROM public.follows f1 WHERE f1.follower_id = (SELECT auth.uid()) AND f1.followee_id = p.id)
    AND EXISTS (SELECT 1 FROM public.follows f2 WHERE f2.follower_id = p.id AND f2.followee_id = (SELECT auth.uid()));
$function$;

CREATE OR REPLACE FUNCTION public.create_call(
  p_call_type text,
  p_title text,
  p_invitee_ids uuid[],
  p_scheduled_for timestamp with time zone,
  p_conversation_id uuid
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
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
$function$;

CREATE OR REPLACE FUNCTION public.fetch_my_analytics(p_range text DEFAULT '28D'::text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
DECLARE
  v_uid UUID := (SELECT auth.uid());
  v_range TEXT := upper(trim(COALESCE(p_range, '28D')));
  v_buckets INT;
  v_step INTERVAL;
  v_start TIMESTAMPTZ;
  v_end TIMESTAMPTZ := date_trunc('day', now()) + interval '1 day';
  v_series JSONB := '[]'::jsonb;
  v_followers INT := 0;
  v_total_views BIGINT := 0;
  v_total_likes BIGINT := 0;
  v_total_replies BIGINT := 0;
  v_total_reposts BIGINT := 0;
  v_total_bookmarks BIGINT := 0;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  IF v_range = '7D' THEN
    v_buckets := 7;
    v_step := interval '1 day';
    v_start := v_end - interval '7 days';
  ELSIF v_range = '90D' THEN
    v_buckets := 12;
    v_step := interval '7 days';
    v_start := v_end - interval '84 days';
  ELSIF v_range = '1Y' THEN
    v_buckets := 12;
    v_step := interval '1 month';
    v_end := date_trunc('month', now()) + interval '1 month';
    v_start := v_end - interval '12 months';
  ELSE
    v_range := '28D';
    v_buckets := 14;
    v_step := interval '2 days';
    v_start := v_end - interval '28 days';
  END IF;

  SELECT COALESCE(followers_count, 0) INTO v_followers FROM public.profiles WHERE id = v_uid;

  SELECT
    COALESCE(SUM(views_count), 0),
    COALESCE(SUM(likes_count), 0),
    COALESCE(SUM(replies_count), 0),
    COALESCE(SUM(reposts_count), 0),
    COALESCE(SUM(bookmarks_count), 0)
  INTO v_total_views, v_total_likes, v_total_replies, v_total_reposts, v_total_bookmarks
  FROM public.posts
  WHERE author_id = v_uid AND created_at >= v_start AND created_at < v_end;

  WITH buckets AS (
    SELECT
      g AS idx,
      v_start + (g * v_step) AS b_start,
      v_start + ((g + 1) * v_step) AS b_end
    FROM generate_series(0, v_buckets - 1) AS g
  )
  SELECT COALESCE(jsonb_agg(
    jsonb_build_object(
      'label', CASE
        WHEN v_range = '1Y' THEN to_char(b.b_start, 'Mon')
        WHEN v_range = '7D' THEN to_char(b.b_start, 'Dy')
        ELSE to_char(b.b_start, 'Mon DD')
      END,
      'impressions', COALESCE(p.views_sum, 0),
      'engagements', COALESCE(p.eng_sum, 0),
      'likes', COALESCE(p.likes_sum, 0),
      'replies', COALESCE(p.replies_sum, 0),
      'reposts', COALESCE(p.reposts_sum, 0)
    ) ORDER BY b.idx ASC
  ), '[]'::jsonb)
  INTO v_series
  FROM buckets b
  LEFT JOIN LATERAL (
    SELECT
      SUM(views_count)::bigint AS views_sum,
      SUM(likes_count + replies_count + reposts_count)::bigint AS eng_sum,
      SUM(likes_count)::bigint AS likes_sum,
      SUM(replies_count)::bigint AS replies_sum,
      SUM(reposts_count)::bigint AS reposts_sum
    FROM public.posts
    WHERE author_id = v_uid AND created_at >= b.b_start AND created_at < b.b_end
  ) p ON true;

  RETURN jsonb_build_object(
    'range', v_range,
    'views', v_total_views,
    'likes', v_total_likes,
    'replies', v_total_replies,
    'reposts', v_total_reposts,
    'bookmarks', v_total_bookmarks,
    'followers', v_followers,
    'series', v_series
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.admin_grant_achievement(
  p_user_id uuid,
  p_slug text,
  p_reason text DEFAULT ''::text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private', 'pg_temp'
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_ach public.achievements%ROWTYPE;
  v_max_thr integer;
BEGIN
  IF NOT private.is_service_role() AND NOT private.is_kruz_admin() THEN
    RETURN jsonb_build_object('ok', false, 'error', 'forbidden');
  END IF;

  SELECT * INTO v_ach FROM public.achievements WHERE slug = btrim(COALESCE(p_slug, '')) AND is_active = true;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok', false, 'error', 'achievement_not_found'); END IF;

  SELECT COALESCE(MAX((value ->> 'threshold')::integer), 1) INTO v_max_thr
  FROM jsonb_array_elements(v_ach.tier_thresholds);

  PERFORM private.upsert_achievement_progress(
    p_user_id, v_ach.slug, v_max_thr,
    jsonb_build_object('granted_by_admin', true, 'reason', COALESCE(p_reason, '')),
    true
  );

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    v_uid,
    COALESCE((SELECT email FROM auth.users WHERE id = v_uid), 'service_role'),
    'grant_achievement',
    'profile',
    p_user_id::text,
    jsonb_build_object('slug', v_ach.slug, 'reason', COALESCE(p_reason, ''))
  );

  RETURN jsonb_build_object('ok', true, 'slug', v_ach.slug);
END;
$function$;
