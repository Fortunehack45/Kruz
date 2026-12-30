import assert from 'node:assert/strict';
import test from 'node:test';
import { buildSinglePagePdfFromJpeg } from '../src/utils/pdfExport.ts';

function indexOfSubarray(haystack, needle) {
  outer: for (let i = 0; i <= haystack.length - needle.length; i += 1) {
    for (let j = 0; j < needle.length; j += 1) {
      if (haystack[i + j] !== needle[j]) continue outer;
    }
    return i;
  }
  return -1;
}

test('buildSinglePagePdfFromJpeg emits valid PDF 1.4 structure, exact raw JPEG bytes, and valid xref offsets', () => {
  // Synthetic binary bytes including high bytes (>0x7F), NUL, CR, LF, and JPEG SOI/EOI markers
  const fakeJpeg = new Uint8Array([
    0xff, 0xd8, 0xff, 0xe0, 0x00, 0x10, 0x4a, 0x46, 0x49, 0x46, 0x00,
    0x01, 0x80, 0xfe, 0x0d, 0x0a, 0x99, 0xaa, 0xbb, 0xcc, 0xdd, 0xee,
    0xff, 0xd9,
  ]);

  const pdf = buildSinglePagePdfFromJpeg(fakeJpeg, 1080, 1480);
  const ascii = new TextDecoder('latin1').decode(pdf);

  assert.ok(ascii.startsWith('%PDF-1.4\n'), 'Must start with %PDF-1.4 header');
  assert.ok(ascii.includes('/Subtype /Image'), 'Must include /Subtype /Image');
  assert.ok(ascii.includes('/Filter /DCTDecode'), 'Must include /Filter /DCTDecode');
  assert.ok(ascii.includes('/Width 1080'), 'Must include /Width 1080');
  assert.ok(ascii.includes('/Height 1480'), 'Must include /Height 1480');
  assert.ok(ascii.includes('/MediaBox [0 0 540 740]'), 'Must include default half-scale /MediaBox [0 0 540 740]');
  assert.ok(ascii.endsWith('%%EOF\n'), 'Must end with %%EOF');

  // Verify embedded binary JPEG bytes are completely unmodified
  const embeddedAt = indexOfSubarray(pdf, fakeJpeg);
  assert.ok(embeddedAt > 0, 'Raw JPEG bytes must appear unmodified inside object 4 stream');

  // Parse startxref and confirm it points to exact `xref\n` header
  const startxrefMatch = ascii.match(/startxref\n(\d+)\n%%EOF\n$/);
  assert.ok(startxrefMatch, 'Must contain startxref footer');
  const startxref = Number(startxrefMatch[1]);
  assert.equal(ascii.slice(startxref, startxref + 5), 'xref\n', 'startxref must point directly to xref keyword');

  // Parse every xref entry offset and verify each points to its exact object header
  const xrefBlock = ascii.slice(startxref);
  const entryMatches = [...xrefBlock.matchAll(/^(\d{10}) (\d{5}) ([fn]) \n/gm)];
  assert.equal(entryMatches.length, 6, 'xref must have 6 entries (0 free + objects 1..5)');
  assert.equal(entryMatches[0][3], 'f');
  for (let i = 1; i <= 5; i += 1) {
    const [, offsetStr, gen, flag] = entryMatches[i];
    assert.equal(gen, '00000');
    assert.equal(flag, 'n');
    const offset = Number(offsetStr);
    const expectedHeader = `${i} 0 obj\n`;
    assert.equal(
      ascii.slice(offset, offset + expectedHeader.length),
      expectedHeader,
      `xref entry ${i} offset ${offset} must point to "${expectedHeader.trim()}"`,
    );
  }
});

test('buildSinglePagePdfFromJpeg respects explicit page dimensions', () => {
  const bytes = new Uint8Array([0xff, 0xd8, 0xff, 0xd9]);
  const pdf = buildSinglePagePdfFromJpeg(bytes, 1080, 1480, 432, 592);
  const ascii = new TextDecoder('latin1').decode(pdf);
  assert.ok(ascii.includes('/MediaBox [0 0 432 592]'));
  assert.ok(ascii.includes('432 0 0 592 0 0 cm'));
});
