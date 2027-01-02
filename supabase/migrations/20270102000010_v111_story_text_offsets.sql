-- v111: Persist custom Story text overlay positions (text_offset_x, text_offset_y)
ALTER TABLE public.stories
  ADD COLUMN IF NOT EXISTS text_offset_x double precision NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS text_offset_y double precision NOT NULL DEFAULT 0;
