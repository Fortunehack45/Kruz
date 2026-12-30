-- ============================================================================
-- v87: Careers Job Postings, Job Applications & Private Resume Storage
-- ============================================================================

-- 1. JOB POSTINGS
CREATE TABLE IF NOT EXISTS public.job_postings (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  slug text NOT NULL UNIQUE,
  title text NOT NULL CHECK (length(btrim(title)) BETWEEN 2 AND 140),
  team text NOT NULL CHECK (length(btrim(team)) BETWEEN 2 AND 80),
  location text NOT NULL DEFAULT 'Lagos / Remote' CHECK (length(btrim(location)) <= 120),
  work_mode text NOT NULL DEFAULT 'remote' CHECK (work_mode IN ('remote', 'hybrid', 'onsite')),
  employment_type text NOT NULL DEFAULT 'Full-time'
    CHECK (employment_type IN ('Full-time', 'Part-time', 'Contract', 'Internship', 'Fellowship')),
  experience_level text NOT NULL DEFAULT 'Mid-Senior' CHECK (length(experience_level) <= 60),
  compensation_range text NOT NULL DEFAULT '' CHECK (length(compensation_range) <= 120),
  summary text NOT NULL CHECK (length(btrim(summary)) BETWEEN 10 AND 600),
  description_markdown text NOT NULL DEFAULT '' CHECK (length(description_markdown) <= 25000),
  responsibilities jsonb NOT NULL DEFAULT '[]'::jsonb,
  requirements jsonb NOT NULL DEFAULT '[]'::jsonb,
  benefits jsonb NOT NULL DEFAULT '[]'::jsonb,
  application_deadline date NULL,
  featured boolean NOT NULL DEFAULT false,
  status text NOT NULL DEFAULT 'draft' CHECK (status IN ('draft', 'open', 'paused', 'closed')),
  sort_order integer NOT NULL DEFAULT 100,
  applications_count integer NOT NULL DEFAULT 0 CHECK (applications_count >= 0),
  published_at timestamptz NULL,
  created_by uuid NULL REFERENCES auth.users(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_job_postings_public_list
  ON public.job_postings (featured DESC, sort_order ASC, published_at DESC NULLS LAST)
  WHERE status = 'open';

CREATE INDEX IF NOT EXISTS idx_job_postings_status_updated
  ON public.job_postings (status, updated_at DESC);

ALTER TABLE public.job_postings ENABLE ROW LEVEL SECURITY;

GRANT SELECT ON public.job_postings TO anon, authenticated;
GRANT INSERT, UPDATE, DELETE ON public.job_postings TO authenticated;

DROP POLICY IF EXISTS job_postings_public_select ON public.job_postings;
CREATE POLICY job_postings_public_select
  ON public.job_postings
  FOR SELECT
  TO anon, authenticated
  USING (status = 'open');

DROP POLICY IF EXISTS job_postings_admin_select ON public.job_postings;
CREATE POLICY job_postings_admin_select
  ON public.job_postings
  FOR SELECT
  TO authenticated
  USING (private.is_kruz_admin());

DROP POLICY IF EXISTS job_postings_admin_insert ON public.job_postings;
CREATE POLICY job_postings_admin_insert
  ON public.job_postings
  FOR INSERT
  TO authenticated
  WITH CHECK (private.is_kruz_admin());

DROP POLICY IF EXISTS job_postings_admin_update ON public.job_postings;
CREATE POLICY job_postings_admin_update
  ON public.job_postings
  FOR UPDATE
  TO authenticated
  USING (private.is_kruz_admin())
  WITH CHECK (private.is_kruz_admin());

DROP POLICY IF EXISTS job_postings_admin_delete ON public.job_postings;
CREATE POLICY job_postings_admin_delete
  ON public.job_postings
  FOR DELETE
  TO authenticated
  USING (private.is_kruz_admin());

-- 2. JOB APPLICATIONS (Private applicant PII)
CREATE TABLE IF NOT EXISTS public.job_applications (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  reference_code text NOT NULL UNIQUE,
  job_id uuid NOT NULL REFERENCES public.job_postings(id) ON DELETE CASCADE,
  full_name text NOT NULL CHECK (length(btrim(full_name)) BETWEEN 2 AND 140),
  email text NOT NULL CHECK (length(btrim(email)) BETWEEN 5 AND 254),
  phone_e164 text NULL,
  location text NOT NULL DEFAULT '' CHECK (length(location) <= 140),
  linkedin_url text NULL,
  portfolio_url text NULL,
  github_url text NULL,
  resume_url text NULL,
  resume_storage_path text NULL,
  resume_filename text NULL,
  resume_mime_type text NULL,
  resume_size_bytes integer NULL CHECK (resume_size_bytes IS NULL OR (resume_size_bytes > 0 AND resume_size_bytes <= 10485760)),
  years_experience text NOT NULL DEFAULT '' CHECK (length(years_experience) <= 60),
  availability text NOT NULL DEFAULT '' CHECK (length(availability) <= 80),
  salary_expectation text NOT NULL DEFAULT '' CHECK (length(salary_expectation) <= 100),
  cover_letter text NOT NULL DEFAULT '' CHECK (length(cover_letter) <= 8000),
  answers jsonb NOT NULL DEFAULT '{}'::jsonb,
  status text NOT NULL DEFAULT 'new'
    CHECK (status IN ('new', 'reviewing', 'shortlisted', 'interview', 'offer', 'hired', 'rejected', 'withdrawn')),
  rating smallint NULL CHECK (rating IS NULL OR (rating >= 1 AND rating <= 5)),
  reviewer_notes text NOT NULL DEFAULT '' CHECK (length(reviewer_notes) <= 4000),
  reviewed_by uuid NULL REFERENCES auth.users(id) ON DELETE SET NULL,
  reviewed_at timestamptz NULL,
  source text NOT NULL DEFAULT 'website',
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

-- Prevent duplicate active applications per role + email
CREATE UNIQUE INDEX IF NOT EXISTS idx_job_applications_active_unique
  ON public.job_applications (job_id, lower(email))
  WHERE status <> 'withdrawn';

CREATE INDEX IF NOT EXISTS idx_job_applications_job_status_created
  ON public.job_applications (job_id, status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_job_applications_status_created
  ON public.job_applications (status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_job_applications_email_lower
  ON public.job_applications (lower(email));

ALTER TABLE public.job_applications ENABLE ROW LEVEL SECURITY;

-- No public direct access; only admins read/update/delete rows directly.
-- Applicants submit exclusively through public.submit_job_application().
GRANT SELECT, UPDATE, DELETE ON public.job_applications TO authenticated;

DROP POLICY IF EXISTS job_applications_admin_select ON public.job_applications;
CREATE POLICY job_applications_admin_select
  ON public.job_applications
  FOR SELECT
  TO authenticated
  USING (private.is_kruz_admin());

DROP POLICY IF EXISTS job_applications_admin_update ON public.job_applications;
CREATE POLICY job_applications_admin_update
  ON public.job_applications
  FOR UPDATE
  TO authenticated
  USING (private.is_kruz_admin())
  WITH CHECK (private.is_kruz_admin());

DROP POLICY IF EXISTS job_applications_admin_delete ON public.job_applications;
CREATE POLICY job_applications_admin_delete
  ON public.job_applications
  FOR DELETE
  TO authenticated
  USING (private.is_kruz_admin());

-- 3. PRIVATE RESUME STORAGE BUCKET
INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES (
  'kruz-resumes',
  'kruz-resumes',
  false,
  10485760,
  ARRAY[
    'application/pdf',
    'application/msword',
    'application/vnd.openxmlformats-officedocument.wordprocessingml.document'
  ]
)
ON CONFLICT (id) DO UPDATE SET
  public = false,
  file_size_limit = EXCLUDED.file_size_limit,
  allowed_mime_types = EXCLUDED.allowed_mime_types;

DROP POLICY IF EXISTS kruz_resumes_admin_select ON storage.objects;
CREATE POLICY kruz_resumes_admin_select
  ON storage.objects
  FOR SELECT
  TO authenticated
  USING (bucket_id = 'kruz-resumes' AND private.is_kruz_admin());

DROP POLICY IF EXISTS kruz_resumes_admin_delete ON storage.objects;
CREATE POLICY kruz_resumes_admin_delete
  ON storage.objects
  FOR DELETE
  TO authenticated
  USING (bucket_id = 'kruz-resumes' AND private.is_kruz_admin());

DROP POLICY IF EXISTS kruz_resumes_admin_insert ON storage.objects;
CREATE POLICY kruz_resumes_admin_insert
  ON storage.objects
  FOR INSERT
  TO authenticated
  WITH CHECK (bucket_id = 'kruz-resumes' AND private.is_kruz_admin());

-- 4. TRIGGERS (updated_at & applications_count sync)
CREATE OR REPLACE FUNCTION public.kruz_careers_touch_updated_at()
RETURNS trigger
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = ''
AS $$
BEGIN
  NEW.updated_at := now();
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_job_postings_updated_at ON public.job_postings;
CREATE TRIGGER trg_job_postings_updated_at
  BEFORE UPDATE ON public.job_postings
  FOR EACH ROW
  EXECUTE FUNCTION public.kruz_careers_touch_updated_at();

DROP TRIGGER IF EXISTS trg_job_applications_updated_at ON public.job_applications;
CREATE TRIGGER trg_job_applications_updated_at
  BEFORE UPDATE ON public.job_applications
  FOR EACH ROW
  EXECUTE FUNCTION public.kruz_careers_touch_updated_at();

CREATE OR REPLACE FUNCTION public.sync_job_applications_count()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF TG_OP = 'INSERT' THEN
    UPDATE public.job_postings
      SET applications_count = (
        SELECT count(*)::int FROM public.job_applications
        WHERE job_id = NEW.job_id AND status <> 'withdrawn'
      )
      WHERE id = NEW.job_id;
    RETURN NEW;
  ELSIF TG_OP = 'DELETE' THEN
    UPDATE public.job_postings
      SET applications_count = (
        SELECT count(*)::int FROM public.job_applications
        WHERE job_id = OLD.job_id AND status <> 'withdrawn'
      )
      WHERE id = OLD.job_id;
    RETURN OLD;
  ELSIF TG_OP = 'UPDATE' THEN
    IF NEW.job_id IS DISTINCT FROM OLD.job_id THEN
      UPDATE public.job_postings
        SET applications_count = (
          SELECT count(*)::int FROM public.job_applications
          WHERE job_id = OLD.job_id AND status <> 'withdrawn'
        )
        WHERE id = OLD.job_id;
    END IF;
    UPDATE public.job_postings
      SET applications_count = (
        SELECT count(*)::int FROM public.job_applications
        WHERE job_id = NEW.job_id AND status <> 'withdrawn'
      )
      WHERE id = NEW.job_id;
    RETURN NEW;
  END IF;
  RETURN NULL;
END;
$$;

REVOKE ALL ON FUNCTION public.sync_job_applications_count() FROM PUBLIC, anon, authenticated;

DROP TRIGGER IF EXISTS trg_sync_job_applications_count ON public.job_applications;
CREATE TRIGGER trg_sync_job_applications_count
  AFTER INSERT OR UPDATE OF job_id, status OR DELETE ON public.job_applications
  FOR EACH ROW
  EXECUTE FUNCTION public.sync_job_applications_count();

-- 5. PUBLIC RPCs
CREATE OR REPLACE FUNCTION public.list_open_job_postings(
  p_team text DEFAULT NULL,
  p_work_mode text DEFAULT NULL,
  p_query text DEFAULT NULL,
  p_limit integer DEFAULT 60
)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path = ''
AS $$
  SELECT coalesce(jsonb_agg(row_to_json(j)::jsonb), '[]'::jsonb)
  FROM (
    SELECT
      id,
      slug,
      title,
      team,
      location,
      work_mode,
      employment_type,
      experience_level,
      compensation_range,
      summary,
      description_markdown,
      responsibilities,
      requirements,
      benefits,
      application_deadline,
      featured,
      status,
      applications_count,
      published_at,
      updated_at
    FROM public.job_postings
    WHERE status = 'open'
      AND (application_deadline IS NULL OR application_deadline >= current_date)
      AND (nullif(btrim(p_team), '') IS NULL OR lower(p_team) = 'all' OR lower(team) = lower(btrim(p_team)))
      AND (nullif(btrim(p_work_mode), '') IS NULL OR lower(p_work_mode) = 'all' OR lower(work_mode) = lower(btrim(p_work_mode)))
      AND (
        nullif(btrim(p_query), '') IS NULL
        OR title ILIKE '%' || btrim(p_query) || '%'
        OR summary ILIKE '%' || btrim(p_query) || '%'
        OR team ILIKE '%' || btrim(p_query) || '%'
        OR location ILIKE '%' || btrim(p_query) || '%'
      )
    ORDER BY featured DESC, sort_order ASC, published_at DESC NULLS LAST, created_at DESC
    LIMIT greatest(1, least(coalesce(p_limit, 60), 100))
  ) j;
$$;

REVOKE ALL ON FUNCTION public.list_open_job_postings(text, text, text, integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_open_job_postings(text, text, text, integer) TO anon, authenticated;

CREATE OR REPLACE FUNCTION public.get_open_job_posting(p_slug text)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY INVOKER
SET search_path = ''
AS $$
DECLARE
  v_row jsonb;
BEGIN
  SELECT to_jsonb(j) INTO v_row
  FROM (
    SELECT
      id,
      slug,
      title,
      team,
      location,
      work_mode,
      employment_type,
      experience_level,
      compensation_range,
      summary,
      description_markdown,
      responsibilities,
      requirements,
      benefits,
      application_deadline,
      featured,
      status,
      applications_count,
      published_at,
      updated_at
    FROM public.job_postings
    WHERE lower(slug) = lower(btrim(coalesce(p_slug, '')))
      AND status = 'open'
      AND (application_deadline IS NULL OR application_deadline >= current_date)
    LIMIT 1
  ) j;

  IF v_row IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Open role not found.');
  END IF;
  RETURN jsonb_build_object('ok', true, 'job', v_row);
END;
$$;

REVOKE ALL ON FUNCTION public.get_open_job_posting(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.get_open_job_posting(text) TO anon, authenticated;

CREATE OR REPLACE FUNCTION public.submit_job_application(
  p_job_id uuid,
  p_full_name text,
  p_email text,
  p_phone_e164 text DEFAULT NULL,
  p_location text DEFAULT '',
  p_linkedin_url text DEFAULT NULL,
  p_portfolio_url text DEFAULT NULL,
  p_github_url text DEFAULT NULL,
  p_resume_url text DEFAULT NULL,
  p_resume_storage_path text DEFAULT NULL,
  p_resume_filename text DEFAULT NULL,
  p_resume_mime_type text DEFAULT NULL,
  p_resume_size_bytes integer DEFAULT NULL,
  p_years_experience text DEFAULT '',
  p_availability text DEFAULT '',
  p_salary_expectation text DEFAULT '',
  p_cover_letter text DEFAULT '',
  p_answers jsonb DEFAULT '{}'::jsonb,
  p_source text DEFAULT 'website'
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_job public.job_postings%ROWTYPE;
  v_name text := btrim(coalesce(p_full_name, ''));
  v_email text := lower(btrim(coalesce(p_email, '')));
  v_phone text := nullif(btrim(coalesce(p_phone_e164, '')), '');
  v_linkedin text := nullif(btrim(coalesce(p_linkedin_url, '')), '');
  v_portfolio text := nullif(btrim(coalesce(p_portfolio_url, '')), '');
  v_github text := nullif(btrim(coalesce(p_github_url, '')), '');
  v_resume_url text := nullif(btrim(coalesce(p_resume_url, '')), '');
  v_cover text := btrim(coalesce(p_cover_letter, ''));
  v_ref text;
  v_app public.job_applications%ROWTYPE;
BEGIN
  IF p_job_id IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Please select a valid role.');
  END IF;

  SELECT * INTO v_job FROM public.job_postings WHERE id = p_job_id LIMIT 1;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'This role does not exist.');
  END IF;
  IF v_job.status <> 'open' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'This role is no longer accepting applications.');
  END IF;
  IF v_job.application_deadline IS NOT NULL AND v_job.application_deadline < current_date THEN
    RETURN jsonb_build_object('ok', false, 'error', 'The application deadline for this role has passed.');
  END IF;

  IF length(v_name) < 2 OR length(v_name) > 140 THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Please enter your full name (2–140 characters).');
  END IF;
  IF v_email !~ '^[^[:space:]@]+@[^[:space:]@]+\.[^[:space:]@]+$' OR length(v_email) > 254 THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Please enter a valid email address.');
  END IF;
  IF v_phone IS NOT NULL AND v_phone !~ '^\+[1-9][0-9]{6,14}$' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Please enter a valid phone number with country code.');
  END IF;

  IF v_linkedin IS NOT NULL AND v_linkedin !~* '^https?://' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'LinkedIn URL must start with https:// or http://.');
  END IF;
  IF v_portfolio IS NOT NULL AND v_portfolio !~* '^https?://' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Portfolio URL must start with https:// or http://.');
  END IF;
  IF v_github IS NOT NULL AND v_github !~* '^https?://' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'GitHub URL must start with https:// or http://.');
  END IF;
  IF v_resume_url IS NOT NULL AND v_resume_url !~* '^https?://' THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Resume link must start with https:// or http://.');
  END IF;

  IF v_cover = '' AND v_resume_url IS NULL AND nullif(btrim(coalesce(p_resume_storage_path, '')), '') IS NULL AND v_portfolio IS NULL AND v_linkedin IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Please attach a resume, share a portfolio/LinkedIn link, or include a short note.');
  END IF;

  IF EXISTS (
    SELECT 1 FROM public.job_applications
    WHERE job_id = p_job_id AND lower(email) = v_email AND status <> 'withdrawn'
  ) THEN
    RETURN jsonb_build_object(
      'ok', false,
      'reason', 'duplicate',
      'error', 'You have already applied for this role with that email address.'
    );
  END IF;

  v_ref := 'KRZ-JOB-' || upper(substr(replace(gen_random_uuid()::text, '-', ''), 1, 6));

  INSERT INTO public.job_applications (
    reference_code,
    job_id,
    full_name,
    email,
    phone_e164,
    location,
    linkedin_url,
    portfolio_url,
    github_url,
    resume_url,
    resume_storage_path,
    resume_filename,
    resume_mime_type,
    resume_size_bytes,
    years_experience,
    availability,
    salary_expectation,
    cover_letter,
    answers,
    source
  ) VALUES (
    v_ref,
    p_job_id,
    v_name,
    v_email,
    v_phone,
    left(btrim(coalesce(p_location, '')), 140),
    v_linkedin,
    v_portfolio,
    v_github,
    v_resume_url,
    nullif(left(btrim(coalesce(p_resume_storage_path, '')), 400), ''),
    nullif(left(btrim(coalesce(p_resume_filename, '')), 200), ''),
    nullif(left(btrim(coalesce(p_resume_mime_type, '')), 120), ''),
    CASE WHEN p_resume_size_bytes IS NOT NULL AND p_resume_size_bytes > 0 THEN least(p_resume_size_bytes, 10485760) ELSE NULL END,
    left(btrim(coalesce(p_years_experience, '')), 60),
    left(btrim(coalesce(p_availability, '')), 80),
    left(btrim(coalesce(p_salary_expectation, '')), 100),
    left(v_cover, 8000),
    coalesce(p_answers, '{}'::jsonb),
    left(coalesce(nullif(btrim(p_source), ''), 'website'), 40)
  )
  RETURNING * INTO v_app;

  RETURN jsonb_build_object(
    'ok', true,
    'id', v_app.id,
    'reference_code', v_app.reference_code,
    'job_id', v_job.id,
    'job_slug', v_job.slug,
    'job_title', v_job.title,
    'status', v_app.status,
    'created_at', v_app.created_at
  );
EXCEPTION WHEN unique_violation THEN
  RETURN jsonb_build_object(
    'ok', false,
    'reason', 'duplicate',
    'error', 'You have already applied for this role with that email address.'
  );
END;
$$;

REVOKE ALL ON FUNCTION public.submit_job_application(uuid, text, text, text, text, text, text, text, text, text, text, text, integer, text, text, text, text, jsonb, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.submit_job_application(uuid, text, text, text, text, text, text, text, text, text, text, text, integer, text, text, text, text, jsonb, text) TO anon, authenticated;

-- 6. ADMIN RPCs
CREATE OR REPLACE FUNCTION public.admin_list_job_postings(
  p_status text DEFAULT NULL,
  p_query text DEFAULT NULL,
  p_limit integer DEFAULT 150
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF NOT private.is_kruz_admin() THEN
    RAISE EXCEPTION 'Admin access denied';
  END IF;

  RETURN coalesce((
    SELECT jsonb_agg(row_to_json(j)::jsonb)
    FROM (
      SELECT
        jp.*,
        (SELECT count(*)::int FROM public.job_applications ja WHERE ja.job_id = jp.id AND ja.status = 'new') AS new_applications_count
      FROM public.job_postings jp
      WHERE (nullif(btrim(p_status), '') IS NULL OR lower(p_status) = 'all' OR jp.status = lower(btrim(p_status)))
        AND (
          nullif(btrim(p_query), '') IS NULL
          OR jp.title ILIKE '%' || btrim(p_query) || '%'
          OR jp.slug ILIKE '%' || btrim(p_query) || '%'
          OR jp.team ILIKE '%' || btrim(p_query) || '%'
          OR jp.location ILIKE '%' || btrim(p_query) || '%'
        )
      ORDER BY jp.featured DESC, jp.sort_order ASC, jp.updated_at DESC
      LIMIT greatest(1, least(coalesce(p_limit, 150), 300))
    ) j
  ), '[]'::jsonb);
END;
$$;

REVOKE ALL ON FUNCTION public.admin_list_job_postings(text, text, integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_list_job_postings(text, text, integer) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_upsert_job_posting(
  p_id uuid DEFAULT NULL,
  p_slug text DEFAULT NULL,
  p_title text DEFAULT '',
  p_team text DEFAULT 'Engineering',
  p_location text DEFAULT 'Lagos / Remote',
  p_work_mode text DEFAULT 'remote',
  p_employment_type text DEFAULT 'Full-time',
  p_experience_level text DEFAULT 'Mid-Senior',
  p_compensation_range text DEFAULT '',
  p_summary text DEFAULT '',
  p_description_markdown text DEFAULT '',
  p_responsibilities jsonb DEFAULT '[]'::jsonb,
  p_requirements jsonb DEFAULT '[]'::jsonb,
  p_benefits jsonb DEFAULT '[]'::jsonb,
  p_application_deadline date DEFAULT NULL,
  p_featured boolean DEFAULT false,
  p_status text DEFAULT 'draft',
  p_sort_order integer DEFAULT 100
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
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
  IF NOT private.is_kruz_admin() THEN
    RAISE EXCEPTION 'Admin access denied';
  END IF;

  IF length(v_title) < 2 THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Role title must be at least 2 characters.');
  END IF;
  IF length(v_team) < 2 THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Team is required.');
  END IF;
  IF length(v_summary) < 10 THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Summary must be at least 10 characters.');
  END IF;
  IF v_status NOT IN ('draft', 'open', 'paused', 'closed') THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Invalid status.');
  END IF;
  IF v_mode NOT IN ('remote', 'hybrid', 'onsite') THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Invalid work mode.');
  END IF;
  IF v_type NOT IN ('Full-time', 'Part-time', 'Contract', 'Internship', 'Fellowship') THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Invalid employment type.');
  END IF;

  v_slug := regexp_replace(lower(btrim(coalesce(nullif(p_slug, ''), v_title))), '[^a-z0-9]+', '-', 'g');
  v_slug := trim(both '-' from left(v_slug, 72));
  IF v_slug = '' THEN
    v_slug := 'role-' || substr(replace(gen_random_uuid()::text, '-', ''), 1, 8);
  END IF;

  IF p_id IS NOT NULL AND EXISTS (SELECT 1 FROM public.job_postings WHERE id = p_id) THEN
    UPDATE public.job_postings
      SET slug = v_slug,
          title = left(v_title, 140),
          team = left(v_team, 80),
          location = left(coalesce(nullif(btrim(p_location), ''), 'Lagos / Remote'), 120),
          work_mode = v_mode,
          employment_type = v_type,
          experience_level = left(coalesce(nullif(btrim(p_experience_level), ''), 'Mid-Senior'), 60),
          compensation_range = left(btrim(coalesce(p_compensation_range, '')), 120),
          summary = left(v_summary, 600),
          description_markdown = left(coalesce(p_description_markdown, ''), 25000),
          responsibilities = CASE WHEN jsonb_typeof(p_responsibilities) = 'array' THEN p_responsibilities ELSE '[]'::jsonb END,
          requirements = CASE WHEN jsonb_typeof(p_requirements) = 'array' THEN p_requirements ELSE '[]'::jsonb END,
          benefits = CASE WHEN jsonb_typeof(p_benefits) = 'array' THEN p_benefits ELSE '[]'::jsonb END,
          application_deadline = p_application_deadline,
          featured = coalesce(p_featured, false),
          status = v_status,
          sort_order = coalesce(p_sort_order, 100),
          published_at = CASE WHEN v_status = 'open' AND published_at IS NULL THEN now() ELSE published_at END
      WHERE id = p_id
      RETURNING * INTO v_row;
  ELSE
    INSERT INTO public.job_postings (
      slug, title, team, location, work_mode, employment_type, experience_level,
      compensation_range, summary, description_markdown, responsibilities, requirements,
      benefits, application_deadline, featured, status, sort_order, published_at, created_by
    ) VALUES (
      v_slug, left(v_title, 140), left(v_team, 80),
      left(coalesce(nullif(btrim(p_location), ''), 'Lagos / Remote'), 120),
      v_mode, v_type,
      left(coalesce(nullif(btrim(p_experience_level), ''), 'Mid-Senior'), 60),
      left(btrim(coalesce(p_compensation_range, '')), 120),
      left(v_summary, 600), left(coalesce(p_description_markdown, ''), 25000),
      CASE WHEN jsonb_typeof(p_responsibilities) = 'array' THEN p_responsibilities ELSE '[]'::jsonb END,
      CASE WHEN jsonb_typeof(p_requirements) = 'array' THEN p_requirements ELSE '[]'::jsonb END,
      CASE WHEN jsonb_typeof(p_benefits) = 'array' THEN p_benefits ELSE '[]'::jsonb END,
      p_application_deadline, coalesce(p_featured, false), v_status,
      coalesce(p_sort_order, 100),
      CASE WHEN v_status = 'open' THEN now() ELSE NULL END,
      (SELECT auth.uid())
    )
    RETURNING * INTO v_row;
  END IF;

  INSERT INTO public.admin_audit_logs (admin_email, action, target_type, target_id, details)
  VALUES (
    coalesce((SELECT lower(email) FROM auth.users WHERE id = (SELECT auth.uid())), 'admin'),
    CASE WHEN p_id IS NULL THEN 'job_created' ELSE 'job_updated' END,
    'job_posting',
    v_row.id::text,
    jsonb_build_object('slug', v_row.slug, 'title', v_row.title, 'status', v_row.status)
  );

  RETURN jsonb_build_object('ok', true, 'job', to_jsonb(v_row));
EXCEPTION WHEN unique_violation THEN
  RETURN jsonb_build_object('ok', false, 'error', 'A job posting with that URL slug already exists.');
END;
$$;

REVOKE ALL ON FUNCTION public.admin_upsert_job_posting(uuid, text, text, text, text, text, text, text, text, text, text, jsonb, jsonb, jsonb, date, boolean, text, integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_upsert_job_posting(uuid, text, text, text, text, text, text, text, text, text, text, jsonb, jsonb, jsonb, date, boolean, text, integer) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_delete_job_posting(p_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_row public.job_postings%ROWTYPE;
BEGIN
  IF NOT private.is_kruz_admin() THEN
    RAISE EXCEPTION 'Admin access denied';
  END IF;
  DELETE FROM public.job_postings WHERE id = p_id RETURNING * INTO v_row;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Job posting not found.');
  END IF;
  INSERT INTO public.admin_audit_logs (admin_email, action, target_type, target_id, details)
  VALUES (
    coalesce((SELECT lower(email) FROM auth.users WHERE id = (SELECT auth.uid())), 'admin'),
    'job_deleted',
    'job_posting',
    v_row.id::text,
    jsonb_build_object('slug', v_row.slug, 'title', v_row.title)
  );
  RETURN jsonb_build_object('ok', true, 'id', v_row.id);
END;
$$;

REVOKE ALL ON FUNCTION public.admin_delete_job_posting(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_delete_job_posting(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_list_job_applications(
  p_job_id uuid DEFAULT NULL,
  p_status text DEFAULT NULL,
  p_query text DEFAULT NULL,
  p_limit integer DEFAULT 250
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF NOT private.is_kruz_admin() THEN
    RAISE EXCEPTION 'Admin access denied';
  END IF;

  RETURN coalesce((
    SELECT jsonb_agg(row_to_json(a)::jsonb)
    FROM (
      SELECT
        ja.*,
        jp.title AS job_title,
        jp.slug AS job_slug,
        jp.team AS job_team,
        jp.location AS job_location
      FROM public.job_applications ja
      JOIN public.job_postings jp ON jp.id = ja.job_id
      WHERE (p_job_id IS NULL OR ja.job_id = p_job_id)
        AND (nullif(btrim(p_status), '') IS NULL OR lower(p_status) = 'all' OR ja.status = lower(btrim(p_status)))
        AND (
          nullif(btrim(p_query), '') IS NULL
          OR ja.full_name ILIKE '%' || btrim(p_query) || '%'
          OR ja.email ILIKE '%' || btrim(p_query) || '%'
          OR ja.reference_code ILIKE '%' || btrim(p_query) || '%'
          OR ja.location ILIKE '%' || btrim(p_query) || '%'
          OR jp.title ILIKE '%' || btrim(p_query) || '%'
        )
      ORDER BY
        CASE ja.status
          WHEN 'new' THEN 1
          WHEN 'interview' THEN 2
          WHEN 'shortlisted' THEN 3
          WHEN 'offer' THEN 4
          WHEN 'reviewing' THEN 5
          WHEN 'hired' THEN 6
          WHEN 'rejected' THEN 7
          ELSE 8
        END,
        ja.created_at DESC
      LIMIT greatest(1, least(coalesce(p_limit, 250), 500))
    ) a
  ), '[]'::jsonb);
END;
$$;

REVOKE ALL ON FUNCTION public.admin_list_job_applications(uuid, text, text, integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_list_job_applications(uuid, text, text, integer) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_update_job_application(
  p_id uuid,
  p_status text DEFAULT NULL,
  p_rating smallint DEFAULT NULL,
  p_reviewer_notes text DEFAULT NULL,
  p_clear_rating boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_row public.job_applications%ROWTYPE;
  v_next_status text := nullif(lower(btrim(coalesce(p_status, ''))), '');
BEGIN
  IF NOT private.is_kruz_admin() THEN
    RAISE EXCEPTION 'Admin access denied';
  END IF;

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
        reviewed_by = (SELECT auth.uid()),
        reviewed_at = now()
    WHERE id = p_id
    RETURNING * INTO v_row;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Application not found.');
  END IF;

  INSERT INTO public.admin_audit_logs (admin_email, action, target_type, target_id, details)
  VALUES (
    coalesce((SELECT lower(email) FROM auth.users WHERE id = (SELECT auth.uid())), 'admin'),
    'job_application_updated',
    'job_application',
    v_row.id::text,
    jsonb_build_object('reference_code', v_row.reference_code, 'status', v_row.status, 'rating', v_row.rating)
  );

  RETURN jsonb_build_object('ok', true, 'application', to_jsonb(v_row));
END;
$$;

REVOKE ALL ON FUNCTION public.admin_update_job_application(uuid, text, smallint, text, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_update_job_application(uuid, text, smallint, text, boolean) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_delete_job_application(p_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_row public.job_applications%ROWTYPE;
BEGIN
  IF NOT private.is_kruz_admin() THEN
    RAISE EXCEPTION 'Admin access denied';
  END IF;
  DELETE FROM public.job_applications WHERE id = p_id RETURNING * INTO v_row;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error', 'Application not found.');
  END IF;
  INSERT INTO public.admin_audit_logs (admin_email, action, target_type, target_id, details)
  VALUES (
    coalesce((SELECT lower(email) FROM auth.users WHERE id = (SELECT auth.uid())), 'admin'),
    'job_application_deleted',
    'job_application',
    v_row.id::text,
    jsonb_build_object('reference_code', v_row.reference_code, 'email', v_row.email)
  );
  RETURN jsonb_build_object('ok', true, 'id', v_row.id, 'resume_storage_path', v_row.resume_storage_path);
END;
$$;

REVOKE ALL ON FUNCTION public.admin_delete_job_application(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_delete_job_application(uuid) TO authenticated;

-- 7. EXTEND admin_overview() WITH CAREERS TELEMETRY
CREATE OR REPLACE FUNCTION public.admin_overview()
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_total_users bigint;
  v_verified_users bigint;
  v_org_accounts bigint;
  v_gov_accounts bigint;
  v_banned_users bigint;
  v_restricted_users bigint;
  v_pulse_posts bigint;
  v_squad_threads bigint;
  v_reels bigint;
  v_total_posts bigint;
  v_communities bigint;
  v_groups bigint;
  v_pending_req bigint;
  v_open_reports bigint;
  v_open_appeals bigint;
  v_kz_supply numeric;
  v_market_vol numeric;
  v_waitlist_total bigint;
  v_waitlist_reserved bigint;
  v_waitlist_claimed bigint;
  v_waitlist_released bigint;
  v_pub_blogs bigint;
  v_draft_blogs bigint;
  v_open_jobs bigint;
  v_total_jobs bigint;
  v_draft_jobs bigint;
  v_job_apps_total bigint;
  v_job_apps_new bigint;
  v_job_apps_7d bigint;
  v_users_7d bigint;
  v_users_prev_7d bigint;
  v_waitlist_7d bigint;
  v_waitlist_prev_7d bigint;
  v_posts_7d bigint;
  v_posts_prev_7d bigint;
  v_daily_series jsonb;
  v_tier_breakdown jsonb;
  v_campus_breakdown jsonb;
BEGIN
  IF NOT private.is_kruz_admin() THEN RAISE EXCEPTION 'Admin access denied'; END IF;

  SELECT
    count(*),
    count(*) FILTER (WHERE account_tier <> 'free'),
    count(*) FILTER (WHERE account_tier IN ('org_starter', 'org_growth', 'org_scale', 'org_custom')),
    count(*) FILTER (WHERE account_tier = 'gov_school'),
    count(*) FILTER (WHERE coalesce(is_banned, false) OR account_status = 'suspended'),
    count(*) FILTER (WHERE account_status = 'restricted'),
    coalesce(sum(kz_balance), 0),
    count(*) FILTER (WHERE created_at >= now() - interval '7 days'),
    count(*) FILTER (WHERE created_at >= now() - interval '14 days' AND created_at < now() - interval '7 days')
    INTO v_total_users, v_verified_users, v_org_accounts, v_gov_accounts, v_banned_users, v_restricted_users, v_kz_supply, v_users_7d, v_users_prev_7d
    FROM public.profiles;

  SELECT
    count(*) FILTER (WHERE kind = 'pulse' AND deleted_at IS NULL AND coalesce(status, 'published') = 'published'),
    count(*) FILTER (WHERE kind = 'squad' AND deleted_at IS NULL AND coalesce(status, 'published') = 'published'),
    count(*) FILTER (WHERE kind = 'reel' AND deleted_at IS NULL AND coalesce(status, 'published') = 'published'),
    count(*) FILTER (WHERE deleted_at IS NULL AND coalesce(status, 'published') = 'published'),
    count(*) FILTER (WHERE deleted_at IS NULL AND coalesce(status, 'published') = 'published' AND created_at >= now() - interval '7 days'),
    count(*) FILTER (WHERE deleted_at IS NULL AND coalesce(status, 'published') = 'published' AND created_at >= now() - interval '14 days' AND created_at < now() - interval '7 days')
    INTO v_pulse_posts, v_squad_threads, v_reels, v_total_posts, v_posts_7d, v_posts_prev_7d
    FROM public.posts;

  SELECT count(*) INTO v_communities FROM public.communities;
  SELECT count(*) INTO v_groups FROM public.conversations WHERE kind = 'group';
  SELECT count(*) INTO v_pending_req FROM public.verification_requests WHERE status = 'pending';
  SELECT count(*) INTO v_open_reports FROM public.user_reports WHERE status = 'open';
  SELECT count(*) INTO v_open_appeals FROM public.account_appeals WHERE status IN ('pending', 'under_review');
  SELECT coalesce(sum(kz_amount), 0) INTO v_market_vol FROM public.market_trades;

  SELECT
    count(*),
    count(*) FILTER (WHERE status = 'reserved'),
    count(*) FILTER (WHERE status = 'claimed'),
    count(*) FILTER (WHERE status = 'released'),
    count(*) FILTER (WHERE created_at >= now() - interval '7 days'),
    count(*) FILTER (WHERE created_at >= now() - interval '14 days' AND created_at < now() - interval '7 days')
    INTO v_waitlist_total, v_waitlist_reserved, v_waitlist_claimed, v_waitlist_released, v_waitlist_7d, v_waitlist_prev_7d
    FROM public.waitlist_reservations;

  SELECT
    count(*) FILTER (WHERE status = 'published'),
    count(*) FILTER (WHERE status = 'draft')
    INTO v_pub_blogs, v_draft_blogs
    FROM public.website_blog_posts;

  SELECT
    count(*),
    count(*) FILTER (WHERE status = 'open'),
    count(*) FILTER (WHERE status = 'draft')
    INTO v_total_jobs, v_open_jobs, v_draft_jobs
    FROM public.job_postings;

  SELECT
    count(*) FILTER (WHERE status <> 'withdrawn'),
    count(*) FILTER (WHERE status = 'new'),
    count(*) FILTER (WHERE status <> 'withdrawn' AND created_at >= now() - interval '7 days')
    INTO v_job_apps_total, v_job_apps_new, v_job_apps_7d
    FROM public.job_applications;

  SELECT coalesce(jsonb_agg(
    jsonb_build_object(
      'date', to_char(d.day, 'YYYY-MM-DD'),
      'label', to_char(d.day, 'Mon DD'),
      'users', coalesce(u.cnt, 0),
      'waitlist', coalesce(w.cnt, 0),
      'posts', coalesce(p.cnt, 0)
    )
    ORDER BY d.day
  ), '[]'::jsonb)
  INTO v_daily_series
  FROM (
    SELECT generate_series(current_date - 29, current_date, interval '1 day')::date AS day
  ) d
  LEFT JOIN (
    SELECT created_at::date AS day, count(*)::int AS cnt FROM public.profiles WHERE created_at >= current_date - 29 GROUP BY 1
  ) u ON u.day = d.day
  LEFT JOIN (
    SELECT created_at::date AS day, count(*)::int AS cnt FROM public.waitlist_reservations WHERE created_at >= current_date - 29 GROUP BY 1
  ) w ON w.day = d.day
  LEFT JOIN (
    SELECT created_at::date AS day, count(*)::int AS cnt FROM public.posts WHERE deleted_at IS NULL AND coalesce(status, 'published') = 'published' AND created_at >= current_date - 29 GROUP BY 1
  ) p ON p.day = d.day;

  SELECT coalesce(jsonb_agg(jsonb_build_object('tier', account_tier, 'count', cnt) ORDER BY cnt DESC), '[]'::jsonb)
    INTO v_tier_breakdown
    FROM (SELECT coalesce(account_tier, 'free') AS account_tier, count(*)::int AS cnt FROM public.profiles GROUP BY 1) t;

  SELECT coalesce(jsonb_agg(jsonb_build_object('campus', campus, 'count', cnt) ORDER BY cnt DESC), '[]'::jsonb)
    INTO v_campus_breakdown
    FROM (SELECT coalesce(nullif(btrim(campus), ''), 'ALL') AS campus, count(*)::int AS cnt FROM public.profiles GROUP BY 1 ORDER BY 2 DESC LIMIT 8) c;

  RETURN jsonb_build_object(
    'users', v_total_users,
    'total_users', v_total_users,
    'verified_users', v_verified_users,
    'org_accounts', v_org_accounts,
    'gov_accounts', v_gov_accounts,
    'banned_users', v_banned_users,
    'restricted_users', v_restricted_users,
    'posts', v_total_posts,
    'total_posts', v_total_posts,
    'total_pulse_posts', v_pulse_posts,
    'total_squad_threads', v_squad_threads,
    'total_reels', v_reels,
    'communities', v_communities,
    'total_communities', v_communities,
    'groups', v_groups,
    'total_groups', v_groups,
    'pending_requests', v_pending_req,
    'pending_verifications', v_pending_req,
    'open_reports', v_open_reports,
    'open_appeals', v_open_appeals,
    'total_kz_supply', v_kz_supply,
    'market_volume_kz', v_market_vol,
    'waitlist_total', v_waitlist_total,
    'waitlist_reserved', v_waitlist_reserved,
    'waitlist_claimed', v_waitlist_claimed,
    'waitlist_released', v_waitlist_released,
    'published_blogs', v_pub_blogs,
    'draft_blogs', v_draft_blogs,
    'total_jobs', v_total_jobs,
    'open_jobs', v_open_jobs,
    'draft_jobs', v_draft_jobs,
    'job_applications_total', v_job_apps_total,
    'job_applications_new', v_job_apps_new,
    'job_applications_last_7d', v_job_apps_7d,
    'users_last_7d', v_users_7d,
    'users_prev_7d', v_users_prev_7d,
    'waitlist_last_7d', v_waitlist_7d,
    'waitlist_prev_7d', v_waitlist_prev_7d,
    'posts_last_7d', v_posts_7d,
    'posts_prev_7d', v_posts_prev_7d,
    'daily_series', v_daily_series,
    'tier_breakdown', v_tier_breakdown,
    'campus_breakdown', v_campus_breakdown,
    'settings', (SELECT to_jsonb(s) FROM public.app_settings s WHERE s.id = 1)
  );
END;
$$;

-- 8. SEED INITIAL KRUZ CAREER OPENINGS (idempotent)
INSERT INTO public.job_postings (
  slug, title, team, location, work_mode, employment_type, experience_level,
  compensation_range, summary, description_markdown, responsibilities, requirements,
  benefits, featured, status, sort_order, published_at
)
VALUES
  (
    'staff-android-compose',
    'Staff Android Engineer',
    'Mobile (Kotlin & Swift)',
    'Lagos / Remote',
    'remote',
    'Full-time',
    'Staff / 6+ yrs',
    'Competitive + Equity',
    'Own Jetpack Compose architecture, low-memory media pipelines, and multi-account push routing on Android.',
    'We are looking for a Staff Android Engineer to lead core product architecture across our native Kotlin & Jetpack Compose client. You will optimize scrolling, media decoding, and live audio Spaces for real-world Android hardware starting at 2 GB RAM.',
    '["Architect reusable Jetpack Compose screens and smooth 60fps feeds across low- and high-end devices","Own ExoPlayer/Media3 Reels pipelines, caching, and memory budgets","Maintain multi-account FCM push routing and WebRTC call notification reliability","Partner with backend and Rust engineers to share pricing and ranking logic via JNI"]'::jsonb,
    '["5+ years shipping production Android apps in Kotlin and Jetpack Compose","Deep knowledge of Android performance profiling, memory limits, and Coroutines/Flow","Experience with Media3, WebRTC, or real-time messaging architectures","Track record mentoring engineers and driving clean technical decisions"]'::jsonb,
    '["Remote-first flexibility across Lagos & WAT timezones","Equity ownership in Kruz","Device & high-speed internet stipend","Annual learning & conference budget"]'::jsonb,
    true, 'open', 10, now()
  ),
  (
    'senior-ios-swiftui',
    'Senior iOS Engineer',
    'Mobile (Kotlin & Swift)',
    'Lagos / Remote',
    'remote',
    'Full-time',
    'Senior / 4+ yrs',
    'Competitive + Equity',
    'Build SwiftUI surfaces, background Spaces playback, Dynamic Island activities, and iPad layouts.',
    'Join the mobile team shaping Kruz on iPhone and iPad. You will craft responsive SwiftUI interfaces, rock-solid CallKit/Live Activity integrations, and battery-efficient live audio Spaces.',
    '["Build and polish native SwiftUI views across Home, Squads, Reels, Spaces, and Wallet","Maintain background audio playback, CallKit ringing, and Dynamic Island activities","Ensure full adaptive layout parity across iPhone and iPad","Collaborate with design and Android teams on motion and interaction standards"]'::jsonb,
    '["4+ years building shipping iOS apps with Swift and SwiftUI","Hands-on experience with AVAudioSession, CallKit, PushKit, or Live Activities","Strong intuition for fluid gestures, animations, and accessibility","Comfort working with REST, WebSockets, and Supabase backends"]'::jsonb,
    '["Remote-first flexibility across Lagos & WAT timezones","Equity ownership in Kruz","Apple hardware & connectivity stipend","Paid time off and wellness days"]'::jsonb,
    true, 'open', 20, now()
  ),
  (
    'rust-lean-core',
    'Core Systems Engineer (Rust)',
    'Rust & Backend',
    'Remote',
    'remote',
    'Full-time',
    'Senior / 4+ yrs',
    'Competitive + Equity',
    'Develop and verify our shared Rust ranking and integer pricing engine across Android, iOS, and WebAssembly.',
    'Help evolve the deterministic Rust core that powers Kruz feed ranking, Post Market integer pricing, and cross-platform cryptographic verification on Android, iOS, and WebAssembly.',
    '["Design and maintain deterministic Rust libraries compiled to Android JNI, iOS XCFramework, and WASM","Write property tests and formal invariants for integer market math and ledger integrity","Profile hot paths for feed scoring and memory-constrained mobile runtimes","Document clean FFI boundaries with mobile and web teams"]'::jsonb,
    '["Strong production experience in Rust systems programming","Experience targeting WebAssembly, Android NDK, or Apple XCFrameworks","Solid grounding in algorithms, numeric correctness, and concurrency","Clear written communication across distributed teams"]'::jsonb,
    '["100% remote flexibility","Equity ownership in Kruz","Workstation & tooling allowance","Async-friendly engineering culture"]'::jsonb,
    false, 'open', 30, now()
  ),
  (
    'backend-payments',
    'Senior Backend Engineer, Payments',
    'Rust & Backend',
    'Lagos / Hybrid',
    'hybrid',
    'Full-time',
    'Senior / 4+ yrs',
    'Competitive + Equity',
    'Maintain real-time messaging infrastructure, hash-chained transaction ledgers, and Paystack payout settlement.',
    'Own the reliability, security, and scalability of Kruz Wallet, Paystack NGN deposits and withdrawals, creator subscriptions, and real-time backend APIs serving thousands of concurrent users.',
    '["Build idempotent Paystack webhooks, bank withdrawal settlement, and P2P transfer flows","Maintain PostgreSQL RLS security, ledger hash-chain verification, and query performance","Scale WebSocket signaling, push outbox delivery, and scheduled post workers","Lead incident response, observability, and API security hardening"]'::jsonb,
    '["4+ years building production Node.js/TypeScript or Go/Rust backends with PostgreSQL","Hands-on experience with payment processors (Paystack, Flutterwave, or Stripe) and double-entry ledgers","Strong understanding of idempotency, row-level locking, and transaction isolation","Experience operating cloud services on Railway, AWS, or Fly.io"]'::jsonb,
    '["Hybrid Lagos hub or flexible remote days","Equity ownership in Kruz","Health coverage & internet stipend","Direct ownership over core financial systems"]'::jsonb,
    true, 'open', 40, now()
  ),
  (
    'motion-brand-designer',
    'Senior Product Designer',
    'Product & Motion',
    'Lagos / Remote',
    'remote',
    'Full-time',
    'Senior / 4+ yrs',
    'Competitive + Equity',
    'Design clear, high-contrast mobile and desktop interfaces across feeds, Spaces, Squads, and creator monetization.',
    'Shape the look, feel, and motion language of Kruz across native mobile apps, web app, and brand campaigns. We value sharp editorial typography, bold restraint, and fast user flows over noisy ornament.',
    '["Own end-to-end UX/UI design from wireframes and prototypes to shipped mobile and web screens","Evolve the Kruz design system, typography scale, dark/OLED tokens, and motion curves","Design creator monetization, analytics, and community moderation flows","Collaborate closely with engineers on visual QA and launch films"]'::jsonb,
    '["Portfolio demonstrating shipped consumer mobile and/or web social products","Mastery of Figma, component systems, and high-contrast visual craft","Strong motion sensibility and attention to micro-interactions","Ability to articulate tradeoffs and iterate quickly from user feedback"]'::jsonb,
    '["Remote-first flexibility","Equity ownership in Kruz","Design tooling & hardware stipend","High creative autonomy"]'::jsonb,
    false, 'open', 50, now()
  ),
  (
    'trust-safety-lead',
    'Trust & Safety Operations Lead',
    'Trust & Safety',
    'Lagos / Remote',
    'remote',
    'Full-time',
    'Lead / 3+ yrs',
    'Competitive + Equity',
    'Run moderation operations, campus safety escalation, impersonation review, and user appeals.',
    'Lead safety operations across Nigerian campuses and creator communities. You will run escalation queues, refine enforcement policy, oversee Mask Mode accountability, and keep human appeals fair and fast.',
    '["Oversee daily moderation, impersonation review, and account appeal SLAs","Build escalation playbooks for campus safety, fraud, and harassment incidents","Coordinate with Squad administrators and law enforcement compliance when required","Translate user reports into product safety improvements with engineering"]'::jsonb,
    '["3+ years in Trust & Safety, community moderation, or risk operations at a social or fintech platform","Sound judgment handling sensitive disputes, anonymity, and fraud investigations","Strong written communication and documentation habits","Familiarity with Nigeria Data Protection Act (NDPA) and online safety norms"]'::jsonb,
    '["Remote-first flexibility","Equity ownership in Kruz","Wellness support & paid leave","Direct impact on a growing African social network"]'::jsonb,
    false, 'open', 60, now()
  )
ON CONFLICT (slug) DO NOTHING;
