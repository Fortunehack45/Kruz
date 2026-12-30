-- v88: Defense-in-depth RLS on private.kruz_runtime_config
-- Sole runtime reader is private.dispatch_push_outbox_webhook() (SECURITY DEFINER, owned by postgres).
-- No policies are added for anon/authenticated, denying all client access while postgres bypasses RLS.

REVOKE ALL ON TABLE private.kruz_runtime_config FROM PUBLIC, anon, authenticated;
ALTER TABLE private.kruz_runtime_config ENABLE ROW LEVEL SECURITY;
