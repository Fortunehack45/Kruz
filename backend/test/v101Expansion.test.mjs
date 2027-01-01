import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { buildPasswordResetHtml } from '../src/mailer.mjs';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '../..');

test('mailer builds clean Kruz-branded password reset HTML with escaped values', () => {
  const html = buildPasswordResetHtml({
    resetUrl: 'https://app.kruzsocial.xyz?reset_password=1&token=abc',
    handle: 'kruz<test>',
  });
  assert.match(html, /KRUZ/);
  assert.match(html, /#FF4F04/);
  assert.match(html, /Reset Password/);
  assert.ok(!html.includes('kruz<test>'), 'HTML should escape handle');
  assert.match(html, /kruz&lt;test&gt;/);
  assert.match(html, /reset_password=1&amp;token=abc/);
});

test('campusLogoMap has zero invalid thumb.wikimedia.org hosts and excludes bad seals', () => {
  const map = JSON.parse(fs.readFileSync(path.join(ROOT, 'backend/src/campusLogoMap.json'), 'utf8'));
  const entries = Object.entries(map);
  assert.ok(entries.length >= 60, `Expected >= 60 verified campus logos, got ${entries.length}`);
  for (const [code, url] of entries) {
    assert.ok(!/thumb\.wikimedia\.org/i.test(url), `${code} still uses thumb.wikimedia.org: ${url}`);
    assert.ok(/^https:\/\//.test(url), `${code} must use https`);
  }
  assert.ok(map.UNILAG, 'UNILAG logo should exist');
  assert.ok(map.OAU, 'OAU logo should exist');
  assert.ok(map.UI, 'UI logo should exist');
  assert.ok(!map.PHOENIX || !/University_of_Phoenix/i.test(map.PHOENIX), 'PHOENIX must not use US University of Phoenix seal');
  assert.ok(!map.TRINITY || !/Texas/i.test(map.TRINITY), 'TRINITY must not use Texas seal');
});

test('rtcSignaling supports game: rooms and game signaling keys', () => {
  const src = fs.readFileSync(path.join(ROOT, 'backend/src/rtcSignaling.mjs'), 'utf8');
  assert.match(src, /\(call\|space\|vibe\|game\):/);
  for (const key of ['move', 'gameState', 'rematch', 'clockSync', 'drawOffer']) {
    assert.match(src, new RegExp(`'${key}'`), `Missing signaling key ${key}`);
  }
});

test('server.mjs registers forgot-password and campus-logo proxy routes', () => {
  const src = fs.readFileSync(path.join(ROOT, 'backend/src/server.mjs'), 'utf8');
  assert.match(src, /\/v1\/auth\/forgot-password/);
  assert.match(src, /v1\\\/campus-logo\\\//);
});

test('v101-v104 migrations include RLS, 18+ Spark check, turn validation, and security_invoker view', () => {
  const v101 = fs.readFileSync(path.join(ROOT, 'supabase/migrations/20270102000001_v101_profile_live_space_presence.sql'), 'utf8');
  const v102 = fs.readFileSync(path.join(ROOT, 'supabase/migrations/20270102000002_v102_campus_spark_dating.sql'), 'utf8');
  const v103 = fs.readFileSync(path.join(ROOT, 'supabase/migrations/20270102000003_v103_multiplayer_games.sql'), 'utf8');
  const v104 = fs.readFileSync(path.join(ROOT, 'supabase/migrations/20270102000004_v104_stories_stickers_and_highlights.sql'), 'utf8');

  assert.match(v101, /get_user_active_space/);
  assert.match(v101, /show_live_space_on_profile/);

  assert.match(v102, /ENABLE ROW LEVEL SECURITY/);
  assert.match(v102, /18 and older/);
  assert.match(v102, /secret_crush/);

  assert.match(v103, /Not your turn/);
  assert.match(v103, /'chess', 'tictactoe', 'connect4', 'checkers'/);
  assert.match(v103, /\[KRUZ_GAME:/);

  assert.match(v104, /security_invoker = true/);
  assert.match(v104, /story_sticker_responses/);
  assert.match(v104, /story_highlights/);
  assert.match(v104, /close_friends/);
});
