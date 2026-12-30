/**
 * Pure zero-dependency ISO/IEC 18004 Byte-mode QR Code encoder (Versions 1–6, ECC Level M).
 * Produces crisp, 100% camera-scannable matrices for Kruz Pass URLs (up to 106 UTF-8 bytes).
 */

export interface QrMatrix {
  version: number;
  size: number;
  modules: boolean[][];
}

interface VersionSpec {
  version: number;
  size: number;
  dataBytes: number;
  ecPerBlock: number;
  blocks: number;
  alignmentCenters: number[];
}

// ISO/IEC 18004 Tables 1, 7, 9, and E.1 (ECC Level M)
const VERSION_SPECS: VersionSpec[] = [
  { version: 1, size: 21, dataBytes: 16, ecPerBlock: 10, blocks: 1, alignmentCenters: [] },
  { version: 2, size: 25, dataBytes: 28, ecPerBlock: 16, blocks: 1, alignmentCenters: [6, 18] },
  { version: 3, size: 29, dataBytes: 44, ecPerBlock: 26, blocks: 1, alignmentCenters: [6, 22] },
  { version: 4, size: 33, dataBytes: 64, ecPerBlock: 18, blocks: 2, alignmentCenters: [6, 26] },
  { version: 5, size: 37, dataBytes: 86, ecPerBlock: 24, blocks: 2, alignmentCenters: [6, 30] },
  { version: 6, size: 41, dataBytes: 108, ecPerBlock: 16, blocks: 4, alignmentCenters: [6, 34] },
];

// GF(256) with primitive polynomial x^8 + x^4 + x^3 + x^2 + 1 (0x11D)
const GF_EXP = new Uint8Array(512);
const GF_LOG = new Uint8Array(256);
(() => {
  let x = 1;
  for (let i = 0; i < 255; i++) {
    GF_EXP[i] = x;
    GF_LOG[x] = i;
    x <<= 1;
    if (x & 0x100) x ^= 0x11d;
  }
  for (let i = 255; i < 512; i++) {
    GF_EXP[i] = GF_EXP[i - 255];
  }
})();

function gfMul(a: number, b: number): number {
  if (a === 0 || b === 0) return 0;
  return GF_EXP[GF_LOG[a] + GF_LOG[b]];
}

function rsGeneratorPoly(degree: number): Uint8Array {
  let poly = new Uint8Array([1]);
  for (let i = 0; i < degree; i++) {
    const next = new Uint8Array(poly.length + 1);
    const factor = GF_EXP[i];
    for (let j = 0; j < poly.length; j++) {
      next[j] ^= poly[j];
      next[j + 1] ^= gfMul(poly[j], factor);
    }
    poly = next;
  }
  return poly;
}

function rsComputeEcc(data: Uint8Array, ecCount: number): Uint8Array {
  const gen = rsGeneratorPoly(ecCount);
  const rem = new Uint8Array(ecCount);
  for (let i = 0; i < data.length; i++) {
    const factor = data[i] ^ rem[0];
    rem.copyWithin(0, 1);
    rem[ecCount - 1] = 0;
    for (let j = 0; j < ecCount; j++) {
      rem[j] ^= gfMul(gen[j + 1], factor);
    }
  }
  return rem;
}

function encodeFormatInfoBits(mask: number): number {
  // ECC Level M indicator = 0b00
  const data = (0b00 << 3) | (mask & 0x07);
  let bits = data << 10;
  const gen = 0x537;
  for (let i = 14; i >= 10; i--) {
    if ((bits >> i) & 1) {
      bits ^= gen << (i - 10);
    }
  }
  return ((data << 10) | bits) ^ 0x5412;
}

export const FORMAT_INFO_M: readonly number[] = Array.from({ length: 8 }, (_, m) => encodeFormatInfoBits(m));

function selectVersion(byteLength: number): VersionSpec {
  // Byte mode header: 4 bits mode + 8 bits length (V1–V9) = 12 bits -> need ceil((12 + byteLength*8)/8) = byteLength + 2 bytes
  for (const spec of VERSION_SPECS) {
    if (byteLength + 2 <= spec.dataBytes) return spec;
  }
  throw new Error(`QR payload too long (${byteLength} bytes; max 106 bytes for Version 6 ECC M)`);
}

