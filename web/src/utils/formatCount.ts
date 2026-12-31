/** Crash-safe compact counter formatter matching X/Instagram/Kruz rules.
 *  - Non-finite / <= 0 => '0'
 *  - 0..999 => exact integer
 *  - 1K..999K, 1M..999M, 1B+
 */
export function fmtCompactCount(raw: number | null | undefined): string {
  const n = Number(raw);
  if (!Number.isFinite(n) || n <= 0) return '0';
  const whole = Math.floor(n);
  if (whole < 1000) return String(whole);
  if (whole < 999_950) {
    const v = whole / 1000;
    return `${v >= 100 ? Math.round(v) : Number(v.toFixed(1))}K`;
  }
  if (whole < 999_950_000) {
    const v = whole / 1_000_000;
    return `${v >= 100 ? Math.round(v) : Number(v.toFixed(1))}M`;
  }
  const v = whole / 1_000_000_000;
  return `${v >= 100 ? Math.round(v) : Number(v.toFixed(1))}B`;
}
