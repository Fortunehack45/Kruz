-- ============================================================================
-- v112: Expose stories.text_offset_x and stories.text_offset_y in v_active_stories
--       Preserves all existing columns from v104 in exact order.
-- ============================================================================

CREATE OR REPLACE VIEW public.v_active_stories AS
SELECT
  s.id,
  s.author_id,
  s.slide_type,
  s.media_url,
  s.caption,
  s.text_overlay,
  s.text_style,
  s.location_label,
  s.location_style,
  s.location_offset_x,
  s.location_offset_y,
  s.music_tag,
  s.is_close_friends,
  s.expires_at,
  s.created_at,
  p.handle,
  p.display_name,
  p.avatar_url,
  p.account_tier,
  p.affiliated_org,
  p.avatar_shape,
  p.affiliated_org_avatar_url,
  p.campus,
  (SELECT count(*)::integer FROM public.story_views sv WHERE sv.story_id = s.id AND sv.viewer_id <> s.author_id) AS views_count,
  (SELECT count(*)::integer FROM public.story_views sv WHERE sv.story_id = s.id AND sv.liked = true) AS likes_count,
  s.bg_hex_start,
  s.bg_hex_end,
  s.media_fit,
  s.shared_post,
  s.stickers_json,
  s.filter_id,
  s.draw_overlay_url,
  s.text_offset_x,
  s.text_offset_y
FROM public.stories s
JOIN public.profiles p ON p.id = s.author_id
WHERE s.expires_at > now();

ALTER VIEW public.v_active_stories SET (security_invoker = true);
GRANT SELECT ON public.v_active_stories TO anon, authenticated;
