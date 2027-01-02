-- v113: Expand allowed audio MIME types on kruz-media so voice notes recorded
-- on Android, iOS, and Web browsers (AAC/M4A/WAV/3GPP/WebM/Opus/OGG) never fail upload.

UPDATE storage.buckets
SET allowed_mime_types = (
  SELECT ARRAY(
    SELECT DISTINCT m
    FROM unnest(
      COALESCE(allowed_mime_types, ARRAY[]::text[]) ||
      ARRAY[
        'audio/mpeg',
        'audio/mp4',
        'audio/webm',
        'audio/ogg',
        'audio/aac',
        'audio/x-m4a',
        'audio/mp4a-latm',
        'audio/wav',
        'audio/3gpp'
      ]
    ) AS m
    ORDER BY m
  )
)
WHERE id = 'kruz-media';
