import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { NIGERIAN_UNIVERSITIES, OTHER_CAMPUS_OPTION } from '../data/nigerianUniversities';
import {
  countNigerianCampuses,
  filterNigerianCampuses,
  findCampusByCode,
} from './campusFilter';

const __dirname = path.dirname(fileURLToPath(import.meta.url));

test('website directory has exact 524 entries with zero duplicates and matches app directory', () => {
  assert.equal(NIGERIAN_UNIVERSITIES.length, 524);

  const websiteCodes = NIGERIAN_UNIVERSITIES.map((c) => c.code);
  const uniqueCodes = new Set(websiteCodes);
  assert.equal(uniqueCodes.size, 524);

  const counts = countNigerianCampuses(NIGERIAN_UNIVERSITIES);
  assert.deepEqual(counts, {
    All: 523,
    University: 264,
    Polytechnic: 179,
    College: 80,
  });

  const nonAll = NIGERIAN_UNIVERSITIES.filter((c) => c.code !== 'ALL');
  assert.equal(nonAll.filter((c) => c.category === 'Federal').length, 123);
  assert.equal(nonAll.filter((c) => c.category === 'State').length, 157);
  assert.equal(nonAll.filter((c) => c.category === 'Private').length, 243);

  const webDirPath = path.resolve(__dirname, '../../../web/src/data/nigerianUniversities.ts');
  const webSource = fs.readFileSync(webDirPath, 'utf8');
  const webCodes = [...webSource.matchAll(/code:\s*'([^']+)'/g)].map((m) => m[1]);
  assert.deepEqual(websiteCodes, webCodes);
});

test('campus filtering works by acronym, full name, state/city, institutionType, category, and OTHER fallback', () => {
  // Default unfiltered view includes ALL first and OTHER last
  const defaultList = filterNigerianCampuses(NIGERIAN_UNIVERSITIES, {
    query: '',
    instType: 'All',
    category: 'All',
  });
  assert.equal(defaultList[0].code, 'ALL');
  assert.equal(defaultList[defaultList.length - 1].code, 'OTHER');
  assert.equal(defaultList.length, 525);

  // Acronym searches
  for (const code of ['UNILAG', 'OAU', 'CU', 'FEDPOLYDAURA']) {
    const res = filterNigerianCampuses(NIGERIAN_UNIVERSITIES, {
      query: code,
      instType: 'All',
      category: 'All',
    });
    assert.ok(res.some((c) => c.code === code), `Expected to find ${code}`);
    assert.ok(!res.some((c) => c.code === 'ALL'));
  }

  // Full name searches
  for (const [name, expectedCode] of [
    ['Obafemi Awolowo', 'OAU'],
    ['Covenant University', 'CU'],
    ['Ahmadu Bello', 'ABU'],
  ] as const) {
    const res = filterNigerianCampuses(NIGERIAN_UNIVERSITIES, {
      query: name,
      instType: 'All',
      category: 'All',
    });
    assert.ok(res.some((c) => c.code === expectedCode), `Expected "${name}" to match ${expectedCode}`);
  }

  // State/city searches
  for (const city of ['Lagos', 'Enugu', 'Abuja', 'Kano']) {
    const res = filterNigerianCampuses(NIGERIAN_UNIVERSITIES, {
      query: city,
      instType: 'All',
      category: 'All',
    });
    assert.ok(res.length > 0, `Expected matches in ${city}`);
    assert.ok(
      res.every((c) => {
        const needle = city.toLowerCase();
        return (
          c.city.toLowerCase().includes(needle) ||
          c.fullName.toLowerCase().includes(needle) ||
          c.code.toLowerCase().includes(needle)
        );
      }),
    );
  }

  // InstitutionType + Category filters
  const federalUnis = filterNigerianCampuses(NIGERIAN_UNIVERSITIES, {
    query: '',
    instType: 'University',
    category: 'Federal',
  });
  assert.ok(federalUnis.length > 0);
  assert.ok(federalUnis.every((c) => c.institutionType === 'University' && c.category === 'Federal'));

  const statePolys = filterNigerianCampuses(NIGERIAN_UNIVERSITIES, {
    query: '',
    instType: 'Polytechnic',
    category: 'State',
  });
  assert.ok(statePolys.length > 0);
  assert.ok(statePolys.every((c) => c.institutionType === 'Polytechnic' && c.category === 'State'));

  const privateColleges = filterNigerianCampuses(NIGERIAN_UNIVERSITIES, {
    query: '',
    instType: 'College',
    category: 'Private',
  });
  assert.ok(privateColleges.length > 0);
  assert.ok(privateColleges.every((c) => c.institutionType === 'College' && c.category === 'Private'));

  // Zero-match fallback appends OTHER
  const unmatched = filterNigerianCampuses(NIGERIAN_UNIVERSITIES, {
    query: 'zzzznosuchschool',
    instType: 'All',
    category: 'All',
  });
  assert.deepEqual(unmatched, [OTHER_CAMPUS_OPTION]);

  // Lookup by code (case-insensitive)
  assert.equal(findCampusByCode(NIGERIAN_UNIVERSITIES, 'unilag')?.fullName, 'University of Lagos');
  assert.equal(findCampusByCode(NIGERIAN_UNIVERSITIES, 'other')?.code, 'OTHER');
});
