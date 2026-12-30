import fs from 'node:fs';
import path from 'node:path';
import {
  injectMetaIntoHtml,
  resolveStaticMetaByPath,
  type PageMetaEntry,
} from '../src/data/pageMeta.ts';

interface ServerlessRequest {
  url?: string;
  query?: Record<string, string | string[] | undefined>;
}

interface ServerlessResponse {
  status(code: number): ServerlessResponse;
  setHeader(name: string, value: string): void;
  send(body: string): void;
}

const SUPABASE_URL = (
  process.env.VITE_SUPABASE_URL ||
  process.env.SUPABASE_URL ||
  'https://zdtajtdueppkadhjqvgb.supabase.co'
).replace(/\/+$/, '');

const SUPABASE_KEY =
  process.env.VITE_SUPABASE_PUBLISHABLE_KEY ||
  process.env.SUPABASE_PUBLISHABLE_KEY ||
  process.env.VITE_SUPABASE_ANON_KEY ||
  'sb_publishable_yNtK77eGmAlp2Nr9J-BkzQ_8wnADAHy';

async function resolveDynamicMeta(pathname: string): Promise<PageMetaEntry> {
  const clean = String(pathname || '').replace(/^\/+|\/+$/g, '');
  const base = resolveStaticMetaByPath(clean);

  if (clean.toLowerCase().startsWith('blog/')) {
    const slug = decodeURIComponent(clean.slice(5)).trim();
    if (slug) {
      try {
        const res = await fetch(`${SUPABASE_URL}/rest/v1/rpc/get_published_blog_post`, {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            apikey: SUPABASE_KEY,
            Authorization: `Bearer ${SUPABASE_KEY}`,
          },
          body: JSON.stringify({ p_slug: slug }),
          signal: AbortSignal.timeout(4000),
        });
        const data = (await res.json().catch(() => null)) as { ok?: boolean; post?: Record<string, any> } | null;
        if (res.ok && data?.ok && data.post) {
          const p = data.post;
          return {
            title: `${String(p.title || 'Article')} — Kruz Blog`,
            description: String(p.meta_description || p.excerpt || base.description).slice(0, 220),
            path: `/blog/${encodeURIComponent(slug)}`,
            image:
              typeof p.cover_image_url === 'string' && /^https?:\/\//i.test(p.cover_image_url)
                ? p.cover_image_url
                : base.image,
            alt: String(p.title || base.alt),
            type: 'article',
          };
        }
      } catch {
        // Fallback to blog meta
      }
    }
  }

  if (clean.toLowerCase().startsWith('careers/')) {
    const slug = decodeURIComponent(clean.slice(8)).trim();
    if (slug) {
      try {
        const res = await fetch(`${SUPABASE_URL}/rest/v1/rpc/get_open_job_posting`, {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            apikey: SUPABASE_KEY,
            Authorization: `Bearer ${SUPABASE_KEY}`,
          },
          body: JSON.stringify({ p_slug: slug }),
          signal: AbortSignal.timeout(4000),
        });
        const data = (await res.json().catch(() => null)) as { ok?: boolean; job?: Record<string, any> } | null;
        if (res.ok && data?.ok && data.job) {
          const j = data.job;
          return {
            title: `${String(j.title || 'Open Role')} (${String(j.location || 'Remote')}) — Kruz Careers`,
            description: String(j.summary || base.description).slice(0, 220),
            path: `/careers/${encodeURIComponent(slug)}`,
            image: '/assets/og/careers.png',
            alt: `${String(j.title || 'Open Role')} at Kruz`,
            type: 'website',
          };
        }
      } catch {
        // Fallback to careers meta
      }
    }
  }

  return base;
}

function readIndexTemplate(): string {
  const candidates = [
    path.resolve(process.cwd(), 'dist', 'index.html'),
    path.resolve(process.cwd(), 'index.html'),
  ];
  for (const p of candidates) {
    if (fs.existsSync(p)) {
      return fs.readFileSync(p, 'utf8');
    }
  }
  return '<!doctype html><html><head><title>Kruz</title></head><body><div id="root"></div></body></html>';
}

export default async function handler(req: ServerlessRequest, res: ServerlessResponse): Promise<void> {
  const rawParam = req.query?.path;
  const pathFromQuery = Array.isArray(rawParam) ? rawParam[0] : rawParam;
  const pathname = pathFromQuery
    ? `/${String(pathFromQuery).replace(/^\/+/, '')}`
    : (req.url || '/').split('?')[0];

  const meta = await resolveDynamicMeta(pathname);
  const html = injectMetaIntoHtml(readIndexTemplate(), meta);

  res.setHeader('Content-Type', 'text/html; charset=utf-8');
  res.setHeader('Cache-Control', 'public, s-maxage=300, stale-while-revalidate=600');
  res.status(200).send(html);
}
