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
  headers?: Record<string, string | string[] | undefined>;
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

let cachedBuiltIndexHtml: string | null = null;

const MINIMAL_FALLBACK_HTML =
  '<!doctype html><html lang="en"><head><meta charset="UTF-8" /><title>Kruz</title><meta name="description" content="" /><meta property="og:site_name" content="Kruz" /><meta property="og:url" content="https://kruzsocial.xyz/" /><meta property="og:title" content="Kruz" /><meta property="og:description" content="" /><meta property="og:type" content="website" /><meta property="og:image" content="https://kruzsocial.xyz/assets/og/home.png" /><meta property="og:image:secure_url" content="https://kruzsocial.xyz/assets/og/home.png" /><meta property="og:image:alt" content="Kruz" /><meta name="twitter:card" content="summary_large_image" /><meta name="twitter:title" content="Kruz" /><meta name="twitter:description" content="" /><meta name="twitter:image" content="https://kruzsocial.xyz/assets/og/home.png" /><meta name="twitter:image:alt" content="Kruz" /></head><body><div id="root"></div></body></html>';

function getHeaderValue(req: ServerlessRequest, name: string): string {
  const headers = req.headers;
  if (!headers) return '';
  const raw = headers[name] ?? headers[name.toLowerCase()];
  const value = Array.isArray(raw) ? raw[0] : raw;
  return String(value || '').split(',')[0].trim();
}

function resolveRequestOrigin(req: ServerlessRequest): string | undefined {
  const host = getHeaderValue(req, 'x-forwarded-host') || getHeaderValue(req, 'host');
  if (!host || !/^[a-z0-9.-]+(:\d+)?$/i.test(host)) return undefined;
  const protoRaw = getHeaderValue(req, 'x-forwarded-proto').toLowerCase();
  const proto = protoRaw === 'http' || protoRaw === 'https' ? protoRaw : 'https';
  return `${proto}://${host}`;
}

function isBuiltSpaHtml(html: string): boolean {
  return html.includes('<div id="root">') && !html.includes('/src/main.tsx');
}

async function loadBuiltIndexTemplate(req: ServerlessRequest): Promise<string> {
  if (cachedBuiltIndexHtml) return cachedBuiltIndexHtml;

  const distIndexPath = path.resolve(process.cwd(), 'dist', 'index.html');
  try {
    if (fs.existsSync(distIndexPath)) {
      const diskHtml = fs.readFileSync(distIndexPath, 'utf8');
      if (isBuiltSpaHtml(diskHtml)) {
        cachedBuiltIndexHtml = diskHtml;
        return diskHtml;
      }
    }
  } catch {
    // Fall through to origin fetch
  }

  const headerHost = getHeaderValue(req, 'x-forwarded-host') || getHeaderValue(req, 'host');
  const candidateHosts = Array.from(
    new Set(
      [
        headerHost,
        String(process.env.VERCEL_URL || '').trim(),
        'kruzsocial.xyz',
      ].filter((h) => h && /^[a-z0-9.-]+(:\d+)?$/i.test(h)),
    ),
  );

  for (const host of candidateHosts) {
    try {
      const protoRaw = getHeaderValue(req, 'x-forwarded-proto').toLowerCase();
      const scheme = host === headerHost && protoRaw === 'http' ? 'http' : 'https';
      const resp = await fetch(`${scheme}://${host}/index.html`, {
        signal: AbortSignal.timeout(3500),
      });
      if (resp.ok) {
        const fetchedHtml = await resp.text();
        if (isBuiltSpaHtml(fetchedHtml)) {
          cachedBuiltIndexHtml = fetchedHtml;
          return fetchedHtml;
        }
      }
    } catch {
      // Try next host
    }
  }

  return MINIMAL_FALLBACK_HTML;
}

export default async function handler(req: ServerlessRequest, res: ServerlessResponse): Promise<void> {
  const rawParam = req.query?.path;
  const pathFromQuery = Array.isArray(rawParam) ? rawParam[0] : rawParam;
  const pathname = pathFromQuery
    ? `/${String(pathFromQuery).replace(/^\/+/, '')}`
    : (req.url || '/').split('?')[0];

  const requestOrigin = resolveRequestOrigin(req);

  let html: string;
  try {
    const [meta, template] = await Promise.all([
      resolveDynamicMeta(pathname),
      loadBuiltIndexTemplate(req),
    ]);
    html = injectMetaIntoHtml(template, meta, requestOrigin);
  } catch {
    const safeMeta = resolveStaticMetaByPath(pathname);
    html = injectMetaIntoHtml(MINIMAL_FALLBACK_HTML, safeMeta, requestOrigin);
  }

  res.setHeader('Content-Type', 'text/html; charset=utf-8');
  res.setHeader('Cache-Control', 'public, s-maxage=300, stale-while-revalidate=600');
  res.status(200).send(html);
}
