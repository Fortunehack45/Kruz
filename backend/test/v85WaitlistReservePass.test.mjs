import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const rootDir = path.join(__dirname, '..', '..');
const migrationPath = path.join(rootDir, 'supabase', 'migrations', '20261230000009_v85_waitlist_reserve_pass.sql');
const serverPath = path.join(rootDir, 'backend', 'src', 'server.mjs');
const cardPath = path.join(rootDir, 'website', 'src', 'components', 'WaitlistPassCard.tsx');
const sectionPath = path.join(rootDir, 'website', 'src', 'components', 'WaitlistSection.tsx');
const apiPath = path.join(rootDir, 'website', 'src', 'services', 'kruzWebsiteApi.ts');

test('v85 SQL adds pass_finish persistence, barcode resolver, and signup finish carryover', () => {
  const sql = fs.readFileSync(migrationPath, 'utf8');
  for (const snippet of [
    "ADD COLUMN IF NOT EXISTS pass_finish text NOT NULL DEFAULT 'flame'",
    'waitlist_reservations_pass_finish_check',
    'idx_waitlist_referral_code_upper',
    'DROP FUNCTION IF EXISTS public.reserve_waitlist_username(text, text, text, text, text, text)',
    "p_pass_finish text DEFAULT 'flame'::text",
    'CREATE OR REPLACE FUNCTION public.update_waitlist_pass_finish(',
    'CREATE OR REPLACE FUNCTION public.resolve_waitlist_pass(p_code text)',
    "'pass_finish', CASE WHEN v_row.pass_finish IN ('flame', 'obsidian', 'chalk') THEN v_row.pass_finish ELSE 'flame' END",
    'NEW.pass_finish := v_res.pass_finish;',
    'GRANT EXECUTE ON FUNCTION public.update_waitlist_pass_finish(text, text, text) TO anon, authenticated',
    'GRANT EXECUTE ON FUNCTION public.resolve_waitlist_pass(text) TO anon, authenticated',
  ]) {
    assert.ok(sql.includes(snippet), `Missing v85 SQL snippet: ${snippet}`);
  }
  // resolve_waitlist_pass must never expose PII (email, phone, full_name, campus)
  const resolveStart = sql.indexOf('CREATE OR REPLACE FUNCTION public.resolve_waitlist_pass');
  const resolveEnd = sql.indexOf('REVOKE ALL ON FUNCTION public.resolve_waitlist_pass', resolveStart);
  const resolveBody = sql.slice(resolveStart, resolveEnd);
  assert.ok(!resolveBody.includes("'email'"), 'resolve_waitlist_pass must not leak email');
  assert.ok(!resolveBody.includes("'phone'"), 'resolve_waitlist_pass must not leak phone');
  assert.ok(!resolveBody.includes("'campus'"), 'resolve_waitlist_pass must not leak campus/school');
  assert.ok(!resolveBody.includes("'full_name'"), 'resolve_waitlist_pass must not leak full_name');
});

test('backend server exposes pass_finish reserve, update, and public barcode resolver routes', () => {
  const src = fs.readFileSync(serverPath, 'utf8');
  assert.ok(src.includes('p_pass_finish: passFinish'));
  assert.ok(src.includes("req.method === 'PATCH' && url.pathname === '/v1/waitlist/pass-finish'"));
  assert.ok(src.includes("'update_waitlist_pass_finish'"));
  assert.ok(src.includes('/^\\/v1\\/waitlist\\/pass\\/([^/]+)$/'));
  assert.ok(src.includes("'resolve_waitlist_pass'"));
});

test('WaitlistPassCard has zero school/campus references and persists pass finish changes', () => {
  const cardSrc = fs.readFileSync(cardPath, 'utf8');
  assert.ok(!/campus/i.test(cardSrc), 'WaitlistPassCard.tsx must not contain school/campus text or props');
  assert.ok(!/FUTA/i.test(cardSrc), 'WaitlistPassCard.tsx must not reference any school name');
  assert.ok(cardSrc.includes('onFinishChange'));
  assert.ok(cardSrc.includes('initialFinish'));

  const sectionSrc = fs.readFileSync(sectionPath, 'utf8');
  assert.ok(sectionSrc.includes('updateWaitlistPassFinish'));
  assert.ok(sectionSrc.includes('onFinishChange='));

  const apiSrc = fs.readFileSync(apiPath, 'utf8');
  assert.ok(apiSrc.includes('export async function updateWaitlistPassFinish'));
  assert.ok(apiSrc.includes('export async function resolveWaitlistPass'));
  assert.ok(apiSrc.includes('p_pass_finish: finish'));
});
