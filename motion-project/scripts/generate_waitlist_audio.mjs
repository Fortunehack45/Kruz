/**
 * Studio Tactile UI Foley & Brand Impact Sound Designer for Kruz Waitlist Promo (630f @ 60fps = 10.50s)
 * Punchy, modern, non-AI-ish sound design: clean sub-thump hits on Kruz brand cuts,
 * crisp realistic mechanical keystrokes on @yourname, physical tactile button press,
 * silky air sweeps, and a sleek warm two-note brand lockup resonance.
 */
import fs from 'node:fs';
import path from 'node:path';

const SAMPLE_RATE = 48000;
const FPS = 60;
const TOTAL_FRAMES = 630;
const DURATION_S = TOTAL_FRAMES / FPS; // 10.50s
const NUM_SAMPLES = Math.ceil(SAMPLE_RATE * DURATION_S);

const left = new Float32Array(NUM_SAMPLES);
const right = new Float32Array(NUM_SAMPLES);

let seed = 0x7c391a5d;
function rand() {
  seed = (seed * 1664525 + 1013904223) >>> 0;
  return (seed / 0xffffffff) * 2 - 1;
}

function f2s(frame) {
  return Math.floor((frame / FPS) * SAMPLE_RATE);
}

function addStereo(idx, lVal, rVal) {
  if (idx >= 0 && idx < NUM_SAMPLES) {
    left[idx] += lVal;
    right[idx] += rVal;
  }
}

/** Tight modern sub-bass punch (sleek editorial cut impact — warm, controlled, zero boominess) */
function addSubHit(startFrame, startHz = 115, endHz = 44, durationSec = 0.24, gain = 0.34) {
  const start = f2s(startFrame);
  const len = Math.floor(durationSec * SAMPLE_RATE);
  let phase = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SAMPLE_RATE;
    const freq = endHz + (startHz - endHz) * Math.exp(-t * 28);
    phase += (2 * Math.PI * freq) / SAMPLE_RATE;
    const env = Math.min(1, t / 0.003) * Math.exp(-t * (5.2 / durationSec));
    const sig = Math.sin(phase) * env * gain;
    addStereo(start + i, sig, sig);
  }
}

/** Silky filtered air whoosh */
function addAirWhoosh(startFrame, durationSec, gain, startHz, endHz, pan = 0) {
  const start = f2s(startFrame);
  const len = Math.floor(durationSec * SAMPLE_RATE);
  let y1 = 0;
  let y2 = 0;
  const panL = Math.cos(((pan + 1) * Math.PI) / 4);
  const panR = Math.sin(((pan + 1) * Math.PI) / 4);

  for (let i = 0; i < len; i++) {
    const t = i / len;
    const env = Math.sin(Math.PI * t) ** 1.7;
    const freq = startHz + (endHz - startHz) * (t * t * (3 - 2 * t));
    const w0 = (2 * Math.PI * freq) / SAMPLE_RATE;
    const a = Math.min(0.42, Math.max(0.012, w0));
    const x = rand();
    y1 += a * (x - y1);
    y2 += a * 0.62 * (y1 - y2);
    const sample = (y1 - y2) * 2.1 * env * gain;
    addStereo(start + i, sample * panL, sample * panR);
  }
}

/** Tactile organic UI pop (clean woody-glass snap) */
function addTactilePop(startFrame, freqStart, freqEnd, durationSec, gain, pan = 0) {
  const start = f2s(startFrame);
  const len = Math.floor(durationSec * SAMPLE_RATE);
  let phase = 0;
  const panL = Math.cos(((pan + 1) * Math.PI) / 4);
  const panR = Math.sin(((pan + 1) * Math.PI) / 4);

  for (let i = 0; i < len; i++) {
    const t = i / SAMPLE_RATE;
    const freq = freqStart + (freqEnd - freqStart) * (1 - Math.exp(-t * 34));
    phase += (2 * Math.PI * freq) / SAMPLE_RATE;
    const attack = Math.min(1, t / 0.0025);
    const decay = Math.exp(-t * (7.5 / durationSec));
    const body = Math.sin(phase) * 0.85 + Math.sin(phase * 2) * 0.12;
    const sample = body * attack * decay * gain;
    addStereo(start + i, sample * panL, sample * panR);
  }
}

