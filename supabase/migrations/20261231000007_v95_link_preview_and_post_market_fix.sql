-- v95: Link preview cards on posts + Post Market ticker & fee transparency fixes

-- 1. Add nullable link_preview_json to public.posts with lightweight shape/size check
ALTER TABLE public.posts
  ADD COLUMN IF NOT EXISTS link_preview_json jsonb DEFAULT NULL;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1
    FROM pg_constraint
    WHERE conname = 'posts_link_preview_json_chk'
      AND conrelid = 'public.posts'::regclass
  ) THEN
    ALTER TABLE public.posts
      ADD CONSTRAINT posts_link_preview_json_chk
      CHECK (
        link_preview_json IS NULL
        OR (
          jsonb_typeof(link_preview_json) = 'object'
          AND octet_length(link_preview_json::text) <= 8192
          AND (
            NOT (link_preview_json ? 'url')
            OR (
              jsonb_typeof(link_preview_json -> 'url') = 'string'
              AND (link_preview_json ->> 'url') ~* '^https?://'
            )
          )
        )
      );
  END IF;
END $$;

-- 2. Guard direct client edits to link_preview_json on published posts
CREATE OR REPLACE FUNCTION private.trg_guard_direct_content_edit()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
BEGIN
  IF current_setting('app.kruz_allow_content_edit', true) = '1' THEN RETURN NEW; END IF;
  IF current_user IN ('postgres', 'supabase_admin', 'service_role') THEN RETURN NEW; END IF;
  IF TG_TABLE_NAME = 'posts' THEN
    IF NEW.deleted_at IS NOT NULL OR coalesce(OLD.status, 'published') = 'scheduled' THEN RETURN NEW; END IF;
    IF NEW.body IS DISTINCT FROM OLD.body
       OR NEW.title IS DISTINCT FROM OLD.title
       OR NEW.media_json IS DISTINCT FROM OLD.media_json
       OR NEW.sound_title IS DISTINCT FROM OLD.sound_title
       OR NEW.link_preview_json IS DISTINCT FROM OLD.link_preview_json THEN
      RAISE EXCEPTION 'Use edit_own_post to edit published posts';
    END IF;
  ELSIF TG_TABLE_NAME = 'post_comments' THEN
    IF NEW.deleted_at IS NOT NULL THEN RETURN NEW; END IF;
    IF NEW.body IS DISTINCT FROM OLD.body OR NEW.media_url IS DISTINCT FROM OLD.media_url THEN
      RAISE EXCEPTION 'Use edit_own_comment to edit comments and replies';
    END IF;
  END IF;
  RETURN NEW;
END;
$function$;

-- 3. Drop old signatures so we do not create duplicate overloads when adding p_link_preview_json
DROP FUNCTION IF EXISTS public.edit_own_post(uuid, text, text, jsonb, text, uuid, text);
DROP FUNCTION IF EXISTS public.update_own_scheduled_post(uuid, text, text, timestamp with time zone, jsonb, jsonb, text, text, text);

-- 4. Update edit_own_post to support optional p_link_preview_json (pass '{}' to clear)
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
  v_account_tier text; v_post public.posts%ROWTYPE; v_updated public.posts%ROWTYPE; v_is_scheduled boolean;
  v_next_body text; v_next_title text; v_next_media jsonb; v_next_lp jsonb;
  v_next_flair text; v_next_flair_id uuid; v_next_flair_color text; v_next_flair_text_color text; v_next_sound text;
  v_flair_row record; v_new_ver integer; v_old_mentions text[]; v_mention record; v_actor_name text; v_tab text;
  v_max_edits constant integer := 10;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  SELECT * INTO v_post FROM public.posts WHERE id = p_post_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'Post not found'; END IF;
  IF v_post.deleted_at IS NOT NULL THEN RAISE EXCEPTION 'Post was deleted'; END IF;
  IF v_post.author_id <> v_uid THEN RAISE EXCEPTION 'You can only edit your own posts'; END IF;
  v_is_scheduled := (coalesce(v_post.status, 'published') = 'scheduled' OR (v_post.status IS NULL AND v_post.scheduled_for IS NOT NULL AND v_post.scheduled_for > now()));
  IF NOT v_is_scheduled THEN
    SELECT coalesce(account_tier, 'free'), coalesce(nullif(display_name, ''), handle, 'Someone') INTO v_account_tier, v_actor_name FROM public.profiles WHERE id = v_uid;
    IF coalesce(v_account_tier, 'free') = 'free' THEN RAISE EXCEPTION 'Editing posts is available on Kruz Premium and above'; END IF;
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

