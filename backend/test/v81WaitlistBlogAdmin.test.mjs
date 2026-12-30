import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const serverPath = path.join(__dirname, '..', 'src', 'server.mjs');
const supabaseClientPath = path.join(__dirname, '..', 'src', 'supabaseClient.mjs');
const migrationPath = path.join(
  __dirname,
  '..',
  '..',
  'supabase',
  'migrations',
  '20261230000005_v81_waitlist_blog_and_admin_dashboard.sql',
);

test('server.mjs registers v81 public and admin waitlist & blog CMS routes', () => {
  const src = fs.readFileSync(serverPath, 'utf8');
  for (const snippet of [
    "url.pathname === '/v1/waitlist/stats'",
    "url.pathname === '/v1/waitlist/check'",
    "url.pathname === '/v1/waitlist/reserve'",
    "url.pathname === '/v1/waitlist/lookup'",
    "url.pathname === '/v1/blog/posts'",
    "url.pathname === '/v1/blog/post'",
    "url.pathname === '/v1/admin/waitlist'",
    "url.pathname === '/v1/admin/blog'",
    "url.pathname === '/v1/admin/blog/upload-image'",
    "'admin_list_waitlist'",
    "'admin_update_waitlist_status'",
    "'admin_delete_waitlist'",
    "'admin_list_blog_posts'",
    "'admin_upsert_blog_post'",
    "'admin_delete_blog_post'",
    "'reserve_waitlist_username'",
    "'lookup_waitlist_reservation'",
    "'get_waitlist_public_stats'",
    "'list_published_blog_posts'",
    "'get_published_blog_post'",
    'uploadStorageObjectAdmin',
    'checkHandleWithDynamicNotability',
    'optionalEmail,',
    'phoneE164,',
    'readJsonBody(req, 8 * 1024 * 1024)',
  ]) {
    assert.ok(src.includes(snippet), `Missing expected backend v81 snippet: ${snippet}`);
  }
});

test('supabaseClient.mjs exports uploadStorageObjectAdmin with path traversal protection', () => {
  const src = fs.readFileSync(supabaseClientPath, 'utf8');
  assert.ok(src.includes('export async function uploadStorageObjectAdmin'));
  assert.ok(src.includes("cleanPath.includes('..')"));
  assert.ok(src.includes('/storage/v1/object/public/'));
});

test('v81 SQL enforces 1-per-email/phone uniqueness, waitlist claim guard, RLS, and admin overview key parity', () => {
  const sql = fs.readFileSync(migrationPath, 'utf8');
  for (const snippet of [
    'CREATE UNIQUE INDEX IF NOT EXISTS idx_waitlist_active_handle',
    'CREATE UNIQUE INDEX IF NOT EXISTS idx_waitlist_active_email',
    'CREATE UNIQUE INDEX IF NOT EXISTS idx_waitlist_active_phone',
    'ALTER TABLE public.waitlist_reservations ENABLE ROW LEVEL SECURITY',
    'ALTER TABLE public.website_blog_posts ENABLE ROW LEVEL SECURITY',
    'DROP FUNCTION IF EXISTS public.check_handle_availability(text)',
    "reason', 'reserved_for_you'",
    "reason', 'waitlist_reserved'",
    "reason', 'taken'",
    'private.trg_profiles_guard_waitlist_handle()',
    "'users', v_total_users",
    "'total_users', v_total_users",
    "'daily_series', v_daily_series",
    "'waitlist_total', v_waitlist_total",
    "'published_blogs', v_pub_blogs",
    'REVOKE ALL ON FUNCTION public.admin_overview() FROM PUBLIC, anon',
    'REVOKE ALL ON FUNCTION public.admin_upsert_blog_post',
  ]) {
    assert.ok(sql.includes(snippet), `Missing expected v81 SQL invariant: ${snippet}`);
  }
});
