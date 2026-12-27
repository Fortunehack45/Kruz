-- v34.1: Revoke explicit anon EXECUTE grants from authenticated-only v34 RPCs
-- and drop duplicate indexes already covered by idx_posts_quoted / idx_story_views_viewer.

REVOKE EXECUTE ON FUNCTION public.record_story_view(uuid) FROM anon;
REVOKE EXECUTE ON FUNCTION public.toggle_story_like(uuid) FROM anon;
REVOKE EXECUTE ON FUNCTION public.list_story_viewers(uuid) FROM anon;
REVOKE EXECUTE ON FUNCTION public.delete_own_story(uuid) FROM anon;
REVOKE EXECUTE ON FUNCTION public.toggle_comment_engagement(uuid, text) FROM anon;
REVOKE EXECUTE ON FUNCTION public.list_bookmarked_comments(integer) FROM anon;

GRANT EXECUTE ON FUNCTION public.record_story_view(uuid) TO authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.toggle_story_like(uuid) TO authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.list_story_viewers(uuid) TO authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.delete_own_story(uuid) TO authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.toggle_comment_engagement(uuid, text) TO authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.list_bookmarked_comments(integer) TO authenticated, service_role;

DROP INDEX IF EXISTS public.posts_quoted_post_id_idx;
DROP INDEX IF EXISTS public.story_views_viewer_id_idx;