/** Authentic crisp mechanical keycap click */
function addKeyClick(startFrame, pitchShift = 1.0, gain = 0.3, pan = 0) {
  const start = f2s(startFrame);
  const len = Math.floor(0.032 * SAMPLE_RATE);
  let lp = 0;
  let hpPrev = 0;
  const panL = Math.cos(((pan + 1) * Math.PI) / 4);
  const panR = Math.sin(((pan + 1) * Math.PI) / 4);

  for (let i = 0; i < len; i++) {
    const t = i / SAMPLE_RATE;
    const thock = Math.sin(2 * Math.PI * (310 * pitchShift * Math.exp(-t * 38)) * t) * Math.exp(-t * 160);
    const click = Math.sin(2 * Math.PI * (2600 * pitchShift) * t) * Math.exp(-t * 480);
    const n = rand();
    lp += 0.3 * (n - lp);
    const hp = lp - hpPrev;
    hpPrev = lp * 0.62;
    const snap = hp * Math.exp(-t * 400) * 0.72;
    const sample = (thock * 0.52 + click * 0.24 + snap * 0.58) * gain;
    addStereo(start + i, sample * panL, sample * panR);
  }
}

/** Physical button press + crisp tactile release click */
function addButtonPress(startFrame, gain = 0.34) {
  addKeyClick(startFrame, 0.78, gain, 0.15);
  addTactilePop(startFrame + 3, 520, 920, 0.12, gain * 0.55, 0.15);
}

/** Warm minimal matte-glass resonance tone */
function addWarmTone(startFrame, freq, durationSec, gain, pan = 0) {
  const start = f2s(startFrame);
  const len = Math.floor(durationSec * SAMPLE_RATE);
  const panL = Math.cos(((pan + 1) * Math.PI) / 4);
  const panR = Math.sin(((pan + 1) * Math.PI) / 4);

  for (let i = 0; i < len; i++) {
    const t = i / SAMPLE_RATE;
    const attack = 1 - Math.exp(-t * 85);
    const env1 = Math.exp(-t * 2.4);
    const env2 = Math.exp(-t * 6.0);
    const sig = (Math.sin(2 * Math.PI * freq * t) * env1 * 0.86 + Math.sin(2 * Math.PI * freq * 2 * t) * env2 * 0.12) * attack * gain;
    addStereo(start + i, sig * panL, sig * panR);
  }
}

// ═══════════════════════════════════════════════════════════════════════
// CHOREOGRAPHED KRUZ SOUND TIMELINE (Synced frame-for-frame to 630f)
// ═══════════════════════════════════════════════════════════════════════

// BEAT 1 (f=0..92): Orange opening impact -> Black card morphs open -> Orange checkmark snap
addSubHit(4, 120, 48, 0.24, 0.28);
addAirWhoosh(5, 0.38, 0.32, 240, 920, 0);
addTactilePop(52, 440, 820, 0.13, 0.22, 0.16);
addWarmTone(53, 880, 0.52, 0.11, 0.16); // A5 clean crisp pop

// BEAT 2 (f=93..221): Crisp cut to white -> 8 keystrokes ("yourname") -> Available -> Claim press -> Sweep right
addAirWhoosh(91, 0.22, 0.22, 700, 320, 0);
addTactilePop(102, 360, 580, 0.09, 0.1, -0.2);

const KEYSTROKE_FRAMES = [114, 120, 125, 131, 137, 143, 149, 156];
KEYSTROKE_FRAMES.forEach((kf, i) => {
  const pitch = 0.94 + ((i * 31) % 13) * 0.012;
  const pan = -0.16 + (i / KEYSTROKE_FRAMES.length) * 0.32;
  addKeyClick(kf, pitch, 0.32 + (i % 2 === 0 ? 0.03 : 0), pan);
});

// Available pops softly
addTactilePop(166, 560, 920, 0.11, 0.16, 0.2);
// Tactile Claim button press -> orange Claimed
addButtonPress(183, 0.36);
addSubHit(186, 108, 46, 0.18, 0.22);
// Horizontal right sweep whoosh
addAirWhoosh(202, 0.36, 0.38, 280, 1320, 0.28);

