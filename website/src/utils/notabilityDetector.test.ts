import test from 'node:test';
import assert from 'node:assert/strict';
import {
  isOfficialImpersonationPattern,
  scoreWikidataEntities,
} from './notabilityDetector.ts';

const makeSitelinks = (n: number) =>
  Object.fromEntries(Array.from({ length: n }, (_, i) => [`w${i}`, { title: `t${i}` }]));

test('isOfficialImpersonationPattern catches official Kruz impersonation variants only', () => {
  assert.equal(isOfficialImpersonationPattern('kruz_official'), true);
  assert.equal(isOfficialImpersonationPattern('kruzhq'), true);
  assert.equal(isOfficialImpersonationPattern('real_kruz'), true);
  assert.equal(isOfficialImpersonationPattern('amaka_dev'), false);
});

test('scoreWikidataEntities identifies notable public figures & brands without false positives', () => {
  const hit = scoreWikidataEntities('davido', {
    Q16234484: {
      labels: { en: { value: 'Davido' } },
      claims: {
        P31: [{ mainsnak: { datavalue: { value: { id: 'Q5' } } } }],
        P2003: [{ mainsnak: { datavalue: { value: 'davido' } } }],
      },
      sitelinks: makeSitelinks(28),
    },
  });
  assert.equal(hit.reserved, true);
  assert.equal(hit.category, 'public_figure');
  assert.equal(hit.match_reason, 'social_match');

  const commonName = scoreWikidataEntities('fortune', {
    Q372989: {
      labels: { en: { value: 'Fortune' } },
      claims: { P31: [{ mainsnak: { datavalue: { value: { id: 'Q4830453' } } } }] },
      sitelinks: makeSitelinks(30),
    },
    Q23891291: {
      labels: { en: { value: 'Fortune' } },
      claims: { P31: [{ mainsnak: { datavalue: { value: { id: 'Q202444' } } } }] },
      sitelinks: makeSitelinks(1),
    },
  });
  assert.equal(commonName.reserved, false);

  const regularUser = scoreWikidataEntities('chidi_ng', {});
  assert.equal(regularUser.reserved, false);
});
