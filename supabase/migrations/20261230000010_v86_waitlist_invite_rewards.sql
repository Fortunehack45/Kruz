-- ============================================================================
-- v86: Waitlist Unlimited Invites -> 1 Month Free Kruz Premium at 10 Signups
--      (NO cash / NO wallet rewards · Unlimited invites · Launch-only grant)
-- ============================================================================
-- Rules enforced strictly in PostgreSQL:
--   - Users can invite as many friends as possible (NO max invite cap).
--   - NO money / NO Cash Wallet payouts involved anywhere.
--   - Tracked pre-launch as invites_reserved; ZERO rewards granted before launch.
--   - At public launch, when 10 invited friends create their Kruz accounts
--     (status = 'claimed'), the inviter unlocks 1 month (30 days) free Kruz
--     Premium ('premium') — strictly ONCE per reservation (idempotent).
--   - Preserves higher tiers (premium_pro, gov_school, org_*).
--   - Drops redundant idx_waitlist_referral_code_upper index.

-- 1. Drop redundant upper() index spotted in duplicate audit
DROP INDEX IF EXISTS public.idx_waitlist_referral_code_upper;

-- 2. Keep creator_earnings_ledger clean (NO referral_reward cash entries!)
ALTER TABLE public.creator_earnings_ledger
  DROP CONSTRAINT IF EXISTS creator_earnings_ledger_entry_type_check;

ALTER TABLE public.creator_earnings_ledger
  ADD CONSTRAINT creator_earnings_ledger_entry_type_check
  CHECK (
    entry_type = ANY (ARRAY[
      'content_reward'::text,
      'creator_tip'::text,
      'withdrawal_hold'::text,
      'withdrawal_refund'::text,
      'admin_adjustment'::text,
      'wallet_deposit'::text,
      'p2p_sent'::text,
      'p2p_received'::text,
      'tip_sent'::text,
      'subscription_sent'::text,
      'subscription_earned'::text,
      'premium_spent'::text
    ])
  );

-- 3. Drop old money/cap columns if present & keep clean unlimited invite columns
ALTER TABLE public.waitlist_reservations
  DROP CONSTRAINT IF EXISTS waitlist_reservations_rewarded_invites_check,
  DROP CONSTRAINT IF EXISTS waitlist_reservations_pending_reward_check,
  DROP CONSTRAINT IF EXISTS waitlist_reservations_credited_reward_check;

ALTER TABLE public.waitlist_reservations
  DROP COLUMN IF EXISTS rewarded_invites_count,
  DROP COLUMN IF EXISTS pending_reward_kobo,
  DROP COLUMN IF EXISTS credited_reward_kobo,
  DROP COLUMN IF EXISTS referral_reward_credited,
  DROP COLUMN IF EXISTS referral_reward_credited_at;

ALTER TABLE public.waitlist_reservations
  ADD COLUMN IF NOT EXISTS qualified_invites_count integer NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS free_premium_granted boolean NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS free_premium_granted_at timestamptz NULL,
  ADD COLUMN IF NOT EXISTS invite_counted boolean NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS invite_counted_at timestamptz NULL;

ALTER TABLE public.waitlist_reservations
  DROP CONSTRAINT IF EXISTS waitlist_reservations_qualified_invites_check;
ALTER TABLE public.waitlist_reservations
  ADD CONSTRAINT waitlist_reservations_qualified_invites_check
  CHECK (qualified_invites_count >= 0);

CREATE INDEX IF NOT EXISTS idx_waitlist_referred_by_upper
  ON public.waitlist_reservations (upper(referred_by))
  WHERE referred_by IS NOT NULL;

-- Drop unused money helper functions if previously applied
DROP FUNCTION IF EXISTS private.flush_waitlist_owner_rewards(uuid, uuid);
DROP FUNCTION IF EXISTS private.credit_waitlist_referrer_for_claim(uuid, text, text, text, text);

