-- v54: Backfill author_affiliated_org and author_affiliated_org_avatar_url
-- into existing shared post attachments in public.messages.

UPDATE public.messages m
SET attachment = m.attachment
  || jsonb_strip_nulls(jsonb_build_object(
       'author_affiliated_org', NULLIF(btrim(p.affiliated_org), ''),
       'author_affiliated_org_avatar_url', NULLIF(btrim(p.affiliated_org_avatar_url), '')
     ))
FROM public.profiles p
WHERE m.attachment IS NOT NULL
  AND m.attachment ->> 'kind' = 'post'
  AND NULLIF(btrim(coalesce(m.attachment ->> 'author_affiliated_org', '')), '') IS NULL
  AND lower(p.handle) = lower(regexp_replace(coalesce(m.attachment ->> 'author_handle', ''), '^@+', ''))
  AND NULLIF(btrim(coalesce(p.affiliated_org, '')), '') IS NOT NULL;
