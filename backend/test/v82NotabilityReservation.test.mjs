import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  clearNotabilityCache,
  detectNotableHandle,
  isOfficialImpersonationPattern,
  scoreWikidataEntities,
} from '../src/notabilityDetector.mjs';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const serverPath = path.join(__dirname, '..', 'src', 'server.mjs');
const migrationPath = path.join(
  __dirname,
  '..',
  '..',
  'supabase',
  'migrations',
  '20261230000006_v82_dynamic_reserved_usernames.sql',
);

const fakeSitelinks = (n) => Object.fromEntries(Array.from({ length: n }, (_, i) => [`w${i}`, { title: `t${i}` }]));

test('isOfficialImpersonationPattern blocks official Kruz impersonation handles only', () => {
  assert.equal(isOfficialImpersonationPattern('kruzhq'), true);
  assert.equal(isOfficialImpersonationPattern('kruz_official'), true);
  assert.equal(isOfficialImpersonationPattern('real_kruz'), true);
  assert.equal(isOfficialImpersonationPattern('kruz_support'), true);
  assert.equal(isOfficialImpersonationPattern('kruz_pay'), true);
  assert.equal(isOfficialImpersonationPattern('kruz_fan'), false);
  assert.equal(isOfficialImpersonationPattern('amaka_dev'), false);
});

test('scoreWikidataEntities reserves social handle matches, full-name stars, mononyms, and regional enterprises', () => {
  // Social match (X/IG/TikTok)
  const socialHit = scoreWikidataEntities('wizkidayo', {
    Q16233663: {
      labels: { en: { value: 'Wizkid' } },
      claims: {
        P31: [{ mainsnak: { datavalue: { value: { id: 'Q5' } } } }],
        P2002: [{ mainsnak: { datavalue: { value: 'wizkidayo' } } }],
      },
      sitelinks: fakeSitelinks(37),
    },
  });
  assert.equal(socialHit.reserved, true);
  assert.equal(socialHit.category, 'public_figure');
  assert.equal(socialHit.match_reason, 'social_match');

  // Full name multi-word public figure
  const fullNameHit = scoreWikidataEntities('taylor_swift', {
    Q26876: {
      labels: { en: { value: 'Taylor Swift' } },
      claims: { P31: [{ mainsnak: { datavalue: { value: { id: 'Q5' } } } }] },
      sitelinks: fakeSitelinks(150),
    },
  });
  assert.equal(fullNameHit.reserved, true);
  assert.equal(fullNameHit.match_reason, 'human_fullname');

  // Single-word mononym artist
  const mononymHit = scoreWikidataEntities('asake', {
    Q1001: {
      labels: { en: { value: 'Asake' } },
      claims: {
        P31: [{ mainsnak: { datavalue: { value: { id: 'Q5' } } } }],
        P2003: [{ mainsnak: { datavalue: { value: 'asakemusic' } } }],
      },
      sitelinks: fakeSitelinks(16),
    },
  });
  assert.equal(mononymHit.reserved, true);
  assert.equal(mononymHit.match_reason, 'human_mononym');

  // Regional enterprise (Paystack)
  const brandHit = scoreWikidataEntities('paystack', {
    Q108335326: {
      labels: { en: { value: 'Paystack' } },
      claims: { P31: [{ mainsnak: { datavalue: { value: { id: 'Q6881511' } } } }] },
      sitelinks: fakeSitelinks(2),
    },
  });
  assert.equal(brandHit.reserved, true);
  assert.equal(brandHit.category, 'brand');
  assert.equal(brandHit.match_reason, 'brand_enterprise');
});

test('scoreWikidataEntities does not falsely block ordinary names, generic tools, or historical figures', () => {
  // Common name collision (e.g., "fortune" is both a given/family name and a magazine/brand)
  const fortune = scoreWikidataEntities('fortune', {
    Q372989: {
      labels: { en: { value: 'Fortune' } },
      claims: { P31: [{ mainsnak: { datavalue: { value: { id: 'Q4830453' } } } }] },
      sitelinks: fakeSitelinks(30),
    },
    Q23891291: {
      labels: { en: { value: 'Fortune' } },
      claims: { P31: [{ mainsnak: { datavalue: { value: { id: 'Q202444' } } } }] },
      sitelinks: fakeSitelinks(1),
    },
  });
  assert.equal(fortune.reserved, false);

  // Generic software tool Q7397 excluded
  const cliTool = scoreWikidataEntities('mytool', {
    Q999: {
      labels: { en: { value: 'mytool' } },
      claims: { P31: [{ mainsnak: { datavalue: { value: { id: 'Q7397' } } } }] },
      sitelinks: fakeSitelinks(40),
    },
  });
  assert.equal(cliTool.reserved, false);

  // Historical person (died before 1970)
  const historical = scoreWikidataEntities('albert_einstein', {
    Q937: {
      labels: { en: { value: 'Albert Einstein' } },
      claims: {
        P31: [{ mainsnak: { datavalue: { value: { id: 'Q5' } } } }],
        P570: [{ mainsnak: { datavalue: { value: { time: '+1955-04-18T00:00:00Z' } } } }],
      },
      sitelinks: fakeSitelinks(250),
    },
  });
  assert.equal(historical.reserved, false);
});

test('detectNotableHandle fails gracefully on upstream network errors', async () => {
  clearNotabilityCache();
  const res = await detectNotableHandle('chidi_ng', {
    bypassCache: true,
    fetchImpl: async () => {
      throw new Error('offline');
    },
  });
  assert.equal(res.reserved, false);
  assert.equal(res.uncertain, true);
});

test('server.mjs and v82 SQL wire dynamic notability checks, admin routes, and service-only persistence', () => {
  const src = fs.readFileSync(serverPath, 'utf8');
  for (const snippet of [
    'checkHandleWithDynamicNotability',
    'detectNotableHandle',
    'service_upsert_notability_result',
    "url.pathname === '/v1/admin/reserved-handles'",
    "'admin_list_reserved_usernames'",
    "'admin_upsert_reserved_username'",
    "'admin_delete_reserved_username'",
  ]) {
    assert.ok(src.includes(snippet), `Missing backend v82 snippet: ${snippet}`);
  }

  const sql = fs.readFileSync(migrationPath, 'utf8');
  for (const snippet of [
    'CREATE TABLE IF NOT EXISTS public.reserved_usernames',
    'CREATE TABLE IF NOT EXISTS public.handle_notability_cache',
    'ALTER TABLE public.reserved_usernames ENABLE ROW LEVEL SECURITY',
    'ALTER TABLE public.handle_notability_cache ENABLE ROW LEVEL SECURITY',
    'private.is_official_kruz_pattern',
    "reason', 'public_figure_reserved'",
    'REVOKE ALL ON FUNCTION public.service_upsert_notability_result',
    'GRANT EXECUTE ON FUNCTION public.service_upsert_notability_result',
    'TO service_role',
  ]) {
    assert.ok(sql.includes(snippet), `Missing v82 SQL invariant: ${snippet}`);
  }
});
