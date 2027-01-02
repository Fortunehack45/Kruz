-- v110: Per-user persistent search history (global, gif, emoji, people, squads, reels)
--       + WhatsApp-style chronological chat inbox ordering (last_message_at + pinned_at)

-- ─── Part A: Per-User Search History ─────────────────────────────────────────
CREATE TABLE IF NOT EXISTS public.user_search_history (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  scope text NOT NULL DEFAULT 'global'
    CHECK (scope IN ('global', 'gif', 'emoji', 'people', 'squads', 'reels')),
  query text NOT NULL
    CHECK (length(btrim(query)) BETWEEN 1 AND 120),
  query_normalized text NOT NULL,
  result_type text NOT NULL DEFAULT 'query'
    CHECK (result_type IN ('query', 'profile', 'squad', 'hashtag', 'gif')),
  target_handle text,
  target_label text,
  target_avatar_url text,
  search_count int NOT NULL DEFAULT 1,
  last_searched_at timestamptz NOT NULL DEFAULT now(),
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (user_id, scope, query_normalized)
);

CREATE INDEX IF NOT EXISTS idx_user_search_history_user_scope_recent
  ON public.user_search_history (user_id, scope, last_searched_at DESC);

ALTER TABLE public.user_search_history ENABLE ROW LEVEL SECURITY;

REVOKE ALL ON public.user_search_history FROM PUBLIC, anon;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.user_search_history TO authenticated;

DROP POLICY IF EXISTS "user_search_history_select_own" ON public.user_search_history;
CREATE POLICY "user_search_history_select_own"
  ON public.user_search_history FOR SELECT
  TO authenticated
  USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "user_search_history_insert_own" ON public.user_search_history;
CREATE POLICY "user_search_history_insert_own"
  ON public.user_search_history FOR INSERT
  TO authenticated
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "user_search_history_update_own" ON public.user_search_history;
CREATE POLICY "user_search_history_update_own"
  ON public.user_search_history FOR UPDATE
  TO authenticated
  USING ((SELECT auth.uid()) = user_id)
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "user_search_history_delete_own" ON public.user_search_history;
CREATE POLICY "user_search_history_delete_own"
  ON public.user_search_history FOR DELETE
  TO authenticated
  USING ((SELECT auth.uid()) = user_id);

