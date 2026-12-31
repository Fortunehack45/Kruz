/**
 * Canonical Kruz username validator (v93).
 * Mirrors Postgres `private.validate_kruz_handle` 1:1:
 * - ASCII lowercase letters (a-z), digits (0-9), and single internal underscores (_) ONLY.
 * - No spaces, dashes, dots, emojis, accented Unicode, or signs.
 * - Cannot start or end with `_`, cannot contain `__`.
 * - Length 4 to 15 characters, must contain at least one letter (a-z).
 * - Trims outer whitespace and strips at most ONE leading `@` (for pasted `@handle`).
 *   Never silently strips disallowed characters before validating.
 */

export const HANDLE_MIN_LEN = 4;
export const HANDLE_MAX_LEN = 15;

export function normalizeRawHandleInput(raw) {
  return String(raw ?? '')
    .trim()
    .replace(/^@/, '')
    .toLowerCase();
}

export function validateKruzHandle(raw) {
  const handle = normalizeRawHandleInput(raw);
  if (!handle) {
    return {
      valid: false,
      handle: '',
      code: 'empty',
      error: 'Enter a username.',
    };
  }
  if (!/^[a-z0-9_]+$/.test(handle)) {
    return {
      valid: false,
      handle,
      code: 'invalid_chars',
      error: 'Only letters, numbers, and underscores (_) are allowed — no spaces or signs.',
    };
  }
  if (handle.startsWith('_') || handle.endsWith('_')) {
    return {
      valid: false,
      handle,
      code: 'edge_underscore',
      error: 'Username cannot start or end with an underscore.',
    };
  }
  if (handle.includes('__')) {
    return {
      valid: false,
      handle,
      code: 'double_underscore',
      error: 'Username cannot contain consecutive underscores.',
    };
  }
  if (handle.length < HANDLE_MIN_LEN || handle.length > HANDLE_MAX_LEN) {
    return {
      valid: false,
      handle,
      code: 'invalid_length',
      error: 'Username must be 4 to 15 characters.',
    };
  }
  if (!/[a-z]/.test(handle)) {
    return {
      valid: false,
      handle,
      code: 'needs_letter',
      error: 'Username must include at least one letter.',
    };
  }
  return {
    valid: true,
    handle,
    code: 'ok',
    error: null,
  };
}
