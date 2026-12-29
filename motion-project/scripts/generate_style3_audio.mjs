import fs from 'node:fs';
import path from 'node:path';

const SAMPLE_RATE = 48000;
const DURATION = 7.0;
const NUM_SAMPLES = Math.round(SAMPLE_RATE * DURATION); // 336,000 samples

const outPath = 'c:/Users/USER/Downloads/new social/motion-project/public/audio/kruz-style-3-sound.wav';
fs.mkdirSync(path.dirname(outPath), { recursive: true });

const left = new Float32Array(NUM_SAMPLES);
const right = new Float32Array(NUM_SAMPLES);
// Short intimate studio room bus (kept dry & tight: 16% wet, RT60 ~0.30s)
const roomL = new Float32Array(NUM_SAMPLES);
const roomR = new Float32Array(NUM_SAMPLES);

// Deterministic PRNG (Mulberry32)
function createRng(seed = 2026) {
  let a = seed >>> 0;
  return () => {
    a |= 0;
    a = (a + 0x6d2b79f5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

const rng = createRng(7319);

// Subtle pink noise for soft felt-hammer & refined low-passed zoom air
function createPinkNoise(r) {
  let b0 = 0, b1 = 0, b2 = 0, b3 = 0, b4 = 0, b5 = 0, b6 = 0;
  return () => {
    const white = r() * 2 - 1;
    b0 = 0.99886 * b0 + white * 0.0555179;
    b1 = 0.99332 * b1 + white * 0.0750759;
    b2 = 0.96900 * b2 + white * 0.1538520;
    b3 = 0.86650 * b3 + white * 0.3104856;
    b4 = 0.55000 * b4 + white * 0.5329522;
    b5 = -0.7616 * b5 - white * 0.0168980;
    const pink = b0 + b1 + b2 + b3 + b4 + b5 + b6 + white * 0.5362;
    b6 = white * 0.115926;
    return pink * 0.11;
  };
}

const pink = createPinkNoise(rng);

// Biquad filter
class Biquad {
  constructor() {
    this.b0 = 1; this.b1 = 0; this.b2 = 0;
    this.a1 = 0; this.a2 = 0;
    this.x1 = 0; this.x2 = 0;
    this.y1 = 0; this.y2 = 0;
  }
  setLowPass(freq, q = 0.707) {
    const f = Math.max(25, Math.min(SAMPLE_RATE * 0.45, freq));
    const w0 = (2 * Math.PI * f) / SAMPLE_RATE;
    const cos = Math.cos(w0);
    const alpha = Math.sin(w0) / (2 * q);
    const a0 = 1 + alpha;
    this.b0 = ((1 - cos) / 2) / a0;
    this.b1 = (1 - cos) / a0;
    this.b2 = ((1 - cos) / 2) / a0;
    this.a1 = (-2 * cos) / a0;
    this.a2 = (1 - alpha) / a0;
  }
  setBandPass(freq, q = 1.0) {
    const f = Math.max(25, Math.min(SAMPLE_RATE * 0.45, freq));
    const w0 = (2 * Math.PI * f) / SAMPLE_RATE;
    const cos = Math.cos(w0);
    const alpha = Math.sin(w0) / (2 * q);
    const a0 = 1 + alpha;
    this.b0 = alpha / a0;
    this.b1 = 0;
    this.b2 = -alpha / a0;
    this.a1 = (-2 * cos) / a0;
    this.a2 = (1 - alpha) / a0;
  }
  process(x) {
    const y = this.b0 * x + this.b1 * this.x1 + this.b2 * this.x2 - this.a1 * this.y1 - this.a2 * this.y2;
    this.x2 = this.x1; this.x1 = x;
    this.y2 = this.y1; this.y1 = y;
    return y;
  }
}

function addPan(lBuf, rBuf, idx, sample, pan) {
  const a = ((Math.max(-1, Math.min(1, pan)) + 1) * Math.PI) / 4;
  lBuf[idx] += sample * Math.cos(a);
  rBuf[idx] += sample * Math.sin(a);
}

/**
 * Ultra-dry Apple / Figma Taptic vector-snap click (8-12ms damped wooden/ceramic body
 * + 3ms crisp 2.6kHz micro-transient). ZERO reverb smear.
 */
function addTapticClick(startSec, gain, bodyFreq, pan) {
  const start = Math.round(startSec * SAMPLE_RATE);
  const len = Math.round(0.018 * SAMPLE_RATE);
  const bp = new Biquad();
  bp.setBandPass(2600, 2.2);
  let phase = 0;
  for (let n = 0; n < len && start + n < NUM_SAMPLES; n++) {
    const t = n / SAMPLE_RATE;
    // Fast damped ceramic/wood body (8-12ms)
    const f = bodyFreq * (1 + 0.55 * Math.exp(-t * 360));
    phase += (2 * Math.PI * f) / SAMPLE_RATE;
    const bodyAtk = Math.min(1, t / 0.00045);
    const body = Math.sin(phase) * bodyAtk * Math.exp(-t * 280);
    // Crisp 3ms micro-transient
    const microEnv = Math.exp(-t * 1150);
    const micro = bp.process((rng() * 2 - 1) * microEnv) * 0.48;
    addPan(left, right, start + n, (body * 0.85 + micro) * gain, pan);
  }
}

/**
 * Warm muted felt-piano / analog Rhodes voice:
 * Soft 16ms felt-hammer thump (380Hz), fundamental + gentle 2nd harmonic (0.22) + tiny 3rd (0.04),
 * subtle 3-cent attack settle, low-passed between 850Hz-1350Hz decaying down to 580Hz.
 */
function addFeltNote(startSec, durSec, freq, gain, pan, cutoffPeak = 1150, sendRoom = 0.22) {
  const start = Math.round(startSec * SAMPLE_RATE);
  const len = Math.round(durSec * SAMPLE_RATE);
  const lpf = new Biquad();
  const hammerLp = new Biquad();
  hammerLp.setLowPass(380, 0.8);

  let phase = 0;
  const decayRate = 2.15 / Math.max(0.5, durSec);

  for (let n = 0; n < len && start + n < NUM_SAMPLES; n++) {
    const t = n / SAMPLE_RATE;
    // Subtle 3-cent pitch settle on attack for organic felt-piano warmth
    const centOffset = 3.0 * Math.exp(-t * 16);
    const instFreq = freq * Math.pow(2, centOffset / 1200);
    phase += (2 * Math.PI * instFreq) / SAMPLE_RATE;

    // Soft natural felt attack (12ms raised-sine) + warm sustain decay
    const atk = t < 0.012 ? 0.5 * (1 - Math.cos((Math.PI * t) / 0.012)) : 1;
    const relStart = durSec - 0.14;
    const rel = t > relStart ? Math.max(0, 0.5 * (1 + Math.cos((Math.PI * (t - relStart)) / 0.14))) : 1;
    const env = atk * rel * Math.exp(-t * decayRate);

    // Warm harmonic profile (no bright/metallic upper partials)
    const tone =
      Math.sin(phase) +
      0.22 * Math.sin(phase * 2.0) * Math.exp(-t * 1.9) +
      0.04 * Math.sin(phase * 3.0) * Math.exp(-t * 4.5);

    // Soft 16ms felt-hammer thump
    const hammer = t < 0.022
      ? hammerLp.process((rng() * 2 - 1) * Math.sin((Math.PI * t) / 0.022)) * 0.22
      : 0;

    if (n % 24 === 0) {
      const cut = 580 + (cutoffPeak - 580) * Math.exp(-t * 1.65);
      lpf.setLowPass(cut, 0.68);
    }

    const sig = lpf.process((tone * env + hammer * 0.35) * gain);
    addPan(left, right, start + n, sig, pan);
    if (sendRoom > 0) {
      addPan(roomL, roomR, start + n, sig * sendRoom, -pan * 0.45);
    }
  }
}

// =========================================================================
// 1. OPENING: 0.06s Dry Taptic Anchor Click + Intimate Rolled Bm9 Felt Chord
// (Pure silent black canvas — ZERO sci-fi drone bed!)
// =========================================================================
addTapticClick(0.06, 0.36, 460, -0.06);

const bm9 = [
  { t: 0.075, freq: 123.47, gain: 0.20, pan: -0.24, cut: 860 },  // B2
  { t: 0.097, freq: 185.00, gain: 0.16, pan: -0.05, cut: 980 },  // F#3
  { t: 0.119, freq: 220.00, gain: 0.145, pan: 0.10, cut: 1080 }, // A3
  { t: 0.141, freq: 277.18, gain: 0.13, pan: 0.24, cut: 1180 },  // C#4
];
for (const n of bm9) {
  addFeltNote(n.t, 2.55, n.freq, n.gain, n.pan, n.cut, 0.20);
}

// =========================================================================
// 2. MACRO GLIDE ACROSS APEX & RIGHT ±23° EYE PILL (0.62s, 1.20s, 1.78s)
// =========================================================================
addTapticClick(0.62, 0.24, 520, -0.24);
addTapticClick(1.20, 0.26, 580, 0.02);
addFeltNote(1.20, 1.35, 293.66, 0.115, 0.08, 1220, 0.22); // D4 soft felt touch

addTapticClick(1.78, 0.25, 620, 0.26);
addFeltNote(1.78, 1.10, 329.63, 0.105, 0.22, 1280, 0.22); // E4 soft felt touch

// =========================================================================
// 3. DIAGONAL EDGE PIVOT (2.40s): Dry Snap + Warm Gmaj9 Harmonic Shift
// =========================================================================
addTapticClick(2.40, 0.30, 490, 0.16);

const gmaj9 = [
  { t: 2.415, freq: 98.00, gain: 0.22, pan: -0.22, cut: 850 },   // G2
  { t: 2.437, freq: 146.83, gain: 0.16, pan: -0.04, cut: 960 },  // D3
  { t: 2.459, freq: 185.00, gain: 0.145, pan: 0.12, cut: 1080 }, // F#3
  { t: 2.481, freq: 220.00, gain: 0.135, pan: 0.26, cut: 1180 }, // A3
];
for (const n of gmaj9) {
  addFeltNote(n.t, 2.55, n.freq, n.gain, n.pan, n.cut, 0.20);
}

// =========================================================================
// 4. BOTTOM-RIGHT ROUNDED CORNER SWEEP (3.18s, 3.95s)
// =========================================================================
addTapticClick(3.18, 0.25, 540, 0.22);
addTapticClick(3.95, 0.30, 600, 0.30);
addFeltNote(3.95, 1.25, 369.99, 0.115, 0.24, 1300, 0.24); // F#4 soft felt touch

// =========================================================================
// 5. REFINED OPTICAL ZOOM PULL-BACK AIR (4.80s - 5.55s, low-passed 200->1050Hz)
// Gentle, smooth lens movement — ZERO harsh wind hiss!
// =========================================================================
{
  const start = Math.round(4.80 * SAMPLE_RATE);
  const end = Math.round(5.60 * SAMPLE_RATE);
  const lpL = new Biquad();
  const lpR = new Biquad();
  for (let i = start; i < end && i < NUM_SAMPLES; i++) {
    const u = (i - start) / (end - start);
    const env = Math.sin(Math.pow(u, 1.35) * Math.PI);
    const cut = 200 + 850 * Math.pow(u, 1.25);
    if (i % 32 === 0) {
      lpL.setLowPass(cut, 0.85);
      lpR.setLowPass(cut * 1.05, 0.85);
    }
    const nL = lpL.process(pink()) * env * 0.105;
    const nR = lpR.process(pink()) * env * 0.105;
    left[i] += nL;
    right[i] += nR;
  }
}

// =========================================================================
// 6. BRAND FILL LOCKUP (5.55s): Dry Taptic Low-Mid Thud + Magnetic Snap
// =========================================================================
{
  const start = Math.round(5.55 * SAMPLE_RATE);
  const len = Math.round(0.085 * SAMPLE_RATE);
  let phase = 0;
  for (let n = 0; n < len && start + n < NUM_SAMPLES; n++) {
    const t = n / SAMPLE_RATE;
    const freq = 56 + (118 - 56) * Math.exp(-t * 52); // 118Hz -> 56Hz over ~55ms
    phase += (2 * Math.PI * freq) / SAMPLE_RATE;
    const atk = Math.min(1, t / 0.002);
    const env = atk * Math.exp(-t * 48);
    const s = Math.sin(phase) * env * 0.42;
    left[start + n] += s;
    right[start + n] += s;
  }
  addTapticClick(5.55, 0.42, 420, 0.0);
}

// =========================================================================
// 7. "kruz." REVEAL (5.62s): Warm Close-Mic'd Rolled Dmaj9 Resolution Chord
// =========================================================================
const dmaj9 = [
  { t: 5.620, freq: 146.83, gain: 0.24, pan: -0.22, cut: 960 },  // D3
  { t: 5.638, freq: 220.00, gain: 0.185, pan: -0.06, cut: 1120 }, // A3
  { t: 5.656, freq: 277.18, gain: 0.155, pan: 0.06, cut: 1220 },  // C#4
  { t: 5.674, freq: 329.63, gain: 0.145, pan: 0.16, cut: 1280 },  // E4
  { t: 5.692, freq: 369.99, gain: 0.135, pan: 0.24, cut: 1340 },  // F#4
];
for (const n of dmaj9) {
  addFeltNote(n.t, 1.38, n.freq, n.gain, n.pan, n.cut, 0.22);
}

// =========================================================================
// 8. TIGHT SHORT STUDIO ROOM (RT60 ~0.30s, 16% wet — crisp & intimate!)
// =========================================================================
function applyShortRoom(input, combDelays, allpassDelays, feedback, damp) {
  const combs = combDelays.map((d) => ({ buf: new Float32Array(d), idx: 0, store: 0 }));
  const allps = allpassDelays.map((d) => ({ buf: new Float32Array(d), idx: 0 }));
  const out = new Float32Array(input.length);
  for (let i = 0; i < input.length; i++) {
    const x = input[i];
    let acc = 0;
    for (const c of combs) {
      const y = c.buf[c.idx];
      c.store = y * (1 - damp) + c.store * damp;
      c.buf[c.idx] = x + c.store * feedback;
      c.idx = (c.idx + 1) % c.buf.length;
      acc += y;
    }
    let y = acc * 0.25;
    for (const ap of allps) {
      const bufOut = ap.buf[ap.idx];
      const next = -y * 0.5 + bufOut;
      ap.buf[ap.idx] = y + bufOut * 0.5;
      ap.idx = (ap.idx + 1) % ap.buf.length;
      y = next;
    }
    out[i] = y;
  }
  return out;
}

const wetL = applyShortRoom(roomL, [587, 641, 709, 761], [113, 211], 0.48, 0.52);
const wetR = applyShortRoom(roomR, [607, 659, 727, 787], [127, 229], 0.48, 0.52);

for (let i = 0; i < NUM_SAMPLES; i++) {
  left[i] += wetL[i] * 0.16;
  right[i] += wetR[i] * 0.16;
}

// =========================================================================
// 9. FADES, GENTLE WARMTH, & PEAK NORMALIZATION TO -1.5 dBFS
// =========================================================================
const fadeInSamples = Math.round(0.020 * SAMPLE_RATE);  // 20ms
const fadeOutSamples = Math.round(0.320 * SAMPLE_RATE); // 320ms raised-cosine to exact 0.0

let maxAbs = 0;
for (let i = 0; i < NUM_SAMPLES; i++) {
  left[i] = Math.tanh(left[i] * 1.08);
  right[i] = Math.tanh(right[i] * 1.08);

  if (i < fadeInSamples) {
    const g = 0.5 * (1 - Math.cos((Math.PI * i) / fadeInSamples));
    left[i] *= g;
    right[i] *= g;
  }
  const rem = NUM_SAMPLES - 1 - i;
  if (rem < fadeOutSamples) {
    const g = 0.5 * (1 - Math.cos((Math.PI * rem) / fadeOutSamples));
    left[i] *= g;
    right[i] *= g;
  }

  const m = Math.max(Math.abs(left[i]), Math.abs(right[i]));
  if (m > maxAbs) maxAbs = m;
}

const targetPeak = Math.pow(10, -1.5 / 20); // ~0.841 (-1.5 dBFS)
const normGain = maxAbs > 0 ? targetPeak / maxAbs : 1;

let sumSq = 0;
let peakAfter = 0;
let clipped = 0;
const pcm = Buffer.alloc(NUM_SAMPLES * 4);

for (let i = 0; i < NUM_SAMPLES; i++) {
  const sL = left[i] * normGain;
  const sR = right[i] * normGain;
  const p = Math.max(Math.abs(sL), Math.abs(sR));
  if (p > peakAfter) peakAfter = p;
  if (Math.abs(sL) >= 1.0 || Math.abs(sR) >= 1.0) clipped++;
  sumSq += (sL * sL + sR * sR) * 0.5;

  const iL = Math.max(-32768, Math.min(32767, Math.round(sL * 32767)));
  const iR = Math.max(-32768, Math.min(32767, Math.round(sR * 32767)));
  pcm.writeInt16LE(iL, i * 4);
  pcm.writeInt16LE(iR, i * 4 + 2);
}

const header = Buffer.alloc(44);
header.write('RIFF', 0);
header.writeUInt32LE(36 + pcm.length, 4);
header.write('WAVE', 8);
header.write('fmt ', 12);
header.writeUInt32LE(16, 16);
header.writeUInt16LE(1, 20);
header.writeUInt16LE(2, 22);
header.writeUInt32LE(SAMPLE_RATE, 24);
header.writeUInt32LE(SAMPLE_RATE * 4, 28);
header.writeUInt16LE(4, 32);
header.writeUInt16LE(16, 34);
header.write('data', 36);
header.writeUInt32LE(pcm.length, 40);

fs.writeFileSync(outPath, Buffer.concat([header, pcm]));

console.log(`Wrote: ${outPath}`);
console.log(`Duration: ${(NUM_SAMPLES / SAMPLE_RATE).toFixed(3)}s | 48kHz Stereo 16-bit PCM`);
console.log(`Peak: ${(20 * Math.log10(peakAfter)).toFixed(2)} dBFS | RMS: ${(20 * Math.log10(Math.sqrt(sumSq / NUM_SAMPLES))).toFixed(2)} dBFS | Clipped: ${clipped}`);
