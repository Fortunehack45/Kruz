-- v73: Phone number identities, privacy-safe contacts matching, contact_joined notifications, and symmetric Squads karma trigger

-- 1. Fix asymmetric Squads karma_score updates
CREATE OR REPLACE FUNCTION public.sync_squad_vote_counts()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_author_id uuid;
BEGIN
  IF TG_OP = 'INSERT' THEN
    IF NEW.vote = 1 THEN
      UPDATE public.posts SET upvotes_count = upvotes_count + 1 WHERE id = NEW.post_id RETURNING author_id INTO v_author_id;
    ELSE
      UPDATE public.posts SET downvotes_count = downvotes_count + 1 WHERE id = NEW.post_id RETURNING author_id INTO v_author_id;
    END IF;
    IF v_author_id IS NOT NULL THEN
      UPDATE public.profiles SET karma_score = karma_score + NEW.vote WHERE id = v_author_id;
    END IF;
  ELSIF TG_OP = 'UPDATE' AND OLD.vote <> NEW.vote THEN
    IF NEW.vote = 1 THEN
      UPDATE public.posts
         SET upvotes_count = upvotes_count + 1,
             downvotes_count = greatest(0, downvotes_count - 1)
       WHERE id = NEW.post_id
       RETURNING author_id INTO v_author_id;
    ELSE
      UPDATE public.posts
         SET downvotes_count = downvotes_count + 1,
             upvotes_count = greatest(0, upvotes_count - 1)
       WHERE id = NEW.post_id
       RETURNING author_id INTO v_author_id;
    END IF;
    IF v_author_id IS NOT NULL THEN
      UPDATE public.profiles SET karma_score = karma_score + (NEW.vote - OLD.vote) WHERE id = v_author_id;
    END IF;
  ELSIF TG_OP = 'DELETE' THEN
    IF OLD.vote = 1 THEN
      UPDATE public.posts SET upvotes_count = greatest(0, upvotes_count - 1) WHERE id = OLD.post_id RETURNING author_id INTO v_author_id;
    ELSE
      UPDATE public.posts SET downvotes_count = greatest(0, downvotes_count - 1) WHERE id = OLD.post_id RETURNING author_id INTO v_author_id;
    END IF;
    IF v_author_id IS NOT NULL THEN
      UPDATE public.profiles SET karma_score = karma_score - OLD.vote WHERE id = v_author_id;
    END IF;
  END IF;
  RETURN NULL;
END;
$function$;

-- 2. contact_joined uses profiles.notification_preferences JSONB key with fallback to new_followers
-- (no ALTER TABLE needed on public.notification_preferences)

-- 3. Private owner-only phone identity table (never exposed via public profiles)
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
  USING (user_id = (SELECT auth.uid()))
  WITH CHECK (user_id = (SELECT auth.uid()));

REVOKE ALL ON public.user_phone_identities FROM anon;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.user_phone_identities TO authenticated;

-- 4. Privacy-safe hashed contacts table (stores only E.164 SHA-256 hash + owner's saved display name)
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
  USING (owner_id = (SELECT auth.uid()))
  WITH CHECK (owner_id = (SELECT auth.uid()));

REVOKE ALL ON public.user_contacts FROM anon;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.user_contacts TO authenticated;

-- 5. Extend private.enqueue_kruz_notification to support contact_joined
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
      IF v_prefs ? 'contact_joined' THEN
        v_pref_allowed := coalesce((v_prefs ->> 'contact_joined')::boolean, true);
      ELSE
        v_pref_allowed := coalesce((v_prefs ->> 'new_followers')::boolean, true);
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
    ELSIF v_kind = 'contact_joined' AND coalesce(v_np.new_followers, true) = false THEN RETURN;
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

-- 6. Reverse lookup notifier using each recipient's saved contact name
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

-- 7. Public RPC: register authenticated user's E.164 phone number and notify synced contacts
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

-- 8. Public RPC: sync hashed contacts batch (max 2,000) and return matched Kruz friends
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

  -- Link any contacts that already belong to registered Kruz users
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

-- 9. Public RPC: delete synced contacts (App Store / Google Play compliance)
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

-- 10. Public RPC: status summary for Settings & Privacy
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

-- Grants for RPCs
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