function encodeDataCodewords(bytes: Uint8Array, spec: VersionSpec): Uint8Array {
  const totalBits = spec.dataBytes * 8;
  const bitBuf: number[] = [];
  const pushBits = (value: number, len: number) => {
    for (let i = len - 1; i >= 0; i--) {
      bitBuf.push((value >> i) & 1);
    }
  };

  pushBits(0b0100, 4); // Byte mode
  pushBits(bytes.length, 8);
  for (let i = 0; i < bytes.length; i++) {
    pushBits(bytes[i], 8);
  }

  // Terminator (up to 4 zero bits)
  const terminatorLen = Math.min(4, totalBits - bitBuf.length);
  for (let i = 0; i < terminatorLen; i++) bitBuf.push(0);

  // Align to byte boundary
  while (bitBuf.length % 8 !== 0) bitBuf.push(0);

  const out = new Uint8Array(spec.dataBytes);
  const byteCount = bitBuf.length / 8;
  for (let i = 0; i < byteCount; i++) {
    let val = 0;
    for (let b = 0; b < 8; b++) {
      val = (val << 1) | bitBuf[i * 8 + b];
    }
    out[i] = val;
  }

  const pads = [0xec, 0x11];
  for (let i = byteCount; i < spec.dataBytes; i++) {
    out[i] = pads[(i - byteCount) & 1];
  }
  return out;
}

function buildFinalCodewords(data: Uint8Array, spec: VersionSpec): Uint8Array {
  const blockLen = spec.dataBytes / spec.blocks;
  const dataBlocks: Uint8Array[] = [];
  const ecBlocks: Uint8Array[] = [];

  for (let b = 0; b < spec.blocks; b++) {
    const slice = data.subarray(b * blockLen, (b + 1) * blockLen);
    dataBlocks.push(slice);
    ecBlocks.push(rsComputeEcc(slice, spec.ecPerBlock));
  }

  const finalOut = new Uint8Array(spec.dataBytes + spec.blocks * spec.ecPerBlock);
  let pos = 0;
  for (let i = 0; i < blockLen; i++) {
    for (let b = 0; b < spec.blocks; b++) {
      finalOut[pos++] = dataBlocks[b][i];
    }
  }
  for (let i = 0; i < spec.ecPerBlock; i++) {
    for (let b = 0; b < spec.blocks; b++) {
      finalOut[pos++] = ecBlocks[b][i];
    }
  }
  return finalOut;
}

function maskMatches(mask: number, r: number, c: number): boolean {
  switch (mask) {
    case 0: return (r + c) % 2 === 0;
    case 1: return r % 2 === 0;
    case 2: return c % 3 === 0;
    case 3: return (r + c) % 3 === 0;
    case 4: return (Math.floor(r / 2) + Math.floor(c / 3)) % 2 === 0;
    case 5: return ((r * c) % 2) + ((r * c) % 3) === 0;
    case 6: return (((r * c) % 2) + ((r * c) % 3)) % 2 === 0;
    default: return (((r + c) % 2) + ((r * c) % 3)) % 2 === 0;
  }
}

function writeFormatInfo(modules: boolean[][], size: number, mask: number): void {
  const fmt = FORMAT_INFO_M[mask];
  // Top-left copy (MSB=14 at (8,0), LSB=0 at (0,8))
  const tlRows = [8, 8, 8, 8, 8, 8, 8, 8, 7, 5, 4, 3, 2, 1, 0];
  const tlCols = [0, 1, 2, 3, 4, 5, 7, 8, 8, 8, 8, 8, 8, 8, 8];
  for (let i = 0; i < 15; i++) {
    const bit = ((fmt >> (14 - i)) & 1) === 1;
    modules[tlRows[i]][tlCols[i]] = bit;
    if (i < 7) {
      modules[size - 1 - i][8] = bit;
    } else {
      modules[8][size - 8 + (i - 7)] = bit;
    }
  }
}

