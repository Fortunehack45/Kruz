-- Kruz v29: Admin Panel (strictly 3 allowlisted emails), Org/Gov Verification Requests,
-- Square Avatar Organization-Only Enforcement, Moderation, App Settings & Audit Log.

-- 1. Coerce any existing non-organization accounts to circle avatar frame.
UPDATE public.profiles
SET avatar_shape = 'circle'
WHERE account_tier NOT IN ('org_starter', 'org_growth', 'org_scale', 'org_custom')
  AND avatar_shape <> 'circle';

-- 2. Extend profiles with moderation & verification timestamp columns.
ALTER TABLE public.profiles
  ADD COLUMN IF NOT EXISTS is_banned boolean NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS ban_reason text NOT NULL DEFAULT '',
  ADD COLUMN IF NOT EXISTS verified_since timestamptz;

-- 3. Strict server-side admin check (reads auth.users directly — never user_metadata!).
CREATE OR REPLACE FUNCTION private.is_kruz_admin()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM auth.users u
    WHERE u.id = (SELECT auth.uid())
      AND lower(coalesce(u.email, '')) = ANY(ARRAY[
        'fortunedomination@gmail.com',
        'fortuneema7@gmail.com',
        'fortuneadebayo45@gmail.com'
      ])
  );
$$;

REVOKE ALL ON FUNCTION private.is_kruz_admin() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION private.is_kruz_admin() TO authenticated;

CREATE OR REPLACE FUNCTION private.current_admin_email()
RETURNS text
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT lower(u.email)
  FROM auth.users u
  WHERE u.id = (SELECT auth.uid())
  LIMIT 1;
$$;

REVOKE ALL ON FUNCTION private.current_admin_email() FROM PUBLIC;

-- 4. Update profile trigger: enforce org-only square avatar frame & protect privileged columns.
CREATE OR REPLACE FUNCTION private.handle_profile_update()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_is_admin boolean := private.is_kruz_admin();
  v_is_service boolean := coalesce(current_setting('request.jwt.claim.role', true), '') = 'service_role'
                          OR (SELECT auth.uid()) IS NULL;
BEGIN
  -- Always coerce square avatars strictly to organization tiers.
  IF NEW.account_tier NOT IN ('org_starter', 'org_growth', 'org_scale', 'org_custom') THEN
    NEW.avatar_shape := 'circle';
  END IF;

  IF TG_OP = 'INSERT' THEN
    IF NEW.handle IS NOT NULL THEN
      NEW.handle := lower(btrim(NEW.handle));
    END IF;
    NEW.updated_at := now();
    RETURN NEW;
  END IF;

  -- TG_OP = 'UPDATE': protect privileged columns from direct client REST manipulation.
  IF NOT v_is_admin AND NOT v_is_service THEN
    NEW.account_tier := OLD.account_tier;
    NEW.affiliated_org := OLD.affiliated_org;
    NEW.is_banned := OLD.is_banned;
    NEW.ban_reason := OLD.ban_reason;
    NEW.verified_since := OLD.verified_since;
    NEW.kz_balance := OLD.kz_balance;
    NEW.lifetime_earned_kz := OLD.lifetime_earned_kz;
  END IF;

  IF NEW.handle IS DISTINCT FROM OLD.handle THEN
    NEW.handle := lower(btrim(NEW.handle));
    IF NEW.handle !~ '^[a-z0-9_]{3,24}$' THEN
      RAISE EXCEPTION 'Handle must be 3 to 24 lowercase letters, numbers, or underscores';
    END IF;
    NEW.username_changes_count := coalesce(OLD.username_changes_count, 0) + 1;
  END IF;

  NEW.updated_at := now();
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_profiles_before_insert_org_frame ON public.profiles;
CREATE TRIGGER trg_profiles_before_insert_org_frame
  BEFORE INSERT ON public.profiles
  FOR EACH ROW EXECUTE FUNCTION private.handle_profile_update();

