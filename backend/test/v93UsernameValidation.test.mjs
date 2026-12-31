import test from 'node:test';
import assert from 'node:assert/strict';
import {
  HANDLE_MAX_LEN,
  HANDLE_MIN_LEN,
  normalizeRawHandleInput,
  validateKruzHandle,
} from '../src/handleValidator.mjs';

test('constants match canonical 4-15 length range', () => {
  assert.equal(HANDLE_MIN_LEN, 4);
  assert.equal(HANDLE_MAX_LEN, 15);
});

test('normalizeRawHandleInput trims outer whitespace, strips at most one leading @, lowercases', () => {
  assert.equal(normalizeRawHandleInput('  @KruzUser_1  '), 'kruzuser_1');
  assert.equal(normalizeRawHandleInput('@@john'), '@john');
  assert.equal(normalizeRawHandleInput(''), '');
  assert.equal(normalizeRawHandleInput(null), '');
});

test('validateKruzHandle rejects empty, signs, spaces, emojis, and non-ASCII characters', () => {
  assert.equal(validateKruzHandle('').code, 'empty');
  assert.equal(validateKruzHandle('   ').code, 'empty');
  assert.equal(validateKruzHandle('@').code, 'empty');

  for (const bad of [
    'john!@#',
    'john-doe',
    'john.doe',
    'john doe',
    'john$1',
    '@@john',
    'john🔥',
    'josé',
    'john/doe',
    'john+doe',
    'john=1',
  ]) {
    const res = validateKruzHandle(bad);
    assert.equal(res.valid, false, `Expected "${bad}" to be rejected`);
    assert.equal(res.code, 'invalid_chars', `Expected invalid_chars for "${bad}"`);
    assert.equal(
      res.error,
      'Only letters, numbers, and underscores (_) are allowed — no spaces or signs.',
    );
  }
});

test('validateKruzHandle rejects leading, trailing, and consecutive underscores', () => {
  for (const bad of ['_john', 'john_', '_john_', '_']) {
    const res = validateKruzHandle(bad);
    assert.equal(res.valid, false, `Expected "${bad}" to be rejected`);
    assert.equal(res.code, 'edge_underscore');
  }

  for (const bad of ['john__doe', 'a__b', 'john___doe']) {
    const res = validateKruzHandle(bad);
    assert.equal(res.valid, false, `Expected "${bad}" to be rejected`);
    assert.equal(res.code, 'double_underscore');
  }
});

test('validateKruzHandle enforces 4-15 length and at least one ASCII letter', () => {
  for (const shortOrLong of ['a', 'abc', 'abcdefghijklmnop', 'a123456789012345']) {
    const res = validateKruzHandle(shortOrLong);
    assert.equal(res.valid, false, `Expected "${shortOrLong}" to fail length check`);
    assert.equal(res.code, 'invalid_length');
  }

  for (const digitsOnly of ['1234', '123456', '123_456', '0000_9999']) {
    const res = validateKruzHandle(digitsOnly);
    assert.equal(res.valid, false, `Expected "${digitsOnly}" to fail needs_letter`);
    assert.equal(res.code, 'needs_letter');
  }
});

test('validateKruzHandle accepts valid X-style handles and normalizes casing/single @', () => {
  const cases = [
    ['kruz', 'kruz'],
    ['john_doe', 'john_doe'],
    ['@john_doe99', 'john_doe99'],
    ['kruz_developer', 'kruz_developer'],
    ['KruzUser_1', 'kruzuser_1'],
    ['  @A1_B2_C3_D4_E5  ', 'a1_b2_c3_d4_e5'],
  ];
  for (const [input, expected] of cases) {
    const res = validateKruzHandle(input);
    assert.equal(res.valid, true, `Expected "${input}" to be valid`);
    assert.equal(res.handle, expected);
    assert.equal(res.code, 'ok');
    assert.equal(res.error, null);
  }
});