CREATE OR REPLACE FUNCTION public.get_user_search_history(
  p_scope text DEFAULT 'global',
  p_limit int DEFAULT 20
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
DECLARE
  v_uid uuid := auth.uid();
  v_scope text := lower(btrim(COALESCE(p_scope, 'global')));
  v_lim int := LEAST(40, GREATEST(1, COALESCE(p_limit, 20)));
  v_rows jsonb := '[]'::jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RETURN '[]'::jsonb;
  END IF;
  IF v_scope NOT IN ('global', 'gif', 'emoji', 'people', 'squads', 'reels') THEN
    v_scope := 'global';
  END IF;

  SELECT COALESCE(jsonb_agg(to_jsonb(r) ORDER BY r.last_searched_at DESC), '[]'::jsonb)
  INTO v_rows
  FROM (
    SELECT
      id,
      scope,
      query,
      result_type,
      target_handle,
      target_label,
      target_avatar_url,
      search_count,
      last_searched_at
    FROM public.user_search_history
    WHERE user_id = v_uid
      AND scope = v_scope
    ORDER BY last_searched_at DESC
    LIMIT v_lim
  ) r;

  RETURN v_rows;
END;
$function$;

REVOKE ALL ON FUNCTION public.get_user_search_history(text, int) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_user_search_history(text, int) TO authenticated;

CREATE OR REPLACE FUNCTION public.record_user_search(
  p_query text,
  p_scope text DEFAULT 'global',
  p_result_type text DEFAULT 'query',
  p_target_handle text DEFAULT NULL,
  p_target_label text DEFAULT NULL,
  p_target_avatar_url text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
DECLARE
  v_uid uuid := auth.uid();
  v_scope text := lower(btrim(COALESCE(p_scope, 'global')));
  v_rtype text := lower(btrim(COALESCE(p_result_type, 'query')));
  v_clean text := left(regexp_replace(btrim(COALESCE(p_query, '')), '\s+', ' ', 'g'), 120);
  v_norm text;
  v_row public.user_search_history%ROWTYPE;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  IF v_scope NOT IN ('global', 'gif', 'emoji', 'people', 'squads', 'reels') THEN
    v_scope := 'global';
  END IF;
  IF v_rtype NOT IN ('query', 'profile', 'squad', 'hashtag', 'gif') THEN
    v_rtype := 'query';
  END IF;
  IF length(v_clean) < 1 THEN
    RETURN NULL;
  END IF;

  v_norm := lower(v_clean);
  IF v_rtype = 'profile' AND NULLIF(btrim(COALESCE(p_target_handle, '')), '') IS NOT NULL THEN
    v_norm := 'profile:' || lower(ltrim(btrim(p_target_handle), '@'));
  ELSIF v_rtype = 'squad' AND NULLIF(btrim(COALESCE(p_target_handle, '')), '') IS NOT NULL THEN
    v_norm := 'squad:' || lower(btrim(p_target_handle));
  END IF;

  INSERT INTO public.user_search_history (
    user_id,
    scope,
    query,
    query_normalized,
    result_type,
    target_handle,
    target_label,
    target_avatar_url,
    search_count,
    last_searched_at
  ) VALUES (
    v_uid,
    v_scope,
    v_clean,
    v_norm,
    v_rtype,
    NULLIF(btrim(COALESCE(p_target_handle, '')), ''),
    NULLIF(btrim(COALESCE(p_target_label, '')), ''),
    NULLIF(btrim(COALESCE(p_target_avatar_url, '')), ''),
    1,
    now()
  )
  ON CONFLICT (user_id, scope, query_normalized) DO UPDATE SET
    query = EXCLUDED.query,
    result_type = EXCLUDED.result_type,
    target_handle = COALESCE(EXCLUDED.target_handle, public.user_search_history.target_handle),
    target_label = COALESCE(EXCLUDED.target_label, public.user_search_history.target_label),
    target_avatar_url = COALESCE(EXCLUDED.target_avatar_url, public.user_search_history.target_avatar_url),
    search_count = public.user_search_history.search_count + 1,
    last_searched_at = now()
  RETURNING * INTO v_row;

  -- Prune entries beyond top 40 most recent per user & scope
  DELETE FROM public.user_search_history h
  WHERE h.user_id = v_uid
    AND h.scope = v_scope
    AND h.id IN (
      SELECT id
      FROM public.user_search_history
      WHERE user_id = v_uid
        AND scope = v_scope
      ORDER BY last_searched_at DESC
      OFFSET 40
    );

  RETURN jsonb_build_object(
    'id', v_row.id,
    'scope', v_row.scope,
    'query', v_row.query,
    'result_type', v_row.result_type,
    'target_handle', v_row.target_handle,
    'target_label', v_row.target_label,
    'target_avatar_url', v_row.target_avatar_url,
    'search_count', v_row.search_count,
    'last_searched_at', v_row.last_searched_at
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.record_user_search(text, text, text, text, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.record_user_search(text, text, text, text, text, text) TO authenticated;

CREATE OR REPLACE FUNCTION public.delete_user_search_item(p_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
DECLARE
  v_uid uuid := auth.uid();
  v_deleted uuid;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  DELETE FROM public.user_search_history
  WHERE id = p_id AND user_id = v_uid
  RETURNING id INTO v_deleted;
  RETURN jsonb_build_object('ok', v_deleted IS NOT NULL, 'id', v_deleted);
END;
$function$;

REVOKE ALL ON FUNCTION public.delete_user_search_item(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.delete_user_search_item(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.clear_user_search_history(p_scope text DEFAULT 'global')
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
DECLARE
  v_uid uuid := auth.uid();
  v_scope text := lower(btrim(COALESCE(p_scope, 'global')));
  v_cnt int := 0;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;
  IF v_scope = 'all' THEN
    DELETE FROM public.user_search_history WHERE user_id = v_uid;
  ELSE
    IF v_scope NOT IN ('global', 'gif', 'emoji', 'people', 'squads', 'reels') THEN
      v_scope := 'global';
    END IF;
    DELETE FROM public.user_search_history WHERE user_id = v_uid AND scope = v_scope;
  END IF;
  GET DIAGNOSTICS v_cnt = ROW_COUNT;
  RETURN jsonb_build_object('ok', true, 'deleted', v_cnt);
END;
$function$;

REVOKE ALL ON FUNCTION public.clear_user_search_history(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.clear_user_search_history(text) TO authenticated;

-- ─── Part B: WhatsApp-Style Chat Inbox Chronological Activity Tracking ───────
ALTER TABLE public.conversations
  ADD COLUMN IF NOT EXISTS last_message_at timestamptz;

UPDATE public.conversations c
SET last_message_at = COALESCE(
  (SELECT MAX(m.created_at) FROM public.messages m WHERE m.conversation_id = c.id),
  c.updated_at,
  c.created_at,
  now()
)
WHERE c.last_message_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_conversations_last_message_at
  ON public.conversations (last_message_at DESC NULLS LAST);

ALTER TABLE public.conversation_members
  ADD COLUMN IF NOT EXISTS pinned_at timestamptz;

UPDATE public.conversation_members
SET pinned_at = now()
WHERE pinned = true AND pinned_at IS NULL;

CREATE OR REPLACE FUNCTION public.trg_bump_conversation_last_message_at()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
BEGIN
  UPDATE public.conversations
  SET
    last_message_at = GREATEST(COALESCE(last_message_at, NEW.created_at), NEW.created_at),
    updated_at = GREATEST(COALESCE(updated_at, NEW.created_at), NEW.created_at)
  WHERE id = NEW.conversation_id;
  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_messages_bump_conv_last_message_at ON public.messages;
CREATE TRIGGER trg_messages_bump_conv_last_message_at
  AFTER INSERT ON public.messages
  FOR EACH ROW
  EXECUTE FUNCTION public.trg_bump_conversation_last_message_at();

CREATE OR REPLACE FUNCTION public.trg_sync_conversation_member_pinned_at()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
BEGIN
  IF NEW.pinned IS TRUE THEN
    NEW.pinned_at := COALESCE(OLD.pinned_at, NEW.pinned_at, now());
  ELSE
    NEW.pinned_at := NULL;
  END IF;
  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_conv_members_sync_pinned_at ON public.conversation_members;
CREATE TRIGGER trg_conv_members_sync_pinned_at
  BEFORE UPDATE OF pinned ON public.conversation_members
  FOR EACH ROW
  EXECUTE FUNCTION public.trg_sync_conversation_member_pinned_at();