-- 5. Verification Requests (Organizations & Campus/SUG Government accounts).
CREATE TABLE IF NOT EXISTS public.verification_requests (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  requested_tier text NOT NULL CHECK (requested_tier IN ('gov_school', 'org_starter', 'org_growth', 'org_scale', 'org_custom')),
  org_name text NOT NULL CHECK (char_length(org_name) BETWEEN 2 AND 80),
  category text NOT NULL DEFAULT 'Organization',
  official_email text NOT NULL DEFAULT '',
  website_url text NOT NULL DEFAULT '',
  campus text NOT NULL DEFAULT 'ALL',
  proof_url text NOT NULL DEFAULT '',
  notes text NOT NULL DEFAULT '',
  billing_cycle text NOT NULL DEFAULT 'monthly' CHECK (billing_cycle IN ('monthly', 'annual', 'free')),
  status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'approved', 'rejected')),
  admin_note text NOT NULL DEFAULT '',
  reviewed_by uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  reviewed_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_verif_req_status ON public.verification_requests(status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_verif_req_user ON public.verification_requests(user_id, created_at DESC);

ALTER TABLE public.verification_requests ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS verif_req_select_own_or_admin ON public.verification_requests;
CREATE POLICY verif_req_select_own_or_admin ON public.verification_requests
  FOR SELECT TO authenticated
  USING ((SELECT auth.uid()) = user_id OR private.is_kruz_admin());
DROP POLICY IF EXISTS verif_req_insert_own ON public.verification_requests;
CREATE POLICY verif_req_insert_own ON public.verification_requests
  FOR INSERT TO authenticated
  WITH CHECK ((SELECT auth.uid()) = user_id AND status = 'pending');

-- 6. App Settings singleton (live operational toggles & broadcast banner).
CREATE TABLE IF NOT EXISTS public.app_settings (
  id int PRIMARY KEY CHECK (id = 1),
  maintenance_mode boolean NOT NULL DEFAULT false,
  signups_enabled boolean NOT NULL DEFAULT true,
  post_market_enabled boolean NOT NULL DEFAULT true,
  vibematch_enabled boolean NOT NULL DEFAULT true,
  announcement_banner text NOT NULL DEFAULT '',
  updated_by uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  updated_at timestamptz NOT NULL DEFAULT now()
);

INSERT INTO public.app_settings (id) VALUES (1) ON CONFLICT (id) DO NOTHING;

ALTER TABLE public.app_settings ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS app_settings_read_all ON public.app_settings;
CREATE POLICY app_settings_read_all ON public.app_settings
  FOR SELECT TO anon, authenticated
  USING (true);
DROP POLICY IF EXISTS app_settings_admin_update ON public.app_settings;
CREATE POLICY app_settings_admin_update ON public.app_settings
  FOR UPDATE TO authenticated
  USING (private.is_kruz_admin())
  WITH CHECK (private.is_kruz_admin());

-- 7. Admin Audit Logs (immutable record of every admin action).
CREATE TABLE IF NOT EXISTS public.admin_audit_logs (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  admin_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  admin_email text NOT NULL,
  action text NOT NULL,
  target_type text NOT NULL,
  target_id text NOT NULL DEFAULT '',
  details jsonb NOT NULL DEFAULT '{}'::jsonb,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_admin_audit_created ON public.admin_audit_logs(created_at DESC);

ALTER TABLE public.admin_audit_logs ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS admin_audit_select ON public.admin_audit_logs;
CREATE POLICY admin_audit_select ON public.admin_audit_logs
  FOR SELECT TO authenticated
  USING (private.is_kruz_admin());

-- 8. User-facing RPCs.
CREATE OR REPLACE FUNCTION public.am_i_kruz_admin()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT private.is_kruz_admin();
$$;
REVOKE ALL ON FUNCTION public.am_i_kruz_admin() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.am_i_kruz_admin() TO authenticated;

CREATE OR REPLACE FUNCTION public.submit_verification_request(
  p_requested_tier text,
  p_org_name text,
  p_category text DEFAULT 'Organization',
  p_official_email text DEFAULT '',
  p_website_url text DEFAULT '',
  p_campus text DEFAULT 'ALL',
  p_proof_url text DEFAULT '',
  p_notes text DEFAULT '',
  p_billing_cycle text DEFAULT 'monthly'
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_row public.verification_requests%rowtype;
  v_cycle text := CASE WHEN p_requested_tier = 'gov_school' THEN 'free' ELSE coalesce(nullif(p_billing_cycle, ''), 'monthly') END;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF p_requested_tier NOT IN ('gov_school', 'org_starter', 'org_growth', 'org_scale', 'org_custom') THEN
    RAISE EXCEPTION 'Invalid verification tier';
  END IF;
  IF char_length(btrim(coalesce(p_org_name, ''))) < 2 THEN
    RAISE EXCEPTION 'Organization or body name is required';
  END IF;
  IF EXISTS (
    SELECT 1 FROM public.verification_requests
    WHERE user_id = v_uid AND status = 'pending'
  ) THEN
    RAISE EXCEPTION 'You already have a pending verification request under review';
  END IF;

  INSERT INTO public.verification_requests (
    user_id, requested_tier, org_name, category, official_email, website_url,
    campus, proof_url, notes, billing_cycle, status
  ) VALUES (
    v_uid,
    p_requested_tier,
    left(btrim(p_org_name), 80),
    left(coalesce(nullif(btrim(p_category), ''), CASE WHEN p_requested_tier = 'gov_school' THEN 'Campus & SUG' ELSE 'Organization' END), 40),
    left(coalesce(btrim(p_official_email), ''), 120),
    left(coalesce(btrim(p_website_url), ''), 200),
    left(coalesce(nullif(btrim(p_campus), ''), 'ALL'), 30),
    left(coalesce(btrim(p_proof_url), ''), 300),
    left(coalesce(btrim(p_notes), ''), 500),
    v_cycle,
    'pending'
  ) RETURNING * INTO v_row;

  RETURN to_jsonb(v_row);
END;
$$;
REVOKE ALL ON FUNCTION public.submit_verification_request(text, text, text, text, text, text, text, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.submit_verification_request(text, text, text, text, text, text, text, text, text) TO authenticated;

CREATE OR REPLACE FUNCTION public.my_verification_requests()
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT coalesce(jsonb_agg(to_jsonb(vr) ORDER BY vr.created_at DESC), '[]'::jsonb)
  FROM public.verification_requests vr
  WHERE vr.user_id = (SELECT auth.uid());
$$;
REVOKE ALL ON FUNCTION public.my_verification_requests() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.my_verification_requests() TO authenticated;

-- 9. Admin RPCs (ALL enforce private.is_kruz_admin() + write admin_audit_logs).
CREATE OR REPLACE FUNCTION public.admin_overview()
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  RETURN jsonb_build_object(
    'total_users', (SELECT count(*) FROM public.profiles),
    'verified_users', (SELECT count(*) FROM public.profiles WHERE account_tier <> 'free'),
    'org_accounts', (SELECT count(*) FROM public.profiles WHERE account_tier IN ('org_starter', 'org_growth', 'org_scale', 'org_custom')),
    'gov_accounts', (SELECT count(*) FROM public.profiles WHERE account_tier = 'gov_school'),
    'banned_users', (SELECT count(*) FROM public.profiles WHERE is_banned),
    'total_posts', (SELECT count(*) FROM public.posts WHERE kind = 'pulse'),
    'total_squad_threads', (SELECT count(*) FROM public.posts WHERE kind = 'squad'),
    'total_reels', (SELECT count(*) FROM public.posts WHERE kind = 'reel'),
    'total_communities', (SELECT count(*) FROM public.communities),
    'total_groups', (SELECT count(*) FROM public.conversations WHERE kind = 'group'),
    'pending_verifications', (SELECT count(*) FROM public.verification_requests WHERE status = 'pending'),
    'open_reports', (SELECT count(*) FROM public.user_reports WHERE status = 'open'),
    'total_kz_supply', coalesce((SELECT sum(kz_balance) FROM public.profiles), 0),
    'settings', (SELECT to_jsonb(s) FROM public.app_settings s WHERE s.id = 1)
  );
END;
$$;
REVOKE ALL ON FUNCTION public.admin_overview() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_overview() TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_list_verification_requests(p_status text DEFAULT NULL)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  RETURN coalesce((
    SELECT jsonb_agg(
      to_jsonb(vr) || jsonb_build_object(
        'user_handle', p.handle,
        'user_display_name', p.display_name,
        'user_avatar_url', p.avatar_url,
        'user_current_tier', p.account_tier
      )
      ORDER BY CASE WHEN vr.status = 'pending' THEN 0 ELSE 1 END, vr.created_at DESC
    )
    FROM public.verification_requests vr
    JOIN public.profiles p ON p.id = vr.user_id
    WHERE p_status IS NULL OR p_status = '' OR vr.status = p_status
  ), '[]'::jsonb);
END;
$$;
REVOKE ALL ON FUNCTION public.admin_list_verification_requests(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_list_verification_requests(text) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_review_verification_request(
  p_request_id uuid,
  p_decision text,
  p_admin_note text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin_uid uuid := (SELECT auth.uid());
  v_req public.verification_requests%rowtype;
  v_is_org boolean;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  IF p_decision NOT IN ('approved', 'rejected') THEN
    RAISE EXCEPTION 'Decision must be approved or rejected';
  END IF;
  SELECT * INTO v_req FROM public.verification_requests WHERE id = p_request_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'Verification request not found'; END IF;

  UPDATE public.verification_requests SET
    status = p_decision,
    admin_note = left(coalesce(p_admin_note, ''), 300),
    reviewed_by = v_admin_uid,
    reviewed_at = now()
  WHERE id = p_request_id
  RETURNING * INTO v_req;

  IF p_decision = 'approved' THEN
    v_is_org := v_req.requested_tier IN ('org_starter', 'org_growth', 'org_scale', 'org_custom');
    UPDATE public.profiles SET
      account_tier = v_req.requested_tier,
      avatar_shape = CASE WHEN v_is_org THEN 'square' ELSE 'circle' END,
      verified_since = coalesce(verified_since, now())
    WHERE id = v_req.user_id;

    INSERT INTO public.subscriptions (user_id, tier, status, started_at)
    VALUES (v_req.user_id, v_req.requested_tier, 'active', now());

    INSERT INTO public.notifications (user_id, actor_id, kind, title, body, target_tab)
    VALUES (
      v_req.user_id, v_admin_uid, 'system',
      CASE WHEN v_is_org THEN 'Organization verification approved' ELSE 'Campus & SUG verification approved' END,
      format('Your verification badge for %s is now active on Kruz.', v_req.org_name),
      'pulse'
    );
  ELSE
    INSERT INTO public.notifications (user_id, actor_id, kind, title, body, target_tab)
    VALUES (
      v_req.user_id, v_admin_uid, 'system',
      'Verification request update',
      coalesce(nullif(btrim(p_admin_note), ''), format('Your request for %s was not approved at this time.', v_req.org_name)),
      'pulse'
    );
  END IF;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    v_admin_uid, coalesce(private.current_admin_email(), ''),
    'verification_' || p_decision, 'verification_request', p_request_id::text,
    jsonb_build_object('user_id', v_req.user_id, 'tier', v_req.requested_tier, 'org_name', v_req.org_name, 'note', coalesce(p_admin_note, ''))
  );

  RETURN to_jsonb(v_req);
END;
$$;
REVOKE ALL ON FUNCTION public.admin_review_verification_request(uuid, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_review_verification_request(uuid, text, text) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_list_users(p_query text DEFAULT '', p_limit int DEFAULT 50)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_q text := lower(btrim(coalesce(p_query, '')));
  v_lim int := least(greatest(coalesce(p_limit, 50), 1), 100);
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  RETURN coalesce((
    SELECT jsonb_agg(
      jsonb_build_object(
        'id', p.id,
        'handle', p.handle,
        'display_name', p.display_name,
        'email', u.email,
        'campus', p.campus,
        'avatar_url', p.avatar_url,
        'avatar_shape', p.avatar_shape,
        'account_tier', p.account_tier,
        'affiliated_org', p.affiliated_org,
        'kz_balance', p.kz_balance,
        'followers_count', p.followers_count,
        'is_banned', p.is_banned,
        'ban_reason', p.ban_reason,
        'created_at', p.created_at
      )
      ORDER BY p.created_at DESC
    )
    FROM (
      SELECT *
      FROM public.profiles
      WHERE v_q = '' OR lower(handle) LIKE '%' || v_q || '%' OR lower(display_name) LIKE '%' || v_q || '%' OR lower(campus) LIKE '%' || v_q || '%'
      ORDER BY created_at DESC
      LIMIT v_lim
    ) p
    LEFT JOIN auth.users u ON u.id = p.id
  ), '[]'::jsonb);
END;
$$;
REVOKE ALL ON FUNCTION public.admin_list_users(text, int) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_list_users(text, int) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_update_user(
  p_user_id uuid,
  p_account_tier text DEFAULT NULL,
  p_affiliated_org text DEFAULT NULL,
  p_clear_affiliation boolean DEFAULT false,
  p_is_banned boolean DEFAULT NULL,
  p_ban_reason text DEFAULT NULL,
  p_kz_delta numeric DEFAULT 0
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin_uid uuid := (SELECT auth.uid());
  v_row public.profiles%rowtype;
  v_next_tier text;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  SELECT * INTO v_row FROM public.profiles WHERE id = p_user_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'User not found'; END IF;

  IF p_account_tier IS NOT NULL AND p_account_tier NOT IN ('free', 'premium', 'premium_pro', 'gov_school', 'org_starter', 'org_growth', 'org_scale', 'org_custom') THEN
    RAISE EXCEPTION 'Invalid tier';
  END IF;
  v_next_tier := coalesce(p_account_tier, v_row.account_tier);

  UPDATE public.profiles SET
    account_tier = v_next_tier,
    avatar_shape = CASE WHEN v_next_tier IN ('org_starter', 'org_growth', 'org_scale', 'org_custom') THEN 'square' ELSE 'circle' END,
    verified_since = CASE WHEN v_next_tier <> 'free' THEN coalesce(verified_since, now()) ELSE verified_since END,
    affiliated_org = CASE WHEN p_clear_affiliation THEN NULL WHEN p_affiliated_org IS NOT NULL THEN nullif(btrim(p_affiliated_org), '') ELSE affiliated_org END,
    is_banned = coalesce(p_is_banned, is_banned),
    ban_reason = coalesce(p_ban_reason, ban_reason),
    kz_balance = greatest(0, kz_balance + coalesce(p_kz_delta, 0))
  WHERE id = p_user_id
  RETURNING * INTO v_row;

  IF coalesce(p_kz_delta, 0) <> 0 THEN
    INSERT INTO public.wallet_transactions (user_id, title, subtitle, amount_kz, category)
    VALUES (
      p_user_id,
      CASE WHEN p_kz_delta > 0 THEN 'Admin KZ grant' ELSE 'Admin KZ adjustment' END,
      'Adjusted by Kruz team',
      p_kz_delta,
      'claims'
    );
  END IF;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    v_admin_uid, coalesce(private.current_admin_email(), ''),
    'user_update', 'profile', p_user_id::text,
    jsonb_build_object(
      'tier', v_next_tier,
      'affiliated_org', v_row.affiliated_org,
      'is_banned', v_row.is_banned,
      'kz_delta', coalesce(p_kz_delta, 0)
    )
  );

  RETURN to_jsonb(v_row);
END;
$$;
REVOKE ALL ON FUNCTION public.admin_update_user(uuid, text, text, boolean, boolean, text, numeric) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_update_user(uuid, text, text, boolean, boolean, text, numeric) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_list_reports(p_status text DEFAULT NULL)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  RETURN coalesce((
    SELECT jsonb_agg(
      to_jsonb(r) || jsonb_build_object(
        'reporter_handle', rp.handle,
        'target_user_handle', tp.handle,
        'target_post_body', po.body,
        'target_post_title', po.title
      )
      ORDER BY CASE WHEN r.status = 'open' THEN 0 ELSE 1 END, r.created_at DESC
    )
    FROM public.user_reports r
    LEFT JOIN public.profiles rp ON rp.id = r.reporter_id
    LEFT JOIN public.profiles tp ON tp.id = r.target_user_id
    LEFT JOIN public.posts po ON po.id = r.target_post_id
    WHERE p_status IS NULL OR p_status = '' OR r.status = p_status
  ), '[]'::jsonb);
END;
$$;
REVOKE ALL ON FUNCTION public.admin_list_reports(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_list_reports(text) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_resolve_report(
  p_report_id uuid,
  p_status text,
  p_delete_post boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin_uid uuid := (SELECT auth.uid());
  v_rep public.user_reports%rowtype;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  IF p_status NOT IN ('resolved', 'dismissed') THEN RAISE EXCEPTION 'Invalid report status'; END IF;
  SELECT * INTO v_rep FROM public.user_reports WHERE id = p_report_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'Report not found'; END IF;

  IF p_delete_post AND v_rep.target_post_id IS NOT NULL THEN
    DELETE FROM public.posts WHERE id = v_rep.target_post_id;
  END IF;

  UPDATE public.user_reports SET status = p_status WHERE id = p_report_id RETURNING * INTO v_rep;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    v_admin_uid, coalesce(private.current_admin_email(), ''),
    'report_' || p_status, 'report', p_report_id::text,
    jsonb_build_object('deleted_post', p_delete_post, 'post_id', v_rep.target_post_id)
  );
  RETURN to_jsonb(v_rep);
END;
$$;
REVOKE ALL ON FUNCTION public.admin_resolve_report(uuid, text, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_resolve_report(uuid, text, boolean) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_list_posts(p_kind text DEFAULT NULL, p_query text DEFAULT '', p_limit int DEFAULT 40)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_q text := lower(btrim(coalesce(p_query, '')));
  v_lim int := least(greatest(coalesce(p_limit, 40), 1), 100);
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  RETURN coalesce((
    SELECT jsonb_agg(
      jsonb_build_object(
        'id', po.id,
        'kind', po.kind,
        'community_slug', po.community_slug,
        'title', po.title,
        'body', po.body,
        'campus', po.campus,
        'author_handle', pr.handle,
        'author_name', pr.display_name,
        'likes_count', po.likes_count,
        'views_count', po.views_count,
        'created_at', po.created_at
      )
      ORDER BY po.created_at DESC
    )
    FROM (
      SELECT * FROM public.posts
      WHERE (p_kind IS NULL OR p_kind = '' OR p_kind = 'all' OR kind = p_kind)
        AND (v_q = '' OR lower(coalesce(body, '')) LIKE '%' || v_q || '%' OR lower(coalesce(title, '')) LIKE '%' || v_q || '%')
      ORDER BY created_at DESC
      LIMIT v_lim
    ) po
    LEFT JOIN public.profiles pr ON pr.id = po.author_id
  ), '[]'::jsonb);
END;
$$;
REVOKE ALL ON FUNCTION public.admin_list_posts(text, text, int) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_list_posts(text, text, int) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_delete_post(p_post_id uuid)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin_uid uuid := (SELECT auth.uid());
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  DELETE FROM public.posts WHERE id = p_post_id;
  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (v_admin_uid, coalesce(private.current_admin_email(), ''), 'post_delete', 'post', p_post_id::text, '{}'::jsonb);
  RETURN true;
END;
$$;
REVOKE ALL ON FUNCTION public.admin_delete_post(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_delete_post(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_list_communities_and_groups()
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  RETURN jsonb_build_object(
    'communities', coalesce((
      SELECT jsonb_agg(to_jsonb(c) ORDER BY c.created_at DESC)
      FROM public.communities c
    ), '[]'::jsonb),
    'groups', coalesce((
      SELECT jsonb_agg(
        jsonb_build_object(
          'id', cv.id,
          'title', cv.title,
          'description', cv.description,
          'invite_code', cv.invite_code,
          'is_public', cv.is_public,
          'members_count', cv.members_count,
          'created_at', cv.created_at
        )
        ORDER BY cv.created_at DESC
      )
      FROM public.conversations cv
      WHERE cv.kind = 'group'
    ), '[]'::jsonb)
  );
END;
$$;
REVOKE ALL ON FUNCTION public.admin_list_communities_and_groups() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_list_communities_and_groups() TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_delete_community(p_slug text)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin_uid uuid := (SELECT auth.uid());
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  DELETE FROM public.communities WHERE slug = p_slug;
  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (v_admin_uid, coalesce(private.current_admin_email(), ''), 'community_delete', 'community', p_slug, '{}'::jsonb);
  RETURN true;
END;
$$;
REVOKE ALL ON FUNCTION public.admin_delete_community(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_delete_community(text) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_delete_group(p_conversation_id uuid)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin_uid uuid := (SELECT auth.uid());
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  DELETE FROM public.conversations WHERE id = p_conversation_id AND kind = 'group';
  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (v_admin_uid, coalesce(private.current_admin_email(), ''), 'group_delete', 'group', p_conversation_id::text, '{}'::jsonb);
  RETURN true;
END;
$$;
REVOKE ALL ON FUNCTION public.admin_delete_group(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_delete_group(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_update_settings(
  p_maintenance_mode boolean,
  p_signups_enabled boolean,
  p_post_market_enabled boolean,
  p_vibematch_enabled boolean,
  p_announcement_banner text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin_uid uuid := (SELECT auth.uid());
  v_row public.app_settings%rowtype;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  UPDATE public.app_settings SET
    maintenance_mode = coalesce(p_maintenance_mode, maintenance_mode),
    signups_enabled = coalesce(p_signups_enabled, signups_enabled),
    post_market_enabled = coalesce(p_post_market_enabled, post_market_enabled),
    vibematch_enabled = coalesce(p_vibematch_enabled, vibematch_enabled),
    announcement_banner = left(coalesce(p_announcement_banner, ''), 240),
    updated_by = v_admin_uid,
    updated_at = now()
  WHERE id = 1
  RETURNING * INTO v_row;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (v_admin_uid, coalesce(private.current_admin_email(), ''), 'settings_update', 'app_settings', '1', to_jsonb(v_row));
  RETURN to_jsonb(v_row);
END;
$$;
REVOKE ALL ON FUNCTION public.admin_update_settings(boolean, boolean, boolean, boolean, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_update_settings(boolean, boolean, boolean, boolean, text) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_send_broadcast(
  p_title text,
  p_body text,
  p_campus text DEFAULT 'ALL'
)
RETURNS int
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin_uid uuid := (SELECT auth.uid());
  v_count int := 0;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  IF char_length(btrim(coalesce(p_title, ''))) = 0 THEN RAISE EXCEPTION 'Title required'; END IF;

  INSERT INTO public.notifications (user_id, actor_id, kind, title, body, target_tab)
  SELECT p.id, v_admin_uid, 'system', left(btrim(p_title), 80), left(btrim(coalesce(p_body, '')), 300), 'pulse'
  FROM public.profiles p
  WHERE p_campus IS NULL OR p_campus = '' OR p_campus = 'ALL' OR upper(p.campus) = upper(p_campus);
  GET DIAGNOSTICS v_count = ROW_COUNT;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    v_admin_uid, coalesce(private.current_admin_email(), ''),
    'broadcast_send', 'notification', coalesce(p_campus, 'ALL'),
    jsonb_build_object('title', left(btrim(p_title), 80), 'recipients', v_count)
  );
  RETURN v_count;
END;
$$;
REVOKE ALL ON FUNCTION public.admin_send_broadcast(text, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_send_broadcast(text, text, text) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_list_audit_logs(p_limit int DEFAULT 50)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  RETURN coalesce((
    SELECT jsonb_agg(to_jsonb(a) ORDER BY a.created_at DESC)
    FROM (SELECT * FROM public.admin_audit_logs ORDER BY created_at DESC LIMIT least(greatest(coalesce(p_limit, 50), 1), 150)) a
  ), '[]'::jsonb);
END;
$$;
REVOKE ALL ON FUNCTION public.admin_list_audit_logs(int) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_list_audit_logs(int) TO authenticated;
