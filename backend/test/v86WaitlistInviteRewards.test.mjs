import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const rootDir = path.join(__dirname, '..', '..');
const migrationPath = path.join(rootDir, 'supabase', 'migrations', '20261230000010_v86_waitlist_invite_rewards.sql');
const serverPath = path.join(rootDir, 'backend', 'src', 'server.mjs');
const apiPath = path.join(rootDir, 'website', 'src', 'services', 'kruzWebsiteApi.ts');
const cardPath = path.join(rootDir, 'website', 'src', 'components', 'WaitlistPassCard.tsx');

test('v86 SQL enforces unlimited invites, NO money/wallet payout, and 1 mo free Premium ONLY at 10+ signups at launch', () => {
  const sql = fs.readFileSync(migrationPath, 'utf8');
  for (const snippet of [
    'DROP INDEX IF EXISTS public.idx_waitlist_referral_code_upper',
    'CHECK (qualified_invites_count >= 0)',
    'CREATE OR REPLACE FUNCTION private.grant_waitlist_free_premium(',
    'IF NOT FOUND OR coalesce(v_row.qualified_invites_count, 0) < 10 OR coalesce(v_row.free_premium_granted, false) THEN',
    "VALUES (\n      p_user_id, 'premium', 'active', now(), now() + interval '30 days'",
    'CREATE OR REPLACE FUNCTION private.record_waitlist_invite_claim(',
    'CREATE OR REPLACE FUNCTION public.get_waitlist_invite_progress(p_code text)',
    'CREATE OR REPLACE FUNCTION public.get_my_referral_summary()',
    'AFTER INSERT OR UPDATE OF handle ON public.profiles',
    'REVOKE ALL ON FUNCTION public.get_my_referral_summary() FROM PUBLIC, anon;',
  ]) {
    assert.ok(sql.includes(snippet), `Missing v86 SQL invariant: ${snippet}`);
  }
  assert.ok(!sql.includes("'referral_reward'"), 'Must not insert cash referral_reward ledger entries');
  assert.ok(!sql.includes('10000'), 'Must not credit 100 naira (10000 kobo)');
  assert.ok(!sql.includes('qualified_invites_count <= 10'), 'Must allow unlimited invites');
  assert.ok(!sql.includes("'premium_pro', 'active'"), 'Must grant Kruz Premium (premium), not premium_pro');
});

test('backend routes, website API, and WaitlistPassCard reflect Premium-only unlimited invites', () => {
  const srv = fs.readFileSync(serverPath, 'utf8');
  assert.ok(srv.includes('/^\\/v1\\/waitlist\\/invite\\/([^/]+)$/'));
  assert.ok(srv.includes("'get_waitlist_invite_progress'"));
  assert.ok(srv.includes("url.pathname === '/v1/referrals/me'"));
  assert.ok(srv.includes("'get_my_referral_summary'"));

  const api = fs.readFileSync(apiPath, 'utf8');
  assert.ok(api.includes('premium_goal: number'));
  assert.ok(!api.includes('reward_per_invite_naira'), 'Website API must not include cash reward field');

  const card = fs.readFileSync(cardPath, 'utf8');
  assert.ok(!/₦|naira/i.test(card), 'WaitlistPassCard must not mention money/naira');
  assert.ok(!/campus/i.test(card), 'WaitlistPassCard must not mention school/campus');
  assert.ok(!/fullName|initials/i.test(card), 'WaitlistPassCard must not display personal full name or initials');
  assert.ok(card.includes('INVITE CODE'));
  assert.ok(card.includes('1 mo free Premium'));
});
