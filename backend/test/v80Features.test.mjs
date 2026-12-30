import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const serverPath = path.join(__dirname, '..', 'src', 'server.mjs');
const migrationPath = path.join(
  __dirname,
  '..',
  '..',
  'supabase',
  'migrations',
  '20261230000004_v80_replies_analytics_and_community_flairs.sql',
);

test('server.mjs registers v80 analytics, profile replies, and community flair routes', () => {
  const src = fs.readFileSync(serverPath, 'utf8');
  for (const snippet of [
    "url.pathname === '/v1/analytics/post'",
    "'fetch_post_analytics'",
    "url.pathname === '/v1/analytics/event'",
    "'record_post_analytics_event'",
    "url.pathname === '/v1/profile/replies'",
    "'list_profile_replies'",
    "url.pathname === '/v1/communities/flairs'",
    "'list_community_flairs'",
    "'create_community_flair'",
    "'update_community_flair'",
    "'delete_community_flair'",
    "url.pathname === '/v1/communities/flair-settings'",
    "'set_community_flair_settings'",
  ]) {
    assert.ok(src.includes(snippet), `Missing expected backend route snippet: ${snippet}`);
  }
});

test('v80 SQL enforces owner-only post analytics, mod-only flairs, and RLS', () => {
  const sql = fs.readFileSync(migrationPath, 'utf8');
  assert.ok(sql.includes("v_post.author_id <> v_uid"));
  assert.ok(sql.includes("v_flair.mod_only AND NOT v_is_mod"));
  assert.ok(sql.includes("ALTER TABLE public.post_analytics_events ENABLE ROW LEVEL SECURITY"));
  assert.ok(sql.includes("ALTER TABLE public.community_flairs ENABLE ROW LEVEL SECURITY"));
  assert.ok(sql.includes("GRANT EXECUTE ON FUNCTION public.fetch_post_analytics(uuid) TO authenticated"));
  assert.ok(sql.includes("REVOKE ALL ON FUNCTION public.fetch_post_analytics(uuid) FROM PUBLIC, anon"));
  assert.ok(sql.includes("private.seed_default_community_flairs"));
});