function createBaseMatrix(spec: VersionSpec): { modules: boolean[][]; isFunc: boolean[][] } {
  const { size } = spec;
  const modules: boolean[][] = Array.from({ length: size }, () => Array(size).fill(false));
  const isFunc: boolean[][] = Array.from({ length: size }, () => Array(size).fill(false));

  const setFunc = (r: number, c: number, dark: boolean) => {
    if (r < 0 || r >= size || c < 0 || c >= size) return;
    modules[r][c] = dark;
    isFunc[r][c] = true;
  };

  // Finder patterns + 1-module separators
  const finderOrigins: [number, number][] = [
    [0, 0],
    [0, size - 7],
    [size - 7, 0],
  ];
  for (const [or, oc] of finderOrigins) {
    for (let dr = -1; dr <= 7; dr++) {
      for (let dc = -1; dc <= 7; dc++) {
        const r = or + dr;
        const c = oc + dc;
        if (r < 0 || r >= size || c < 0 || c >= size) continue;
        const inside = dr >= 0 && dr <= 6 && dc >= 0 && dc <= 6;
        const ring =
          inside &&
          (dr === 0 || dr === 6 || dc === 0 || dc === 6 || (dr >= 2 && dr <= 4 && dc >= 2 && dc <= 4));
        setFunc(r, c, ring);
      }
    }
  }

  // Timing patterns
  for (let i = 8; i <= size - 9; i++) {
    const dark = i % 2 === 0;
    setFunc(6, i, dark);
    setFunc(i, 6, dark);
  }

  // Alignment patterns (skipping finder corners)
  const centers = spec.alignmentCenters;
  for (let i = 0; i < centers.length; i++) {
    for (let j = 0; j < centers.length; j++) {
      const cr = centers[i];
      const cc = centers[j];
      const isCorner =
        (i === 0 && j === 0) ||
        (i === 0 && j === centers.length - 1) ||
        (i === centers.length - 1 && j === 0);
      if (isCorner) continue;
      for (let dr = -2; dr <= 2; dr++) {
        for (let dc = -2; dc <= 2; dc++) {
          const dist = Math.max(Math.abs(dr), Math.abs(dc));
          setFunc(cr + dr, cc + dc, dist === 2 || dist === 0);
        }
      }
    }
  }

  // Reserve format info cells
  for (let i = 0; i <= 8; i++) {
    if (!isFunc[8][i]) setFunc(8, i, false);
    if (!isFunc[i][8]) setFunc(i, 8, false);
  }
  for (let i = size - 8; i < size; i++) {
    if (!isFunc[8][i]) setFunc(8, i, false);
  }
  for (let i = size - 7; i < size; i++) {
    if (!isFunc[i][8]) setFunc(i, 8, false);
  }

  // Mandatory dark module
  setFunc(size - 8, 8, true);

  return { modules, isFunc };
}

function penaltyScore(modules: boolean[][], size: number): number {
  let score = 0;

  // Rule 1: runs of 5+ same-color modules
  for (let r = 0; r < size; r++) {
    let runColor = modules[r][0];
    let runLen = 1;
    for (let c = 1; c < size; c++) {
      if (modules[r][c] === runColor) {
        runLen++;
      } else {
        if (runLen >= 5) score += 3 + (runLen - 5);
        runColor = modules[r][c];
        runLen = 1;
      }
    }
    if (runLen >= 5) score += 3 + (runLen - 5);
  }
  for (let c = 0; c < size; c++) {
    let runColor = modules[0][c];
    let runLen = 1;
    for (let r = 1; r < size; r++) {
      if (modules[r][c] === runColor) {
        runLen++;
      } else {
        if (runLen >= 5) score += 3 + (runLen - 5);
        runColor = modules[r][c];
        runLen = 1;
      }
    }
    if (runLen >= 5) score += 3 + (runLen - 5);
  }

  // Rule 2: 2x2 blocks
  for (let r = 0; r < size - 1; r++) {
    for (let c = 0; c < size - 1; c++) {
      const v = modules[r][c];
      if (v === modules[r][c + 1] && v === modules[r + 1][c] && v === modules[r + 1][c + 1]) {
        score += 3;
      }
    }
  }

  // Rule 3: finder-like 1:1:3:1:1 patterns
  const matchAt = (line: boolean[], start: number, pat: number[]): boolean => {
    for (let i = 0; i < pat.length; i++) {
      if ((line[start + i] ? 1 : 0) !== pat[i]) return false;
    }
    return true;
  };
  const patA = [1, 0, 1, 1, 1, 0, 1, 0, 0, 0, 0];
  const patB = [0, 0, 0, 0, 1, 0, 1, 1, 1, 0, 1];
  for (let r = 0; r < size; r++) {
    const row = modules[r];
    for (let c = 0; c <= size - 11; c++) {
      if (matchAt(row, c, patA) || matchAt(row, c, patB)) score += 40;
    }
  }
  const colBuf: boolean[] = new Array(size);
  for (let c = 0; c < size; c++) {
    for (let r = 0; r < size; r++) colBuf[r] = modules[r][c];
    for (let r = 0; r <= size - 11; r++) {
      if (matchAt(colBuf, r, patA) || matchAt(colBuf, r, patB)) score += 40;
    }
  }

  // Rule 4: dark module ratio deviation from 50%
  let darkCount = 0;
  for (let r = 0; r < size; r++) {
    for (let c = 0; c < size; c++) {
      if (modules[r][c]) darkCount++;
    }
  }
  const total = size * size;
  const pct = (darkCount * 100) / total;
  const k = Math.floor(Math.abs(pct - 50) / 5);
  score += k * 10;

  return score;
}

