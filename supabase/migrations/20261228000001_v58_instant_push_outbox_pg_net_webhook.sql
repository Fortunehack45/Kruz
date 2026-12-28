-- v58 (local sync): Instant push_outbox dispatch via pg_net webhook
-- Secrets and deployment URLs are stored in private.kruz_runtime_config at runtime (never hardcoded in migrations).

CREATE SCHEMA IF NOT EXISTS private;
CREATE EXTENSION IF NOT EXISTS pg_net WITH SCHEMA extensions;

CREATE TABLE IF NOT EXISTS private.kruz_runtime_config (
  key text PRIMARY KEY,
  value text NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now()
);

REVOKE ALL ON TABLE private.kruz_runtime_config FROM PUBLIC, anon, authenticated;

CREATE OR REPLACE FUNCTION private.dispatch_push_outbox_webhook()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_url text;
  v_secret text;
BEGIN
  SELECT value INTO v_url FROM private.kruz_runtime_config WHERE key = 'push_dispatch_url';
  SELECT value INTO v_secret FROM private.kruz_runtime_config WHERE key = 'push_webhook_secret';
  IF v_url IS NOT NULL AND length(trim(v_url)) > 0 THEN
    PERFORM net.http_post(
      url := v_url,
      headers := jsonb_build_object(
        'Content-Type', 'application/json',
        'x-kruz-webhook-secret', coalesce(v_secret, '')
      ),
      body := jsonb_build_object(
        'id', NEW.id,
        'user_id', NEW.user_id,
        'kind', NEW.kind
      )
    );
  END IF;
  RETURN NEW;
EXCEPTION WHEN OTHERS THEN
  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_push_outbox_instant_dispatch ON public.push_outbox;
CREATE TRIGGER trg_push_outbox_instant_dispatch
  AFTER INSERT ON public.push_outbox
  FOR EACH ROW EXECUTE FUNCTION private.dispatch_push_outbox_webhook();
