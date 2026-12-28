-- v64_post_threads: Real X-style multi-post threads stored as linked public.posts rows
-- Separate from post_comments so thread continuations are real posts with independent
-- media, likes, replies, reposts, bookmarks, and quotes.

ALTER TABLE public.posts
  ADD COLUMN IF NOT EXISTS thread_root_id uuid REFERENCES public.posts(id) ON DELETE CASCADE,
  ADD COLUMN IF NOT EXISTS thread_position integer NOT NULL DEFAULT 0;

CREATE INDEX IF NOT EXISTS idx_posts_thread_root
  ON public.posts (thread_root_id, thread_position ASC, created_at ASC)
  WHERE thread_root_id IS NOT NULL;