-- 4. Private helper: build consistent non-PII invite summary JSON (NO money fields)
CREATE OR REPLACE FUNCTION private.build_waitlist_invite_summary(p_referral_code text)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_code text := upper(btrim(coalesce(p_referral_code, '')));
  v_owner record;
  v_reserved_count integer := 0;
  v_joined_count integer := 0;
  v_qualified integer := 0;
  v_premium_granted boolean := false;
BEGIN
  IF v_code = '' THEN
    RETURN jsonb_build_object(
      'premium_goal', 10,
      'free_premium_days', 30,
      'invites_reserved', 0,
      'invites_joined', 0,
      'remaining_for_premium', 10,
      'free_premium_unlocked', false,
      'free_premium_granted', false
    );
  END IF;

  SELECT qualified_invites_count, free_premium_granted
    INTO v_owner
    FROM public.waitlist_reservations
   WHERE referral_code = v_code
   LIMIT 1;

  IF FOUND THEN
    v_qualified := greatest(coalesce(v_owner.qualified_invites_count, 0), 0);
    v_premium_granted := coalesce(v_owner.free_premium_granted, false);
  END IF;

  SELECT
    count(*) FILTER (WHERE status IN ('reserved', 'claimed'))::int,
    count(*) FILTER (WHERE status = 'claimed')::int
    INTO v_reserved_count, v_joined_count
    FROM public.waitlist_reservations
   WHERE upper(referred_by) = v_code
     AND status IN ('reserved', 'claimed');

  v_qualified := greatest(v_qualified, coalesce(v_joined_count, 0));

  RETURN jsonb_build_object(
    'premium_goal', 10,
    'free_premium_days', 30,
    'invites_reserved', coalesce(v_reserved_count, 0),
    'invites_joined', v_qualified,
    'remaining_for_premium', greatest(0, 10 - v_qualified),
    'free_premium_unlocked', (v_qualified >= 10),
    'free_premium_granted', v_premium_granted
  );
END;
$function$;

-- 5. Private helper: grant 1 month (30 days) free Kruz Premium ('premium') ONCE
--    Strictly requires qualified_invites_count >= 10 and free_premium_granted = false.
--    Preserves higher tiers (premium_pro, gov_school, org_*).
CREATE OR REPLACE FUNCTION private.grant_waitlist_free_premium(
  p_user_id uuid,
  p_waitlist_id uuid
)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_cur_tier text;
  v_ref text;
  v_row record;
  v_is_higher boolean;
BEGIN
  IF p_user_id IS NULL OR p_waitlist_id IS NULL THEN
    RETURN false;
  END IF;

  SELECT qualified_invites_count, free_premium_granted
    INTO v_row
    FROM public.waitlist_reservations
   WHERE id = p_waitlist_id
   FOR UPDATE;

  IF NOT FOUND OR coalesce(v_row.qualified_invites_count, 0) < 10 OR coalesce(v_row.free_premium_granted, false) THEN
    RETURN false;
  END IF;

  SELECT account_tier INTO v_cur_tier
    FROM public.profiles
   WHERE id = p_user_id
   FOR UPDATE;

  IF NOT FOUND THEN
    RETURN false;
  END IF;

  v_is_higher := coalesce(v_cur_tier, 'free') IN (
    'premium_pro', 'gov_school', 'org_starter', 'org_growth', 'org_scale', 'org_custom'
  );
  v_ref := 'waitlist_premium:' || p_waitlist_id::text;

  IF NOT v_is_higher THEN
    PERFORM set_config('app.kruz_trusted_profile_write', '1', true);
    UPDATE public.profiles
       SET account_tier = 'premium',
           avatar_shape = 'circle',
           verified_since = coalesce(verified_since, now())
     WHERE id = p_user_id;
    PERFORM set_config('app.kruz_trusted_profile_write', '0', true);

    INSERT INTO public.subscriptions (
      user_id, tier, status, started_at, expires_at, provider, provider_reference, billing_cycle, amount_kobo, auto_renew
    )
    VALUES (
      p_user_id, 'premium', 'active', now(), now() + interval '30 days', 'kruz_referral', v_ref, 'monthly', 0, false
    )
    ON CONFLICT (user_id) DO UPDATE SET
      tier = 'premium',
      status = 'active',
      started_at = coalesce(public.subscriptions.started_at, now()),
      expires_at = greatest(coalesce(public.subscriptions.expires_at, now()), now()) + interval '30 days',
      provider = 'kruz_referral',
      provider_reference = EXCLUDED.provider_reference,
      auto_renew = false;
  END IF;

  UPDATE public.waitlist_reservations
     SET free_premium_granted = true,
         free_premium_granted_at = now(),
         updated_at = now()
   WHERE id = p_waitlist_id;

  PERFORM private.enqueue_kruz_notification(
    p_user_id,
    NULL,
    'subscribe',
    '1 month free Kruz Premium unlocked!',
    '10 friends you invited joined Kruz — enjoy 30 days of Kruz Premium free.',
    'wallet',
    NULL,
    'kruz_account',
    jsonb_build_object(
      'tx_type', 'waitlist_referral_premium',
      'plan_id', 'premium',
      'days', 30,
      'waitlist_id', p_waitlist_id,
      'actor_name', 'Kruz'
    )
  );

  RETURN true;
