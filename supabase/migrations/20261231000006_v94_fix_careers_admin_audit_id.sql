-- v94: Pass required admin_id (auth.uid()) into public.admin_audit_logs from all 4 Careers & Jobs admin RPCs

CREATE OR REPLACE FUNCTION public.admin_upsert_job_posting(
  p_id uuid DEFAULT NULL::uuid,
  p_slug text DEFAULT NULL::text,
  p_title text DEFAULT ''::text,
  p_team text DEFAULT 'Engineering'::text,
  p_location text DEFAULT 'Lagos / Remote'::text,
  p_work_mode text DEFAULT 'remote'::text,
  p_employment_type text DEFAULT 'Full-time'::text,
  p_experience_level text DEFAULT 'Mid-Senior'::text,
  p_compensation_range text DEFAULT ''::text,
  p_summary text DEFAULT ''::text,
  p_description_markdown text DEFAULT ''::text,
  p_responsibilities jsonb DEFAULT '[]'::jsonb,
  p_requirements jsonb DEFAULT '[]'::jsonb,
  p_benefits jsonb DEFAULT '[]'::jsonb,
  p_application_deadline date DEFAULT NULL::date,
  p_featured boolean DEFAULT false,
  p_status text DEFAULT 'draft'::text,
  p_sort_order integer DEFAULT 100
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_title text := btrim(coalesce(p_title, ''));
  v_team text := btrim(coalesce(p_team, ''));
  v_summary text := btrim(coalesce(p_summary, ''));
  v_slug text;
  v_status text := lower(btrim(coalesce(p_status, 'draft')));
  v_mode text := lower(btrim(coalesce(p_work_mode, 'remote')));
  v_type text := btrim(coalesce(p_employment_type, 'Full-time'));
  v_row public.job_postings%ROWTYPE;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  IF length(v_title) < 2 THEN RETURN jsonb_build_object('ok', false, 'error', 'Role title must be at least 2 characters.'); END IF;
  IF length(v_team) < 2 THEN RETURN jsonb_build_object('ok', false, 'error', 'Team is required.'); END IF;
  IF length(v_summary) < 10 THEN RETURN jsonb_build_object('ok', false, 'error', 'Summary must be at least 10 characters.'); END IF;
  IF v_status NOT IN ('draft', 'open', 'paused', 'closed') THEN RETURN jsonb_build_object('ok', false, 'error', 'Invalid status.'); END IF;
  IF v_mode NOT IN ('remote', 'hybrid', 'onsite') THEN RETURN jsonb_build_object('ok', false, 'error', 'Invalid work mode.'); END IF;
  IF v_type NOT IN ('Full-time', 'Part-time', 'Contract', 'Internship', 'Fellowship') THEN RETURN jsonb_build_object('ok', false, 'error', 'Invalid employment type.'); END IF;

  v_slug := regexp_replace(lower(btrim(coalesce(nullif(p_slug, ''), v_title))), '[^a-z0-9]+', '-', 'g');
  v_slug := trim(both '-' from left(v_slug, 72));
  IF v_slug = '' THEN v_slug := 'role-' || substr(replace(gen_random_uuid()::text, '-', ''), 1, 8); END IF;

  IF p_id IS NOT NULL AND EXISTS (SELECT 1 FROM public.job_postings WHERE id = p_id) THEN
    UPDATE public.job_postings
      SET slug = v_slug, title = left(v_title, 140), team = left(v_team, 80),
          location = left(coalesce(nullif(btrim(p_location), ''), 'Lagos / Remote'), 120),
          work_mode = v_mode, employment_type = v_type,
          experience_level = left(coalesce(nullif(btrim(p_experience_level), ''), 'Mid-Senior'), 60),
          compensation_range = left(btrim(coalesce(p_compensation_range, '')), 120),
          summary = left(v_summary, 600), description_markdown = left(coalesce(p_description_markdown, ''), 25000),
          responsibilities = CASE WHEN jsonb_typeof(p_responsibilities) = 'array' THEN p_responsibilities ELSE '[]'::jsonb END,
          requirements = CASE WHEN jsonb_typeof(p_requirements) = 'array' THEN p_requirements ELSE '[]'::jsonb END,
          benefits = CASE WHEN jsonb_typeof(p_benefits) = 'array' THEN p_benefits ELSE '[]'::jsonb END,
          application_deadline = p_application_deadline, featured = coalesce(p_featured, false),
          status = v_status, sort_order = coalesce(p_sort_order, 100),
          published_at = CASE WHEN v_status = 'open' AND published_at IS NULL THEN now() ELSE published_at END
      WHERE id = p_id RETURNING * INTO v_row;
  ELSE
    INSERT INTO public.job_postings (
      slug, title, team, location, work_mode, employment_type, experience_level,
      compensation_range, summary, description_markdown, responsibilities, requirements,
      benefits, application_deadline, featured, status, sort_order, published_at, created_by
    ) VALUES (
      v_slug, left(v_title, 140), left(v_team, 80),
      left(coalesce(nullif(btrim(p_location), ''), 'Lagos / Remote'), 120),
      v_mode, v_type, left(coalesce(nullif(btrim(p_experience_level), ''), 'Mid-Senior'), 60),
      left(btrim(coalesce(p_compensation_range, '')), 120), left(v_summary, 600),
      left(coalesce(p_description_markdown, ''), 25000),
      CASE WHEN jsonb_typeof(p_responsibilities) = 'array' THEN p_responsibilities ELSE '[]'::jsonb END,
      CASE WHEN jsonb_typeof(p_requirements) = 'array' THEN p_requirements ELSE '[]'::jsonb END,
      CASE WHEN jsonb_typeof(p_benefits) = 'array' THEN p_benefits ELSE '[]'::jsonb END,
      p_application_deadline, coalesce(p_featured, false), v_status, coalesce(p_sort_order, 100),
      CASE WHEN v_status = 'open' THEN now() ELSE NULL END, (SELECT auth.uid())
    ) RETURNING * INTO v_row;
  END IF;

  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    (SELECT auth.uid()),
    coalesce((SELECT lower(email) FROM auth.users WHERE id = (SELECT auth.uid())), 'admin'),
    CASE WHEN p_id IS NULL THEN 'job_created' ELSE 'job_updated' END,
    'job_posting', v_row.id::text,
    jsonb_build_object('slug', v_row.slug, 'title', v_row.title, 'status', v_row.status)
  );
  RETURN jsonb_build_object('ok', true, 'job', to_jsonb(v_row));