-- 5. Update update_own_scheduled_post to support optional p_link_preview_json (pass '{}' to clear)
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
  p_link_preview_json jsonb DEFAULT NULL::jsonb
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
  v_next_lp jsonb;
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

  IF p_link_preview_json IS NULL THEN
    v_next_lp := v_post.link_preview_json;
  ELSIF jsonb_typeof(p_link_preview_json) = 'null' OR p_link_preview_json = '{}'::jsonb THEN
    v_next_lp := NULL;
  ELSIF jsonb_typeof(p_link_preview_json) = 'object' AND (p_link_preview_json ->> 'url') ~* '^https?://' AND octet_length(p_link_preview_json::text) <= 8192 THEN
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

  UPDATE public.posts
     SET body = CASE WHEN p_body IS NOT NULL THEN left(btrim(p_body), 2000) ELSE body END,
         title = CASE WHEN p_title IS NOT NULL THEN NULLIF(left(btrim(p_title), 240), '') ELSE title END,
         scheduled_for = coalesce(p_scheduled_for, scheduled_for),
         media_json = coalesce(p_media_json, media_json),
         link_preview_json = v_next_lp,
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
    'link_preview_json', v_post.link_preview_json,
    'poll_json', v_post.poll_json,
    'reply_policy', v_post.reply_policy,
    'community_slug', v_post.community_slug,
    'flair', v_post.flair,
    'edited_at', v_post.edited_at
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.update_own_scheduled_post(uuid, text, text, timestamp with time zone, jsonb, jsonb, text, text, text, jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.update_own_scheduled_post(uuid, text, text, timestamp with time zone, jsonb, jsonb, text, text, text, jsonb) TO authenticated, service_role;

-- 6. Fix execute_kz_trade_v2: derive auto-created post market ticker from the POST AUTHOR handle, not the buyer handle
CREATE OR REPLACE FUNCTION public.execute_kz_trade_v2(
  p_post_id uuid,
  p_side text,
  p_amount_kz numeric DEFAULT NULL::numeric,
  p_shares_to_sell numeric DEFAULT NULL::numeric,
  p_idempotency_key text DEFAULT NULL::text
)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'private', 'extensions', 'pg_temp'
AS $function$
DECLARE
  v_uid UUID := auth.uid();
  v_side TEXT := lower(trim(COALESCE(p_side, '')));
  v_idem TEXT := NULLIF(trim(COALESCE(p_idempotency_key, '')), '');
  v_existing public.market_trades%ROWTYPE;
  v_profile public.profiles%ROWTYPE;
  v_post public.posts%ROWTYPE;
  v_author_handle TEXT;
  v_market public.post_markets%ROWTYPE;
  v_pos public.market_positions%ROWTYPE;
  v_gross NUMERIC;
  v_total_fee NUMERIC;
  v_creator_fee NUMERIC;
  v_protocol_fee NUMERIC;
  v_net NUMERIC;
  v_shares NUMERIC;
  v_new_supply NUMERIC;
  v_new_reserve NUMERIC;
  v_new_spot NUMERIC;
  v_new_balance NUMERIC;
  v_new_pos_shares NUMERIC;
  v_new_pos_avg NUMERIC;
  v_holders INT;
  v_last_trade_at TIMESTAMPTZ;
  v_prev_seq BIGINT := 0;
  v_prev_hash TEXT := 'GENESIS';
  v_next_seq BIGINT;
  v_entry_hash TEXT;
  v_ticker TEXT;
  v_trade_id UUID;
  v_trader_name TEXT;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  IF v_side NOT IN ('buy', 'sell') THEN
    RAISE EXCEPTION 'Invalid trade side';
  END IF;

  IF v_idem IS NOT NULL THEN
    SELECT * INTO v_existing FROM public.market_trades WHERE idempotency_key = v_idem AND user_id = v_uid;
    IF FOUND THEN
      RETURN jsonb_build_object(
        'replayed', true,
        'trade_id', v_existing.id,
        'seq_no', v_existing.seq_no,
        'side', v_existing.side,
        'shares', v_existing.shares,
        'kz_amount', v_existing.kz_amount,
        'fee_kz', v_existing.fee_kz,
        'creator_fee_kz', v_existing.creator_fee_kz,
        'protocol_fee_kz', v_existing.protocol_fee_kz,
        'spot_after_kz', v_existing.spot_after_kz,
        'entry_hash', v_existing.entry_hash
      );
    END IF;
  END IF;

  SELECT * INTO v_profile FROM public.profiles WHERE id = v_uid FOR UPDATE;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Profile not found';
  END IF;
  IF COALESCE(v_profile.is_banned, false) THEN
    RAISE EXCEPTION 'Account suspended from trading';
  END IF;

  SELECT * INTO v_post FROM public.posts WHERE id = p_post_id;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Post not found';
  END IF;

  SELECT * INTO v_market FROM public.post_markets WHERE post_id = p_post_id FOR UPDATE;
  IF NOT FOUND THEN
    -- Use the post author's handle (never the buyer's handle) for the market ticker
    SELECT handle INTO v_author_handle FROM public.profiles WHERE id = v_post.author_id;
    v_ticker := upper(left(regexp_replace(COALESCE(v_author_handle, 'KRUZ'), '[^a-zA-Z0-9]', '', 'g'), 5));
    IF length(v_ticker) < 2 THEN v_ticker := 'KRUZ'; END IF;
    INSERT INTO public.post_markets (post_id, ticker, shares_supply, reserve_kz, heat_score, volume_kz, holders_count, price_floor_kz)
    VALUES (p_post_id, v_ticker, 0, 0, 0, 0, 0, 0.10)
    ON CONFLICT (post_id) DO NOTHING;
    SELECT * INTO v_market FROM public.post_markets WHERE post_id = p_post_id FOR UPDATE;
  END IF;

  SELECT MAX(created_at) INTO v_last_trade_at
  FROM public.market_trades
  WHERE market_id = v_market.id AND user_id = v_uid;
  IF v_last_trade_at IS NOT NULL AND now() - v_last_trade_at < interval '2 seconds' THEN
    RAISE EXCEPTION 'Please wait 2 seconds between trades';
  END IF;

  SELECT * INTO v_pos FROM public.market_positions WHERE market_id = v_market.id AND user_id = v_uid FOR UPDATE;

  IF v_side = 'buy' THEN
    v_gross := ROUND(COALESCE(p_amount_kz, 0), 2);
    IF v_gross < 0.50 THEN
      RAISE EXCEPTION 'Minimum buy is 0.50 KZ';
    END IF;
    IF v_gross > 500.00 THEN
      RAISE EXCEPTION 'Maximum single trade is 500.00 KZ';
    END IF;
    IF v_profile.kz_balance < v_gross THEN
      RAISE EXCEPTION 'Insufficient KZ balance';
    END IF;

    v_total_fee := ROUND(v_gross * 0.03, 6);
    v_creator_fee := ROUND(v_gross * 0.01, 6);
    v_protocol_fee := v_total_fee - v_creator_fee;
    v_net := v_gross - v_total_fee;

    v_shares := ROUND((-(1.00 + 0.04 * v_market.shares_supply) + sqrt(power(1.00 + 0.04 * v_market.shares_supply, 2) + 0.08 * v_net)) / 0.04, 6);
    IF v_shares <= 0 THEN
      RAISE EXCEPTION 'Trade amount too small for curve';
    END IF;

    v_new_supply := v_market.shares_supply + v_shares;
    v_new_reserve := v_market.reserve_kz + v_net;
    v_new_balance := v_profile.kz_balance - v_gross;

    v_new_pos_shares := COALESCE(v_pos.shares, 0) + v_shares;
    v_new_pos_avg := CASE
      WHEN v_new_pos_shares > 0 THEN ROUND(((COALESCE(v_pos.shares, 0) * COALESCE(v_pos.avg_entry_kz, 0)) + v_gross) / v_new_pos_shares, 6)
      ELSE 0
    END;
  ELSE
    v_shares := ROUND(COALESCE(p_shares_to_sell, 0), 6);
    IF v_shares <= 0 THEN
      RAISE EXCEPTION 'Sell shares must be positive';
    END IF;
    IF COALESCE(v_pos.shares, 0) < v_shares THEN
      RAISE EXCEPTION 'Insufficient shares owned';
    END IF;
    IF v_market.shares_supply < v_shares THEN
      RAISE EXCEPTION 'Market supply underflow blocked';
    END IF;

    v_new_supply := GREATEST(0, v_market.shares_supply - v_shares);
    v_gross := LEAST(v_market.reserve_kz, private.kz_curve_cost(v_new_supply, v_shares));
    IF v_gross > 500.00 THEN
      RAISE EXCEPTION 'Maximum single sell is 500.00 KZ';
    END IF;

    v_total_fee := ROUND(v_gross * 0.03, 6);
    v_creator_fee := ROUND(v_gross * 0.01, 6);
    v_protocol_fee := v_total_fee - v_creator_fee;
    v_net := v_gross - v_total_fee;

    v_new_reserve := GREATEST(0, v_market.reserve_kz - v_gross);
    v_new_balance := v_profile.kz_balance + v_net;
    v_new_pos_shares := GREATEST(0, v_pos.shares - v_shares);
    v_new_pos_avg := CASE WHEN v_new_pos_shares > 0 THEN v_pos.avg_entry_kz ELSE 0 END;
  END IF;

  v_new_spot := private.kz_spot_price(v_new_supply);

  PERFORM set_config('app.kruz_trusted_profile_write', '1', true);
  UPDATE public.profiles
  SET kz_balance = ROUND(v_new_balance, 6), updated_at = now()
  WHERE id = v_uid;

  IF v_creator_fee > 0 AND v_post.author_id IS NOT NULL THEN
    UPDATE public.profiles
    SET kz_balance = ROUND(kz_balance + v_creator_fee, 6),
        lifetime_earned_kz = ROUND(lifetime_earned_kz + v_creator_fee, 6),
        updated_at = now()
    WHERE id = v_post.author_id;
  END IF;
  PERFORM set_config('app.kruz_trusted_profile_write', '0', true);

  IF v_new_pos_shares <= 0.000001 THEN
    DELETE FROM public.market_positions WHERE market_id = v_market.id AND user_id = v_uid;
  ELSE
    INSERT INTO public.market_positions (market_id, user_id, shares, avg_entry_kz, updated_at)
    VALUES (v_market.id, v_uid, v_new_pos_shares, v_new_pos_avg, now())
    ON CONFLICT (market_id, user_id)
    DO UPDATE SET shares = EXCLUDED.shares, avg_entry_kz = EXCLUDED.avg_entry_kz, updated_at = now();
  END IF;

  SELECT COUNT(*)::int INTO v_holders FROM public.market_positions WHERE market_id = v_market.id AND shares > 0.000001;

  UPDATE public.post_markets
  SET shares_supply = ROUND(v_new_supply, 6),
      reserve_kz = ROUND(v_new_reserve, 6),
      fees_paid_kz = ROUND(fees_paid_kz + v_total_fee, 6),
      creator_royalties_kz = ROUND(creator_royalties_kz + v_creator_fee, 6),
      protocol_fees_kz = ROUND(protocol_fees_kz + v_protocol_fee, 6),
      volume_kz = ROUND(volume_kz + v_gross, 6),
      holders_count = v_holders,
      heat_score = LEAST(100, heat_score + 2),
      updated_at = now()
  WHERE id = v_market.id;

  SELECT COALESCE(seq_no, 0), COALESCE(entry_hash, 'GENESIS')
    INTO v_prev_seq, v_prev_hash
  FROM public.market_trades
  WHERE market_id = v_market.id AND seq_no IS NOT NULL
  ORDER BY seq_no DESC
  LIMIT 1;

  v_next_seq := COALESCE(v_prev_seq, 0) + 1;
  v_prev_hash := COALESCE(NULLIF(v_prev_hash, ''), 'GENESIS');
  v_entry_hash := private.kz_trade_entry_hash(
    v_market.id, v_next_seq, v_prev_hash, v_uid, v_side,
    v_shares, v_gross, v_total_fee, v_new_spot
  );

  INSERT INTO public.market_trades (
    market_id, user_id, side, shares, kz_amount, fee_kz,
    creator_fee_kz, protocol_fee_kz, spot_after_kz,
    seq_no, prev_hash, entry_hash, idempotency_key
  ) VALUES (
    v_market.id, v_uid, v_side, ROUND(v_shares, 6), ROUND(v_gross, 6), ROUND(v_total_fee, 6),
    ROUND(v_creator_fee, 6), ROUND(v_protocol_fee, 6), ROUND(v_new_spot, 6),
    v_next_seq, v_prev_hash, v_entry_hash, v_idem
  ) RETURNING id INTO v_trade_id;

  PERFORM private.enqueue_kruz_notification(
    v_uid,
    NULL,
    'market_trade',
    CASE WHEN v_side = 'buy' THEN 'Bought $' || v_market.ticker || ' shares' ELSE 'Sold $' || v_market.ticker || ' shares' END,
    ROUND(v_shares, 2)::text || ' shares · ' || ROUND(v_gross, 2)::text || ' KZ (Spot ' || ROUND(v_new_spot, 2)::text || ' KZ)',
    'pulse',
    p_post_id,
    'kruz_account',
    jsonb_strip_nulls(jsonb_build_object(
      'tx_type', 'market_trade_' || v_side,
      'amount_kz', ROUND(v_gross, 2),
      'reference', v_trade_id::text,
      'market_id', v_market.id,
      'side', v_side,
      'shares', ROUND(v_shares, 4),
      'actor_name', 'Post Market'
    ))
  );

  IF v_creator_fee > 0 AND v_post.author_id IS NOT NULL AND v_post.author_id <> v_uid THEN
    v_trader_name := coalesce(nullif(v_profile.display_name, ''), '@' || v_profile.handle, 'Someone');
    PERFORM private.enqueue_kruz_notification(
      v_post.author_id,
      v_uid,
      'market_trade',
      v_trader_name || ' traded your post ($' || v_market.ticker || ')',
      '+' || ROUND(v_creator_fee, 4)::text || ' KZ creator royalty earned (' || ROUND(v_gross, 2)::text || ' KZ ' || v_side || ')',
      'pulse',
      p_post_id,
      'kruz_account',
      jsonb_strip_nulls(jsonb_build_object(
        'tx_type', 'creator_royalty',
        'amount_kz', ROUND(v_creator_fee, 4),
        'reference', v_trade_id::text,
        'market_id', v_market.id,
        'side', v_side
      ))
    );
  END IF;

  RETURN jsonb_build_object(
    'replayed', false,
    'trade_id', v_trade_id,
    'market_id', v_market.id,
    'ticker', v_market.ticker,
    'seq_no', v_next_seq,
    'side', v_side,
    'shares', ROUND(v_shares, 4),
    'kz_amount', ROUND(v_gross, 2),
    'fee_kz', ROUND(v_total_fee, 4),
    'creator_fee_kz', ROUND(v_creator_fee, 4),
    'protocol_fee_kz', ROUND(v_protocol_fee, 4),
    'spot_after_kz', ROUND(v_new_spot, 4),
    'new_balance_kz', ROUND(v_new_balance, 2),
    'owned_shares', ROUND(v_new_pos_shares, 4),
    'holders_count', v_holders,
    'entry_hash', v_entry_hash
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.execute_kz_trade_v2(uuid, text, numeric, numeric, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.execute_kz_trade_v2(uuid, text, numeric, numeric, text) TO authenticated, service_role;

-- 7. Include creator_royalties_kz & protocol_fees_kz in fetch_post_market and get_post_market_activity
CREATE OR REPLACE FUNCTION public.fetch_post_market(p_post_id uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'private', 'extensions', 'pg_temp'
AS $function$
DECLARE
  v_uid UUID := auth.uid();
  v_market public.post_markets%ROWTYPE;
  v_pos_shares NUMERIC := 0;
  v_pos_avg NUMERIC := 0;
  v_trades JSONB := '[]'::jsonb;
  v_spot NUMERIC;
  v_holders INT := 0;
  v_head_hash TEXT := 'GENESIS';
BEGIN
  SELECT * INTO v_market FROM public.post_markets WHERE post_id = p_post_id;

  IF NOT FOUND THEN
    RETURN jsonb_build_object(
      'post_id', p_post_id,
      'exists', false,
      'spot_kz', 1.00,
      'floor_kz', 0.10,
      'shares_supply', 0,
      'reserve_kz', 0,
      'volume_kz', 0,
      'creator_royalties_kz', 0,
      'protocol_fees_kz', 0,
      'fees_paid_kz', 0,
      'heat_score', 0,
      'holders_count', 0,
      'owned_shares', 0,
      'avg_entry_kz', 0,
      'change_24h_pct', 0,
      'head_hash', 'GENESIS',
      'trades', '[]'::jsonb
    );
  END IF;

  v_spot := private.kz_spot_price(v_market.shares_supply);
  SELECT COUNT(*)::int INTO v_holders FROM public.market_positions WHERE market_id = v_market.id AND shares > 0.000001;

  IF v_uid IS NOT NULL THEN
    SELECT COALESCE(shares, 0), COALESCE(avg_entry_kz, 0)
      INTO v_pos_shares, v_pos_avg
    FROM public.market_positions
    WHERE market_id = v_market.id AND user_id = v_uid;
  END IF;

  SELECT COALESCE(entry_hash, 'GENESIS') INTO v_head_hash
  FROM public.market_trades
  WHERE market_id = v_market.id AND seq_no IS NOT NULL
  ORDER BY seq_no DESC
  LIMIT 1;

  SELECT COALESCE(jsonb_agg(t_row ORDER BY (t_row->>'seq_no')::bigint ASC), '[]'::jsonb)
    INTO v_trades
  FROM (
    SELECT jsonb_build_object(
      'id', t.id,
      'seq_no', t.seq_no,
      'side', t.side,
      'shares', t.shares,
      'kz_amount', t.kz_amount,
      'fee_kz', t.fee_kz,
      'creator_fee_kz', t.creator_fee_kz,
      'protocol_fee_kz', t.protocol_fee_kz,
      'spot_after_kz', t.spot_after_kz,
      'entry_hash', t.entry_hash,
      'created_at', t.created_at
    ) AS t_row
    FROM public.market_trades t
    WHERE t.market_id = v_market.id
    ORDER BY t.created_at DESC
    LIMIT 30
  ) sub;

  RETURN jsonb_build_object(
    'post_id', p_post_id,
    'market_id', v_market.id,
    'exists', true,
    'ticker', v_market.ticker,
    'spot_kz', ROUND(v_spot, 4),
    'floor_kz', v_market.price_floor_kz,
    'shares_supply', ROUND(v_market.shares_supply, 4),
    'reserve_kz', ROUND(v_market.reserve_kz, 4),
    'volume_kz', ROUND(v_market.volume_kz, 2),
    'creator_royalties_kz', ROUND(COALESCE(v_market.creator_royalties_kz, 0), 4),
    'protocol_fees_kz', ROUND(COALESCE(v_market.protocol_fees_kz, 0), 4),
    'fees_paid_kz', ROUND(COALESCE(v_market.fees_paid_kz, 0), 4),
    'heat_score', v_market.heat_score,
    'holders_count', v_holders,
    'owned_shares', ROUND(COALESCE(v_pos_shares, 0), 4),
    'avg_entry_kz', ROUND(COALESCE(v_pos_avg, 0), 4),
    'change_24h_pct', CASE WHEN v_market.shares_supply > 0 THEN ROUND(((v_spot - 1.00) / 1.00) * 100, 1) ELSE 0 END,
    'head_hash', COALESCE(v_head_hash, 'GENESIS'),
    'trades', v_trades
  );
END;
$function$;

GRANT EXECUTE ON FUNCTION public.fetch_post_market(uuid) TO anon, authenticated, service_role;

CREATE OR REPLACE FUNCTION public.get_post_market_activity(p_post_id uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_market public.post_markets%rowtype;
  v_author_id uuid;
  v_holders jsonb := '[]'::jsonb;
  v_trades jsonb := '[]'::jsonb;
  v_history jsonb := '[]'::jsonb;
  v_top_pct numeric := 0;
  v_supply numeric := 0;
  v_holders_count integer := 0;
BEGIN
  IF p_post_id IS NULL THEN
    RETURN jsonb_build_object(
      'has_market', false,
      'shares_supply', 0,
      'volume_kz', 0,
      'creator_royalties_kz', 0,
      'protocol_fees_kz', 0,
      'holders_count', 0,
      'heat_score', 0,
      'price_floor_kz', 0.10,
      'top_holders_pct', 0,
      'holders', '[]'::jsonb,
      'recent_trades', '[]'::jsonb,
      'price_history', '[]'::jsonb
    );
  END IF;

  SELECT author_id INTO v_author_id FROM public.posts WHERE id = p_post_id;
  SELECT * INTO v_market FROM public.post_markets WHERE post_id = p_post_id LIMIT 1;

  IF NOT FOUND THEN
    RETURN jsonb_build_object(
      'has_market', false,
      'shares_supply', 0,
      'volume_kz', 0,
      'creator_royalties_kz', 0,
      'protocol_fees_kz', 0,
      'holders_count', 0,
      'heat_score', 0,
      'price_floor_kz', 0.10,
      'top_holders_pct', 0,
      'holders', '[]'::jsonb,
      'recent_trades', '[]'::jsonb,
      'price_history', '[]'::jsonb
    );
  END IF;

  v_supply := coalesce(v_market.shares_supply, 0);

  SELECT count(*)::integer INTO v_holders_count
  FROM public.market_positions mp
  WHERE mp.market_id = v_market.id AND mp.shares > 0;

  IF v_supply > 0 AND v_holders_count > 0 THEN
    SELECT coalesce(jsonb_agg(row_json), '[]'::jsonb), coalesce(round(sum(pct), 1), 0)
    INTO v_holders, v_top_pct
    FROM (
      SELECT
        jsonb_build_object(
          'user_id', mp.user_id,
          'name', coalesce(nullif(btrim(pr.display_name), ''), pr.handle, 'User'),
          'handle', coalesce(pr.handle, 'user'),
          'avatar_url', pr.avatar_url,
          'account_tier', coalesce(pr.account_tier, 'free'),
          'avatar_shape', coalesce(pr.avatar_shape, 'circle'),
          'affiliated_org', pr.affiliated_org,
          'affiliated_org_avatar_url', pr.affiliated_org_avatar_url,
          'shares', round(mp.shares, 4),
          'pct', round(least(100, (mp.shares / v_supply) * 100), 1),
          'is_creator', (v_author_id IS NOT NULL AND mp.user_id = v_author_id),
          'is_you', (v_uid IS NOT NULL AND mp.user_id = v_uid)
        ) AS row_json,
        least(100, (mp.shares / v_supply) * 100) AS pct
      FROM public.market_positions mp
      JOIN public.profiles pr ON pr.id = mp.user_id
      WHERE mp.market_id = v_market.id AND mp.shares > 0
      ORDER BY mp.shares DESC
      LIMIT 5
    ) t;
  END IF;

  SELECT coalesce(jsonb_agg(row_json), '[]'::jsonb)
  INTO v_trades
  FROM (
    SELECT jsonb_build_object(
      'id', mt.id,
      'trader_name', coalesce(nullif(btrim(pr.display_name), ''), pr.handle, 'User'),
      'trader_handle', coalesce(pr.handle, 'user'),
      'trader_avatar_url', pr.avatar_url,
      'trader_tier', coalesce(pr.account_tier, 'free'),
      'trader_shape', coalesce(pr.avatar_shape, 'circle'),
      'side', mt.side,
      'shares', round(mt.shares, 4),
      'kz_amount', round(mt.kz_amount, 2),
      'creator_fee_kz', round(coalesce(mt.creator_fee_kz, 0), 4),
      'protocol_fee_kz', round(coalesce(mt.protocol_fee_kz, 0), 4),
      'spot_after_kz', round(mt.spot_after_kz, 4),
      'created_at', mt.created_at
    ) AS row_json
    FROM public.market_trades mt
    JOIN public.profiles pr ON pr.id = mt.user_id
    WHERE mt.market_id = v_market.id
    ORDER BY mt.created_at DESC
    LIMIT 25
  ) tr;

  SELECT coalesce(jsonb_agg(jsonb_build_object('t', mt.created_at, 'p', round(mt.spot_after_kz, 4)) ORDER BY mt.created_at ASC), '[]'::jsonb)
  INTO v_history
  FROM (
    SELECT created_at, spot_after_kz
    FROM public.market_trades
    WHERE market_id = v_market.id
    ORDER BY created_at DESC
    LIMIT 80
  ) mt;

  RETURN jsonb_build_object(
    'has_market', true,
    'market_id', v_market.id,
    'ticker', v_market.ticker,
    'shares_supply', v_supply,
    'volume_kz', coalesce(v_market.volume_kz, 0),
    'creator_royalties_kz', round(coalesce(v_market.creator_royalties_kz, 0), 4),
    'protocol_fees_kz', round(coalesce(v_market.protocol_fees_kz, 0), 4),
    'fees_paid_kz', round(coalesce(v_market.fees_paid_kz, 0), 4),
    'holders_count', v_holders_count,
    'heat_score', coalesce(v_market.heat_score, 0),
    'price_floor_kz', coalesce(v_market.price_floor_kz, 0.10),
    'top_holders_pct', v_top_pct,
    'holders', v_holders,
    'recent_trades', v_trades,
    'price_history', v_history
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.get_post_market_activity(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_post_market_activity(uuid) TO authenticated, service_role;

-- Backfill existing post_markets tickers that accidentally used a buyer's handle instead of the author's handle
UPDATE public.post_markets pm
SET ticker = CASE
  WHEN length(upper(left(regexp_replace(COALESCE(pr.handle, 'KRUZ'), '[^a-zA-Z0-9]', '', 'g'), 5))) >= 2
    THEN upper(left(regexp_replace(COALESCE(pr.handle, 'KRUZ'), '[^a-zA-Z0-9]', '', 'g'), 5))
  ELSE 'KRUZ'
END
FROM public.posts p
JOIN public.profiles pr ON pr.id = p.author_id
WHERE pm.post_id = p.id
  AND pm.ticker IS DISTINCT FROM CASE
    WHEN length(upper(left(regexp_replace(COALESCE(pr.handle, 'KRUZ'), '[^a-zA-Z0-9]', '', 'g'), 5))) >= 2
      THEN upper(left(regexp_replace(COALESCE(pr.handle, 'KRUZ'), '[^a-zA-Z0-9]', '', 'g'), 5))
    ELSE 'KRUZ'
  END;