END;
$function$;

-- 6. Private helper: count an invitee signup toward inviter (unlimited!) & unlock Premium at 10
CREATE OR REPLACE FUNCTION private.record_waitlist_invite_claim(
  p_invitee_id uuid,
  p_invitee_email text,
  p_invitee_phone text,
  p_referred_by text
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_ref_code text := upper(btrim(coalesce(p_referred_by, '')));
  v_inviter public.waitlist_reservations%ROWTYPE;
  v_next_count integer := 0;
BEGIN
  IF v_ref_code = '' OR p_invitee_id IS NULL THEN
    RETURN;
  END IF;

  PERFORM 1 FROM public.waitlist_reservations
   WHERE id = p_invitee_id AND invite_counted = false
   FOR UPDATE;
  IF NOT FOUND THEN
    RETURN;
  END IF;

  SELECT * INTO v_inviter
    FROM public.waitlist_reservations
   WHERE referral_code = v_ref_code
     AND status IN ('reserved', 'claimed')
   FOR UPDATE;

  IF NOT FOUND THEN
    RETURN;
  END IF;

  -- Block self-referral
  IF v_inviter.id = p_invitee_id
     OR lower(v_inviter.email) = lower(coalesce(p_invitee_email, ''))
     OR v_inviter.phone_e164 = coalesce(p_invitee_phone, '') THEN
    RETURN;
  END IF;

  UPDATE public.waitlist_reservations
     SET invite_counted = true,
         invite_counted_at = now(),
         updated_at = now()
   WHERE id = p_invitee_id;

  v_next_count := coalesce(v_inviter.qualified_invites_count, 0) + 1;

  UPDATE public.waitlist_reservations
     SET qualified_invites_count = v_next_count,
         updated_at = now()
   WHERE id = v_inviter.id;

  -- Grant 1 month free Kruz Premium ONCE if inviter already has an app account and hit >= 10
  IF v_inviter.claimed_by_user_id IS NOT NULL
     AND v_next_count >= 10
     AND NOT coalesce(v_inviter.free_premium_granted, false) THEN
    PERFORM private.grant_waitlist_free_premium(v_inviter.claimed_by_user_id, v_inviter.id);
  END IF;
END;
$function$;

-- 7. Update reserve_waitlist_username (no money, validates referral code, returns invite_summary)
CREATE OR REPLACE FUNCTION public.reserve_waitlist_username(
  p_handle text,
  p_email text,
  p_phone_e164 text,
  p_full_name text DEFAULT ''::text,
  p_campus text DEFAULT 'ALL'::text,
  p_referred_by text DEFAULT NULL::text,
  p_pass_finish text DEFAULT 'flame'::text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_clean text := lower(regexp_replace(trim(leading '@' FROM coalesce(p_handle, '')), '[^a-zA-Z0-9_]', '', 'g'));
  v_email text := lower(btrim(coalesce(p_email, '')));
  v_phone text := btrim(coalesce(p_phone_e164, ''));
  v_name text := left(btrim(coalesce(p_full_name, '')), 60);
  v_campus text := coalesce(nullif(upper(btrim(coalesce(p_campus, 'ALL'))), ''), 'ALL');
  v_ref_by text := nullif(upper(btrim(coalesce(p_referred_by, ''))), '');
  v_finish text := lower(btrim(coalesce(p_pass_finish, 'flame')));
  v_sys_reserved text[] := ARRAY[
    'admin', 'administrator', 'root', 'support', 'help', 'system', 'official',
    'security', 'staff', 'mod', 'moderator', 'api', 'www', 'login', 'signup',
    'settings', 'explore', 'search', 'notifications', 'messages', 'null',
    'undefined', 'kruzapp', 'kruzsocial', 'waitlist', 'blog', 'download'
  ];
  v_pub record;
  v_existing record;
  v_ref_owner record;
  v_ref_code text;
  v_row public.waitlist_reservations%ROWTYPE;
  v_total_reserved bigint := 0;
  v_attempt int := 0;
BEGIN
  IF v_finish NOT IN ('flame', 'obsidian', 'chalk') THEN
    v_finish := 'flame';
  END IF;

  IF length(v_clean) < 4 OR length(v_clean) > 15 OR v_clean !~ '^[a-z0-9_]{4,15}$' THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'invalid', 'error', 'Username must be 4–15 characters using letters, numbers, or underscores.');
  END IF;

  IF v_clean = ANY(v_sys_reserved) OR private.is_official_kruz_pattern(v_clean) THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'reserved', 'error', 'This username is reserved by Kruz. Please choose another.');
  END IF;

  IF v_email = '' OR v_email !~* '^[^\s@]+@[^\s@]+\.[^\s@]{2,}$' THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'invalid_email', 'error', 'Please enter a valid email address.');
  END IF;

  IF v_phone !~ '^\+[1-9][0-9]{6,14}$' THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'invalid_phone', 'error', 'Please enter a valid phone number with country code.');
  END IF;

  IF EXISTS (SELECT 1 FROM public.profiles WHERE lower(handle) = v_clean) THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'taken', 'error', '@' || v_clean || ' has already been used. Please choose another username.');
  END IF;

  SELECT handle, category, status, assigned_email, assigned_phone_e164
    INTO v_pub FROM public.reserved_usernames WHERE lower(handle) = v_clean LIMIT 1;
  IF FOUND AND v_pub.status = 'active' THEN
    IF NOT (
      v_pub.assigned_email IS NOT NULL AND v_email = lower(btrim(v_pub.assigned_email))
      AND (v_pub.assigned_phone_e164 IS NULL OR btrim(v_pub.assigned_phone_e164) = '' OR v_phone = btrim(v_pub.assigned_phone_e164))
    ) THEN
      RETURN jsonb_build_object('ok', false, 'reason', 'public_figure_reserved', 'error', '@' || v_clean || ' is reserved for a notable public figure or brand. If this is you, contact verification to claim it.');
    END IF;
  END IF;

  SELECT id, handle, status, position, referral_code
    INTO v_existing FROM public.waitlist_reservations
   WHERE lower(email) = v_email AND status IN ('reserved', 'claimed') LIMIT 1;
  IF FOUND THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'email_exists', 'existing_handle', v_existing.handle, 'existing_status', v_existing.status, 'error', 'This email address has already reserved a username on the waitlist.');
  END IF;

  SELECT id, handle, status INTO v_existing FROM public.waitlist_reservations
   WHERE phone_e164 = v_phone AND status IN ('reserved', 'claimed') LIMIT 1;
  IF FOUND THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'phone_exists', 'error', 'This phone number has already reserved a username on the waitlist.');
  END IF;

  IF EXISTS (SELECT 1 FROM public.waitlist_reservations WHERE lower(handle) = v_clean AND status IN ('reserved', 'claimed')) THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'waitlist_reserved', 'error', '@' || v_clean || ' has already been reserved on the waitlist. Please choose another username.');
  END IF;

  IF v_ref_by IS NOT NULL THEN
    SELECT id, email, phone_e164
      INTO v_ref_owner
      FROM public.waitlist_reservations
     WHERE referral_code = v_ref_by
       AND status IN ('reserved', 'claimed')
     LIMIT 1;
    IF NOT FOUND
       OR lower(v_ref_owner.email) = v_email
       OR v_ref_owner.phone_e164 = v_phone THEN
      v_ref_by := NULL;
    END IF;
  END IF;

  LOOP
    v_attempt := v_attempt + 1;
    v_ref_code := 'KRUZ-' || upper(substr(md5(gen_random_uuid()::text), 1, 6));
    BEGIN
      INSERT INTO public.waitlist_reservations (
        handle, email, phone_e164, full_name, campus, referral_code, referred_by, pass_finish, status, source
      )
      VALUES (
        v_clean, v_email, v_phone, v_name, v_campus, v_ref_code, v_ref_by, v_finish, 'reserved', 'website'
      )
      RETURNING * INTO v_row;
      EXIT;
    EXCEPTION WHEN unique_violation THEN
      IF v_attempt < 3 AND NOT EXISTS (
        SELECT 1 FROM public.waitlist_reservations
         WHERE status IN ('reserved', 'claimed') AND (lower(handle) = v_clean OR lower(email) = v_email OR phone_e164 = v_phone)
      ) THEN CONTINUE; END IF;
      IF EXISTS (SELECT 1 FROM public.waitlist_reservations WHERE lower(handle) = v_clean AND status IN ('reserved', 'claimed')) THEN
        RETURN jsonb_build_object('ok', false, 'reason', 'waitlist_reserved', 'error', '@' || v_clean || ' was just reserved by someone else. Please choose another.');
      ELSIF EXISTS (SELECT 1 FROM public.waitlist_reservations WHERE lower(email) = v_email AND status IN ('reserved', 'claimed')) THEN
        RETURN jsonb_build_object('ok', false, 'reason', 'email_exists', 'error', 'This email address has already reserved a username on the waitlist.');
      ELSE
        RETURN jsonb_build_object('ok', false, 'reason', 'phone_exists', 'error', 'This phone number has already reserved a username on the waitlist.');
      END IF;
    END;
  END LOOP;

  SELECT count(*) INTO v_total_reserved FROM public.waitlist_reservations WHERE status = 'reserved';

  RETURN jsonb_build_object(
    'ok', true,
    'id', v_row.id,
    'position', v_row.position,
    'handle', v_row.handle,
    'campus', v_row.campus,
    'full_name', v_row.full_name,
    'referral_code', v_row.referral_code,
    'referred_by', v_row.referred_by,
    'pass_finish', v_row.pass_finish,
    'status', v_row.status,
    'created_at', v_row.created_at,
    'total_reserved', v_total_reserved,
    'invite_summary', private.build_waitlist_invite_summary(v_row.referral_code)
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.reserve_waitlist_username(text, text, text, text, text, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.reserve_waitlist_username(text, text, text, text, text, text, text) TO anon, authenticated;

-- 8. Update admin_list_waitlist (clean invite metrics, no money columns)
CREATE OR REPLACE FUNCTION public.admin_list_waitlist(
  p_status text DEFAULT NULL::text,
  p_query text DEFAULT ''::text,
  p_limit integer DEFAULT 100
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_q text := lower(btrim(coalesce(p_query, '')));
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  RETURN coalesce((
    SELECT jsonb_agg(row_to_json(w)::jsonb ORDER BY w.position DESC)
    FROM (
      SELECT id, position, handle, email, phone_e164, full_name, campus,
             referral_code, referred_by, pass_finish, status,
             qualified_invites_count, free_premium_granted, free_premium_granted_at,
             claimed_by_user_id, claimed_at, source, created_at, updated_at
      FROM public.waitlist_reservations
      WHERE (p_status IS NULL OR p_status = '' OR p_status = 'all' OR status = p_status)
        AND (
          v_q = ''
          OR lower(handle) LIKE '%' || v_q || '%'
          OR lower(email) LIKE '%' || v_q || '%'
          OR lower(phone_e164) LIKE '%' || v_q || '%'
          OR lower(referral_code) LIKE '%' || v_q || '%'
          OR lower(coalesce(referred_by, '')) LIKE '%' || v_q || '%'
          OR lower(full_name) LIKE '%' || v_q || '%'
        )
      ORDER BY position DESC
      LIMIT least(greatest(coalesce(p_limit, 100), 1), 500)
    ) w
  ), '[]'::jsonb);
END;
$function$;

-- 9. Update AFTER trigger on public.profiles (launch-only 1 mo free Premium at >= 10 invites)
CREATE OR REPLACE FUNCTION private.trg_profiles_settle_waitlist_rewards()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_res public.waitlist_reservations%ROWTYPE;
BEGIN
  IF TG_OP = 'UPDATE' AND lower(coalesce(OLD.handle, '')) = lower(coalesce(NEW.handle, '')) THEN
    RETURN NEW;
  END IF;

  SELECT * INTO v_res
    FROM public.waitlist_reservations
   WHERE claimed_by_user_id = NEW.id
     AND status = 'claimed'
   ORDER BY claimed_at DESC NULLS LAST, created_at DESC
   LIMIT 1;

  IF NOT FOUND THEN
    RETURN NEW;
  END IF;

  -- If this user already reached 10+ qualified invites before creating their account,
  -- grant their 1 month free Kruz Premium once right as they join at launch.
  IF coalesce(v_res.qualified_invites_count, 0) >= 10 AND NOT coalesce(v_res.free_premium_granted, false) THEN
    PERFORM private.grant_waitlist_free_premium(NEW.id, v_res.id);
  END IF;

  -- Count this signup toward the friend who invited them (unlimited invites!)
  IF v_res.referred_by IS NOT NULL THEN
    PERFORM private.record_waitlist_invite_claim(
      v_res.id,
      v_res.email,
      v_res.phone_e164,
      v_res.referred_by
    );
  END IF;

  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_profiles_settle_waitlist_rewards ON public.profiles;
CREATE TRIGGER trg_profiles_settle_waitlist_rewards
  AFTER INSERT OR UPDATE OF handle ON public.profiles
  FOR EACH ROW
  EXECUTE FUNCTION private.trg_profiles_settle_waitlist_rewards();

-- 10. lookup_waitlist_reservation, get_waitlist_invite_progress, get_my_referral_summary, resolve_waitlist_pass
CREATE OR REPLACE FUNCTION public.lookup_waitlist_reservation(
  p_email text,
  p_phone_e164 text
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_email text := lower(btrim(coalesce(p_email, '')));
  v_phone text := btrim(coalesce(p_phone_e164, ''));
  v_row record;
BEGIN
  IF v_email = '' OR v_phone = '' THEN
    RETURN jsonb_build_object('ok', true, 'found', false, 'error', 'Enter both your email and phone number.');
  END IF;

  SELECT handle, position, status, referral_code, campus, full_name, pass_finish, created_at, claimed_at
    INTO v_row
    FROM public.waitlist_reservations
   WHERE lower(email) = v_email
     AND phone_e164 = v_phone
   ORDER BY created_at DESC
   LIMIT 1;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', true, 'found', false);
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'found', true,
    'handle', v_row.handle,
    'position', v_row.position,
    'status', v_row.status,
    'referral_code', v_row.referral_code,
    'campus', v_row.campus,
    'full_name', v_row.full_name,
    'pass_finish', CASE WHEN v_row.pass_finish IN ('flame', 'obsidian', 'chalk') THEN v_row.pass_finish ELSE 'flame' END,
    'created_at', v_row.created_at,
    'claimed_at', v_row.claimed_at,
    'invite_summary', private.build_waitlist_invite_summary(v_row.referral_code)
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.lookup_waitlist_reservation(text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.lookup_waitlist_reservation(text, text) TO anon, authenticated;

CREATE OR REPLACE FUNCTION public.get_waitlist_invite_progress(p_code text)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_code text := upper(btrim(coalesce(p_code, '')));
  v_row record;
BEGIN
  IF v_code = '' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Missing referral code.');
  END IF;

  SELECT handle, referral_code, status, position
    INTO v_row
    FROM public.waitlist_reservations
   WHERE referral_code = v_code
     AND status IN ('reserved', 'claimed')
   LIMIT 1;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Invite code not found.');
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'handle', v_row.handle,
    'referral_code', v_row.referral_code,
    'position', v_row.position,
    'status', v_row.status,
    'invite_summary', private.build_waitlist_invite_summary(v_row.referral_code)
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.get_waitlist_invite_progress(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.get_waitlist_invite_progress(text) TO anon, authenticated;

CREATE OR REPLACE FUNCTION public.get_my_referral_summary()
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_row record;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Authentication required.');
  END IF;

  SELECT handle, referral_code, position, status
    INTO v_row
    FROM public.waitlist_reservations
   WHERE claimed_by_user_id = v_uid
   ORDER BY claimed_at DESC NULLS LAST, created_at DESC
   LIMIT 1;

  IF NOT FOUND THEN
    RETURN jsonb_build_object(
      'ok', true,
      'has_reservation', false,
      'invite_summary', private.build_waitlist_invite_summary('')
    );
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'has_reservation', true,
    'handle', v_row.handle,
    'referral_code', v_row.referral_code,
    'position', v_row.position,
    'status', v_row.status,
    'invite_summary', private.build_waitlist_invite_summary(v_row.referral_code)
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.get_my_referral_summary() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_my_referral_summary() TO authenticated;

CREATE OR REPLACE FUNCTION public.resolve_waitlist_pass(p_code text)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_raw text := btrim(coalesce(p_code, ''));
  v_clean text := regexp_replace(v_raw, '^@+', '');
  v_upper text := upper(v_clean);
  v_row record;
BEGIN
  IF v_clean = '' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Reserve Pass not found');
  END IF;

  IF v_upper ~ '^KRUZ-[0-9A-F]{6,}$' THEN
    SELECT handle, position, status, referral_code, pass_finish, created_at
      INTO v_row
      FROM public.waitlist_reservations
     WHERE referral_code = v_upper
       AND status IN ('reserved', 'claimed')
     LIMIT 1;
  ELSE
    SELECT handle, position, status, referral_code, pass_finish, created_at
      INTO v_row
      FROM public.waitlist_reservations
     WHERE lower(handle) = lower(v_clean)
       AND status IN ('reserved', 'claimed')
     LIMIT 1;
  END IF;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Reserve Pass not found');
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'pass', jsonb_build_object(
      'handle', v_row.handle,
      'position', v_row.position,
      'status', v_row.status,
      'referral_code', v_row.referral_code,
      'pass_finish', CASE WHEN v_row.pass_finish IN ('flame', 'obsidian', 'chalk') THEN v_row.pass_finish ELSE 'flame' END,
      'created_at', v_row.created_at,
      'invite_summary', private.build_waitlist_invite_summary(v_row.referral_code)
    )
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.resolve_waitlist_pass(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.resolve_waitlist_pass(text) TO anon, authenticated;