EXCEPTION WHEN unique_violation THEN
  RETURN jsonb_build_object('ok', false, 'error', 'A job posting with that URL slug already exists.');
END;
$function$;

CREATE OR REPLACE FUNCTION public.admin_delete_job_posting(p_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE v_row public.job_postings%ROWTYPE;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  DELETE FROM public.job_postings WHERE id = p_id RETURNING * INTO v_row;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok', false, 'error', 'Job posting not found.'); END IF;
  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    (SELECT auth.uid()),
    coalesce((SELECT lower(email) FROM auth.users WHERE id = (SELECT auth.uid())), 'admin'),
    'job_deleted', 'job_posting', v_row.id::text,
    jsonb_build_object('slug', v_row.slug, 'title', v_row.title)
  );
  RETURN jsonb_build_object('ok', true, 'id', v_row.id);
END;
$function$;

CREATE OR REPLACE FUNCTION public.admin_update_job_application(
  p_id uuid,
  p_status text DEFAULT NULL::text,
  p_rating smallint DEFAULT NULL::smallint,
  p_reviewer_notes text DEFAULT NULL::text,
  p_clear_rating boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_row public.job_applications%ROWTYPE;
  v_next_status text := nullif(lower(btrim(coalesce(p_status, ''))), '');
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  IF v_next_status IS NOT NULL AND v_next_status NOT IN ('new', 'reviewing', 'shortlisted', 'interview', 'offer', 'hired', 'rejected', 'withdrawn') THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Invalid application status.');
  END IF;
  IF p_rating IS NOT NULL AND (p_rating < 1 OR p_rating > 5) THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Rating must be between 1 and 5.');
  END IF;
  UPDATE public.job_applications
    SET status = coalesce(v_next_status, status),
        rating = CASE WHEN coalesce(p_clear_rating, false) THEN NULL WHEN p_rating IS NOT NULL THEN p_rating ELSE rating END,
        reviewer_notes = CASE WHEN p_reviewer_notes IS NOT NULL THEN left(p_reviewer_notes, 4000) ELSE reviewer_notes END,
        reviewed_by = (SELECT auth.uid()), reviewed_at = now()
    WHERE id = p_id RETURNING * INTO v_row;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok', false, 'error', 'Application not found.'); END IF;
  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    (SELECT auth.uid()),
    coalesce((SELECT lower(email) FROM auth.users WHERE id = (SELECT auth.uid())), 'admin'),
    'job_application_updated', 'job_application', v_row.id::text,
    jsonb_build_object('reference_code', v_row.reference_code, 'status', v_row.status, 'rating', v_row.rating)
  );
  RETURN jsonb_build_object('ok', true, 'application', to_jsonb(v_row));
END;
$function$;

CREATE OR REPLACE FUNCTION public.admin_delete_job_application(p_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE v_row public.job_applications%ROWTYPE;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;
  DELETE FROM public.job_applications WHERE id = p_id RETURNING * INTO v_row;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok', false, 'error', 'Application not found.'); END IF;
  INSERT INTO public.admin_audit_logs (admin_id, admin_email, action, target_type, target_id, details)
  VALUES (
    (SELECT auth.uid()),
    coalesce((SELECT lower(email) FROM auth.users WHERE id = (SELECT auth.uid())), 'admin'),
    'job_application_deleted', 'job_application', v_row.id::text,
    jsonb_build_object('reference_code', v_row.reference_code, 'email', v_row.email)
  );
  RETURN jsonb_build_object('ok', true, 'id', v_row.id, 'resume_storage_path', v_row.resume_storage_path);
END;
$function$;
