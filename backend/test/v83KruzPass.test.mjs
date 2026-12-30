import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const serverPath = path.join(__dirname, '..', 'src', 'server.mjs');
const supabasePath = path.join(__dirname, '..', 'src', 'supabaseClient.mjs');
const ogPath = path.join(__dirname, '..', 'src', 'ogRenderer.mjs');
const migrationPath = path.join(
  __dirname,
  '..',
  '..',
  'supabase',
  'migrations',
  '20261230000007_v83_kruz_pass_and_org_square_frame.sql',
);

test('v83 migration enforces pass_finish, org-only square frame, and resolve_kruz_pass RPC', () => {
  const sql = fs.readFileSync(migrationPath, 'utf8');
  assert.ok(sql.includes('ADD COLUMN IF NOT EXISTS pass_finish text NOT NULL DEFAULT \'flame\''));
  assert.ok(sql.includes('profiles_pass_finish_check'));
  assert.ok(sql.includes('profiles_avatar_shape_org_only_check'));
  assert.ok(sql.includes('idx_profiles_kruz_pass_code'));
  assert.ok(sql.includes('CREATE OR REPLACE FUNCTION public.resolve_kruz_pass(p_code text)'));
  assert.ok(sql.includes('SECURITY INVOKER'));
  assert.ok(sql.includes('GRANT EXECUTE ON FUNCTION public.resolve_kruz_pass(text) TO anon, authenticated'));

  // Trigger must enforce avatar_shape AFTER non-admin account_tier restoration
  const tierRestoreIdx = sql.indexOf('NEW.account_tier := OLD.account_tier;');
  const shapeGuardIdx = sql.indexOf('-- Enforce org-only square profile frame AFTER account_tier is finalized');
  assert.ok(tierRestoreIdx > 0 && shapeGuardIdx > tierRestoreIdx, 'avatar_shape must be enforced after account_tier is finalized');
});

test('backend routes and supabaseClient enforce org-only square frame and pass_finish', () => {
  const serverSrc = fs.readFileSync(serverPath, 'utf8');
  assert.ok(serverSrc.includes('pass_finish: body.passFinish ?? body.pass_finish'));
  assert.ok(serverSrc.includes('/^\\/v1\\/pass\\/([^/]+)$/'));
  assert.ok(serverSrc.includes('resolveKruzPass(decodedCode)'));

  const clientSrc = fs.readFileSync(supabasePath, 'utf8');
  assert.ok(clientSrc.includes('pass_finish,followers_count'));
  assert.ok(clientSrc.includes("if (fields.avatar_shape === 'square')"));
  assert.ok(clientSrc.includes("Square profile frame is only available for organization accounts"));
  assert.ok(clientSrc.includes("fields.pass_finish === 'flame' || fields.pass_finish === 'obsidian' || fields.pass_finish === 'chalk'"));
  assert.ok(clientSrc.includes('export async function resolveKruzPass(code)'));
});

test('ogRenderer honors avatar_shape and gates affiliate badge on verified accounts', () => {
  const ogSrc = fs.readFileSync(ogPath, 'utf8');
  assert.ok(ogSrc.includes("isSquare: isOrg && String(author.avatar_shape || 'circle').toLowerCase() === 'square'"));
  assert.ok(ogSrc.includes("isSquare: isOrg && String(profile.avatar_shape || 'circle').toLowerCase() === 'square'"));
  assert.ok(!/isSquare:\s*isOrg\s*,/.test(ogSrc), 'Found leftover forced isSquare: isOrg');
  assert.ok(ogSrc.includes("hasSeal && affUri ? renderAffiliateBadgeSvg('post-aff'"));
  assert.ok(ogSrc.includes("hasSeal && affUri ? renderAffiliateBadgeSvg('prof-aff'"));
});

test('v84 migration enforces Premium+ affiliation and single-org uniqueness', () => {
  const v84Path = path.join(
    __dirname,
    '..',
    '..',
    'supabase',
    'migrations',
    '20261230000008_v84_affiliate_badge_rules.sql',
  );
  const sql = fs.readFileSync(v84Path, 'utf8');
  assert.ok(sql.includes('profiles_affiliate_requires_premium_check'));
  assert.ok(sql.includes('uq_org_affiliations_one_accepted_per_member'));
  assert.ok(sql.includes('WHERE status = \'accepted\''));
  assert.ok(sql.includes('Only Premium or higher accounts can receive an affiliate badge'));
  assert.ok(sql.includes('public.leave_org_affiliation()'));
  assert.ok(sql.includes('trg_cleanup_cleared_org_affiliations'));
});