// BEAT 3 (f=222..326): Cut to Matte Black -> "Claim first" -> slot roll -> "Claim yours"
addSubHit(222, 118, 44, 0.24, 0.28);
addAirWhoosh(268, 0.28, 0.24, 340, 1060, 0);
addTactilePop(274, 460, 860, 0.14, 0.2, 0.06);
addSubHit(274, 105, 48, 0.16, 0.18);

// BEAT 4 (f=327..416): Cut to White -> 3 staggered Kruz handle cards
addAirWhoosh(324, 0.38, 0.32, 240, 940, 0);
addTactilePop(328, 392, 620, 0.12, 0.16, -0.16);
addTactilePop(333, 493.88, 760, 0.13, 0.19, 0.0); // Hero matte black center card
addTactilePop(338, 587.33, 920, 0.12, 0.16, 0.16);

// BEAT 5 (f=417..530): Cut to Matte Black -> Spot Pass locks in -> Macro camera zoom-in
addSubHit(417, 132, 42, 0.32, 0.38);
addAirWhoosh(416, 0.34, 0.3, 260, 920, 0);
// Macro camera punch-in swoosh at f=468
addAirWhoosh(466, 0.42, 0.34, 220, 1260, 0);
addSubHit(469, 98, 44, 0.22, 0.22);

// BEAT 6 (f=514..630): Spot Pass expands edge-to-edge -> Full-bleed Kruz Orange Lockup + "Reserve now ↗"
addAirWhoosh(512, 0.44, 0.4, 260, 1400, 0);
addSubHit(532, 128, 44, 0.36, 0.36);

// Sleek modern warm 3-note brand cadence (confident, clean, iconic — not toy-like!)
addWarmTone(536, 440.0, 1.35, 0.14, -0.18); // A4
addWarmTone(544, 659.25, 1.35, 0.14, 0.06); // E5
addWarmTone(562, 880.0, 1.4, 0.14, 0.2); // A5 (lands right with arrow ↗)
addTactilePop(564, 580, 1020, 0.12, 0.15, 0.2);

// ── Clean soft limiter + gentle tail fade ──
let peak = 0;
for (let i = 0; i < NUM_SAMPLES; i++) {
  const tailFade = i > NUM_SAMPLES - 9600 ? (NUM_SAMPLES - i) / 9600 : 1;
  left[i] = Math.tanh(left[i] * 1.1) * tailFade;
  right[i] = Math.tanh(right[i] * 1.1) * tailFade;
  peak = Math.max(peak, Math.abs(left[i]), Math.abs(right[i]));
}
const norm = peak > 0.92 ? 0.92 / peak : 1.0;

const outDir = path.resolve(process.cwd(), 'public', 'audio');
fs.mkdirSync(outDir, { recursive: true });
const outPath = path.join(outDir, 'kruz-waitlist-sound.wav');

const dataSize = NUM_SAMPLES * 4;
const buf = Buffer.alloc(44 + dataSize);
buf.write('RIFF', 0);
buf.writeUInt32LE(36 + dataSize, 4);
buf.write('WAVE', 8);
buf.write('fmt ', 12);
buf.writeUInt32LE(16, 16);
buf.writeUInt16LE(1, 20);
buf.writeUInt16LE(2, 22);
buf.writeUInt32LE(SAMPLE_RATE, 24);
buf.writeUInt32LE(SAMPLE_RATE * 4, 28);
buf.writeUInt16LE(4, 32);
buf.writeUInt16LE(16, 34);
buf.write('data', 36);
buf.writeUInt32LE(dataSize, 40);

for (let i = 0; i < NUM_SAMPLES; i++) {
  const l16 = Math.max(-32768, Math.min(32767, Math.round(left[i] * norm * 32767)));
  const r16 = Math.max(-32768, Math.min(32767, Math.round(right[i] * norm * 32767)));
  buf.writeInt16LE(l16, 44 + i * 4);
  buf.writeInt16LE(r16, 44 + i * 4 + 2);
}

fs.writeFileSync(outPath, buf);
console.log(`Generated Kruz studio UI audio: ${outPath} (${(buf.length / 1024).toFixed(1)} KB, ${DURATION_S.toFixed(2)}s @ 48kHz)`);