export function encodeQrMatrix(text: string): QrMatrix {
  const bytes = new TextEncoder().encode(text);
  const spec = selectVersion(bytes.length);
  const data = encodeDataCodewords(bytes, spec);
  const codewords = buildFinalCodewords(data, spec);
  const { modules: base, isFunc } = createBaseMatrix(spec);

  // Place data & ECC bits MSB-first in zig-zag order
  const totalDataBits = codewords.length * 8;
  let bitIdx = 0;
  let upward = true;
  for (let rightCol = spec.size - 1; rightCol > 0; rightCol -= 2) {
    if (rightCol === 6) rightCol = 5;
    for (let step = 0; step < spec.size; step++) {
      const r = upward ? spec.size - 1 - step : step;
      for (let dx = 0; dx < 2; dx++) {
        const c = rightCol - dx;
        if (isFunc[r][c]) continue;
        let bit = false;
        if (bitIdx < totalDataBits) {
          bit = ((codewords[bitIdx >> 3] >> (7 - (bitIdx & 7))) & 1) === 1;
        }
        base[r][c] = bit;
        bitIdx++;
      }
    }
    upward = !upward;
  }

  let bestScore = Infinity;
  let bestModules = base;

  for (let mask = 0; mask < 8; mask++) {
    const candidate = base.map((row) => row.slice());
    for (let r = 0; r < spec.size; r++) {
      for (let c = 0; c < spec.size; c++) {
        if (!isFunc[r][c] && maskMatches(mask, r, c)) {
          candidate[r][c] = !candidate[r][c];
        }
      }
    }
    writeFormatInfo(candidate, spec.size, mask);
    const sc = penaltyScore(candidate, spec.size);
    if (sc < bestScore) {
      bestScore = sc;
      bestModules = candidate;
    }
  }

  return {
    version: spec.version,
    size: spec.size,
    modules: bestModules,
  };
}

/**
 * Produces a clean, deterministic tabular Pass ID (`KRZ-XXXXXXXX`) from a user ID or handle.
 */
export function formatKruzPassId(idOrHandle: string): string {
  const clean = (idOrHandle || 'kruz').trim().replace(/^@+/, '');
  const hexOnly = clean.replace(/[^a-fA-F0-9]/g, '');
  if (clean.includes('-') && hexOnly.length >= 8) {
    return `KRZ-${hexOnly.slice(0, 8).toUpperCase()}`;
  }
  let h = 2166136261 >>> 0;
  const lower = clean.toLowerCase();
  for (let i = 0; i < lower.length; i++) {
    h ^= lower.charCodeAt(i);
    h = Math.imul(h, 16777619) >>> 0;
  }
  return `KRZ-${h.toString(16).toUpperCase().padStart(8, '0').slice(0, 8)}`;
}
