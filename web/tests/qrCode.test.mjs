import test from 'node:test';
import assert from 'node:assert/strict';
import { encodeQrMatrix, FORMAT_INFO_M, formatKruzPassId } from '../src/utils/qrCode.ts';

function assertFinderAt(modules, r0, c0) {
  for (let r = 0; r < 7; r++) {
    for (let c = 0; c < 7; c++) {
      const expected =
        r === 0 || r === 6 || c === 0 || c === 6 || (r >= 2 && r <= 4 && c >= 2 && c <= 4);
      assert.equal(
        modules[r0 + r][c0 + c],
        expected,
        `Finder mismatch at (${r0 + r}, ${c0 + c})`,
      );
    }
  }
}

function assertQrInvariants(qr, expectedVersion, expectedSize) {
  assert.equal(qr.version, expectedVersion);
  assert.equal(qr.size, expectedSize);
  assert.equal(qr.modules.length, expectedSize);
  for (const row of qr.modules) assert.equal(row.length, expectedSize);

  // Three 7x7 finder patterns
  assertFinderAt(qr.modules, 0, 0);
  assertFinderAt(qr.modules, 0, expectedSize - 7);
  assertFinderAt(qr.modules, expectedSize - 7, 0);

  // White separators around finders
  for (let i = 0; i < 8; i++) {
    assert.equal(qr.modules[7][i], false);
    assert.equal(qr.modules[i][7], false);
    assert.equal(qr.modules[7][expectedSize - 1 - i], false);
    assert.equal(qr.modules[i][expectedSize - 8], false);
    assert.equal(qr.modules[expectedSize - 8][i], false);
    assert.equal(qr.modules[expectedSize - 1 - i][7], false);
  }

  // Timing stripes
  for (let i = 8; i <= expectedSize - 9; i++) {
    assert.equal(qr.modules[6][i], i % 2 === 0);
    assert.equal(qr.modules[i][6], i % 2 === 0);
  }

  // Mandatory dark module
  assert.equal(qr.modules[expectedSize - 8][8], true);

  // Format bits match one of the 8 valid BCH ECC-M format words
  const tlRows = [8, 8, 8, 8, 8, 8, 8, 8, 7, 5, 4, 3, 2, 1, 0];
  const tlCols = [0, 1, 2, 3, 4, 5, 7, 8, 8, 8, 8, 8, 8, 8, 8];
  let word = 0;
  for (let i = 0; i < 15; i++) {
    word = (word << 1) | (qr.modules[tlRows[i]][tlCols[i]] ? 1 : 0);
    const secondBit = i < 7 ? qr.modules[expectedSize - 1 - i][8] : qr.modules[8][expectedSize - 8 + (i - 7)];
    assert.equal(secondBit, qr.modules[tlRows[i]][tlCols[i]], `Format bit mirror mismatch at ${i}`);
  }
  assert.ok(FORMAT_INFO_M.includes(word), `Invalid ECC-M format word 0x${word.toString(16)}`);

  // Balanced dark-module density
  let dark = 0;
  for (const row of qr.modules) for (const cell of row) if (cell) dark++;
  const ratio = dark / (expectedSize * expectedSize);
  assert.ok(ratio >= 0.35 && ratio <= 0.65, `Unexpected QR density ${ratio.toFixed(3)}`);
}

test('encodeQrMatrix encodes Kruz profile URLs with valid ISO/IEC 18004 invariants', () => {
  // 34 bytes -> Version 3 (29x29)
  const shortUrl = 'https://app.kruzsocial.xyz/u/fortune';
  assertQrInvariants(encodeQrMatrix(shortUrl), 3, 29);

  // 47 bytes -> Version 4 (33x33)
  const longUrl = 'https://app.kruzsocial.xyz/u/therealadeoye_ng26';
  assertQrInvariants(encodeQrMatrix(longUrl), 4, 33);

  // Short string -> Version 1 (21x21)
  assertQrInvariants(encodeQrMatrix('kruz.app'), 1, 21);

  // Long 80-byte URL -> Version 5 (37x37)
  const v5Url = 'https://app.kruzsocial.xyz/u/' + 'a'.repeat(50);
  assertQrInvariants(encodeQrMatrix(v5Url), 5, 37);
});

test('FORMAT_INFO_M starts with exact ISO BCH format word 0x5412 for mask 0', () => {
  assert.equal(FORMAT_INFO_M[0], 0x5412);
  assert.equal(FORMAT_INFO_M[1], 0x5125);
  assert.equal(FORMAT_INFO_M[2], 0x5e7c);
  assert.equal(FORMAT_INFO_M[3], 0x5b4b);
  assert.equal(FORMAT_INFO_M[4], 0x45f9);
  assert.equal(FORMAT_INFO_M[5], 0x40ce);
  assert.equal(FORMAT_INFO_M[6], 0x4f97);
  assert.equal(FORMAT_INFO_M[7], 0x4aa0);
});

test('formatKruzPassId is deterministic and formatted as KRZ-XXXXXXXX', () => {
  assert.equal(formatKruzPassId('b388ea86-562a-4059-93e1-a396942860a1'), 'KRZ-B388EA86');
  const h1 = formatKruzPassId('@Fortune');
  const h2 = formatKruzPassId('fortune');
  assert.equal(h1, h2);
  assert.match(h1, /^KRZ-[0-9A-F]{8}$/);
});
