/**
 * Kruz AR Lenses & Gen Z Color Filters (14 built-in presets).
 * Face-tracked lenses draw on top of the live <canvas> using MediaPipe FaceLandmarker
 * when loaded (478 3D landmarks + expression blendshapes), and gracefully fall back
 * to centered portrait coordinates when running offline or without WASM support.
 */

export interface KruzLensPreset {
  id: string;
  label: string;
  kind: 'none' | 'ar' | 'filter';
  cssFilter: string;
  accent: string;
  badge?: string;
}

export const KRUZ_AR_LENSES: KruzLensPreset[] = [
  { id: 'none', label: 'Natural', kind: 'none', cssFilter: 'none', accent: '#FFFFFF' },
  // 8 Face-Tracked AR Lenses
  { id: 'puppy', label: 'Puppy', kind: 'ar', cssFilter: 'contrast(1.04) saturate(1.08)', accent: '#F59E0B', badge: 'AR' },
  { id: 'y2k_shades', label: 'Y2K Shades', kind: 'ar', cssFilter: 'contrast(1.06) saturate(1.1)', accent: '#38BDF8', badge: 'AR' },
  { id: 'heart_crown', label: 'Heart Crown', kind: 'ar', cssFilter: 'brightness(1.04) saturate(1.14)', accent: '#F43F5E', badge: 'AR' },
  { id: 'sparkle_blush', label: 'Sparkle Blush', kind: 'ar', cssFilter: 'brightness(1.06) saturate(1.12) contrast(0.98)', accent: '#FB7185', badge: 'AR' },
  { id: 'cyber_visor', label: 'Cyber Visor', kind: 'ar', cssFilter: 'contrast(1.12) saturate(1.25) hue-rotate(-10deg)', accent: '#A855F7', badge: 'AR' },
  { id: 'kruz_flame', label: 'Kruz Flame', kind: 'ar', cssFilter: 'contrast(1.08) saturate(1.22)', accent: '#FF4F04', badge: 'AR' },
  { id: 'angel_halo', label: 'Angel Halo', kind: 'ar', cssFilter: 'brightness(1.08) contrast(0.96)', accent: '#FACC15', badge: 'AR' },
  { id: 'butterfly_glow', label: 'Butterfly', kind: 'ar', cssFilter: 'brightness(1.05) saturate(1.18)', accent: '#C084FC', badge: 'AR' },
  // 6 Aesthetic Color Filters
  { id: 'golden_hour', label: 'Golden Hour', kind: 'filter', cssFilter: 'sepia(0.26) saturate(1.42) brightness(1.06) contrast(1.04)', accent: '#F59E0B' },
  { id: 'lagos_neon', label: 'Lagos Neon', kind: 'filter', cssFilter: 'contrast(1.2) saturate(1.45) hue-rotate(12deg)', accent: '#EC4899' },
  { id: 'vhs_90s', label: '90s VHS', kind: 'filter', cssFilter: 'contrast(1.12) saturate(0.86) sepia(0.18) brightness(0.98)', accent: '#22C55E' },
  { id: 'soft_glow', label: 'Soft Glow', kind: 'filter', cssFilter: 'brightness(1.08) contrast(0.93) saturate(1.08)', accent: '#F9A8D4' },
  { id: 'editorial_bw', label: 'Noir B&W', kind: 'filter', cssFilter: 'grayscale(1) contrast(1.28) brightness(1.02)', accent: '#94A3B8' },
  { id: 'digicam_2005', label: 'Digicam 05', kind: 'filter', cssFilter: 'contrast(1.15) saturate(1.28) sepia(0.12) brightness(1.04)', accent: '#60A5FA' },
];

export interface DetectedFaceAnchor {
  centerX: number;
  centerY: number;
  leftEyeX: number;
  leftEyeY: number;
  rightEyeX: number;
  rightEyeY: number;
  noseX: number;
  noseY: number;
  foreheadY: number;
  mouthX: number;
  mouthY: number;
  eyeDist: number;
  angle: number;
  mouthOpen: boolean;
}

export function fallbackFaceAnchor(w: number, h: number): DetectedFaceAnchor {
  const cx = w * 0.5;
  const cy = h * 0.44;
  const ed = Math.min(w, h) * 0.22;
  return {
    centerX: cx,
    centerY: cy,
    leftEyeX: cx - ed * 0.5,
    leftEyeY: cy - ed * 0.14,
    rightEyeX: cx + ed * 0.5,
    rightEyeY: cy - ed * 0.14,
    noseX: cx,
    noseY: cy + ed * 0.16,
    foreheadY: cy - ed * 0.85,
    mouthX: cx,
    mouthY: cy + ed * 0.52,
    eyeDist: ed,
    angle: 0,
    mouthOpen: false,
  };
}

let landmarkerPromise: Promise<any | null> | null = null;

/**
 * Lazily attempts to load MediaPipe FaceLandmarker from CDN without inflating main bundle.
 * Returns null cleanly if offline or blocked by CSP.
 */
export function loadOptionalFaceLandmarker(): Promise<any | null> {
  if (landmarkerPromise) return landmarkerPromise;
  landmarkerPromise = (async () => {
    try {
      const modUrl = 'https://cdn.jsdelivr.net/npm/@mediapipe/tasks-vision@0.10.18/vision_bundle.mjs';
      const vision: any = await import(/* @vite-ignore */ modUrl);
      const fileset = await vision.FilesetResolver.forVisionTasks(
        'https://cdn.jsdelivr.net/npm/@mediapipe/tasks-vision@0.10.18/wasm',
      );
      return await vision.FaceLandmarker.createFromOptions(fileset, {
        baseOptions: {
          modelAssetPath:
            'https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task',
          delegate: 'GPU',
        },
        outputFaceBlendshapes: true,
        runningMode: 'VIDEO',
        numFaces: 1,
      });
    } catch {
      return null;
    }
  })();
  return landmarkerPromise;
}

export function extractAnchorFromLandmarks(
  landmarks: Array<{ x: number; y: number }>,
  blendshapes: Array<{ categoryName: string; score: number }> | undefined,
  w: number,
  h: number,
  mirrored: boolean,
): DetectedFaceAnchor {
  const px = (idx: number) => (mirrored ? 1 - landmarks[idx].x : landmarks[idx].x) * w;
  const py = (idx: number) => landmarks[idx].y * h;
  const lx = px(33), ly = py(33);
  const rx = px(263), ry = py(263);
  const eyeDist = Math.max(24, Math.hypot(rx - lx, ry - ly));
  const angle = Math.atan2(ry - ly, rx - lx);
  const jawOpen = (blendshapes || []).find((b) => b.categoryName === 'jawOpen')?.score ?? 0;
  return {
    centerX: (lx + rx) / 2,
    centerY: (ly + ry) / 2,
    leftEyeX: mirrored ? rx : lx,
    leftEyeY: mirrored ? ry : ly,
    rightEyeX: mirrored ? lx : rx,
    rightEyeY: mirrored ? ly : ry,
    noseX: px(1),
    noseY: py(1),
    foreheadY: py(10),
    mouthX: px(13),
    mouthY: (py(13) + py(14)) / 2,
    eyeDist,
    angle,
    mouthOpen: jawOpen > 0.35,
  };
}

/** Draws the selected AR Lens or VHS overlay onto the live or capture canvas. */
export function drawArLensOverlay(
  ctx: CanvasRenderingContext2D,
  lensId: string,
  anchor: DetectedFaceAnchor,
  w: number,
  h: number,
  timeSec: number,
) {
  if (!lensId || lensId === 'none') return;

  if (lensId === 'vhs_90s') {
    ctx.save();
    ctx.fillStyle = 'rgba(255,255,255,0.04)';
    for (let y = 0; y < h; y += 6) ctx.fillRect(0, y, w, 2);
    ctx.fillStyle = 'rgba(255,255,255,0.92)';
    ctx.font = `700 ${Math.max(14, Math.round(w * 0.035))}px ui-monospace, monospace`;
    const now = new Date();
    const stamp = `PLAY ▶  ${now.toLocaleDateString('en-GB')}  ${now.toTimeString().slice(0, 8)}`;
    ctx.fillText(stamp, w * 0.06, h * 0.92);
    ctx.restore();
    return;
  }

  const ed = anchor.eyeDist;
  ctx.save();
  ctx.translate(anchor.centerX, anchor.centerY);
  ctx.rotate(anchor.angle);

  if (lensId === 'y2k_shades') {
    ctx.fillStyle = 'rgba(12,12,18,0.88)';
    ctx.strokeStyle = '#38BDF8';
    ctx.lineWidth = Math.max(2, ed * 0.04);
    const lw = ed * 0.68;
    const lh = ed * 0.38;
    ctx.beginPath();
    ctx.roundRect(-lw - ed * 0.06, -lh * 0.5, lw, lh, lh * 0.35);
    ctx.roundRect(ed * 0.06, -lh * 0.5, lw, lh, lh * 0.35);
    ctx.fill();
    ctx.stroke();
    // Bridge
    ctx.fillRect(-ed * 0.08, -lh * 0.14, ed * 0.16, lh * 0.16);
    // Specular glare
    ctx.fillStyle = 'rgba(255,255,255,0.28)';
    ctx.fillRect(-lw * 0.85, -lh * 0.32, lw * 0.25, lh * 0.14);
    ctx.fillRect(ed * 0.22, -lh * 0.32, lw * 0.25, lh * 0.14);
  } else if (lensId === 'cyber_visor') {
    const grad = ctx.createLinearGradient(-ed * 0.9, 0, ed * 0.9, 0);
    grad.addColorStop(0, 'rgba(168,85,247,0.82)');
    grad.addColorStop(0.5, 'rgba(255,79,4,0.82)');
    grad.addColorStop(1, 'rgba(56,189,248,0.82)');
    ctx.fillStyle = grad;
    ctx.beginPath();
    ctx.roundRect(-ed * 0.92, -ed * 0.26, ed * 1.84, ed * 0.44, ed * 0.14);
    ctx.fill();
    ctx.strokeStyle = 'rgba(255,255,255,0.8)';
    ctx.lineWidth = 2;
    ctx.stroke();
  } else if (lensId === 'puppy') {
    // Floppy ears
    ctx.fillStyle = '#8B5A2B';
    ctx.beginPath();
    ctx.ellipse(-ed * 0.98, -ed * 0.78, ed * 0.34, ed * 0.62, -0.35, 0, Math.PI * 2);
    ctx.ellipse(ed * 0.98, -ed * 0.78, ed * 0.34, ed * 0.62, 0.35, 0, Math.PI * 2);
    ctx.fill();
    // Nose
    const ny = anchor.noseY - anchor.centerY;
    ctx.fillStyle = '#2B1B12';
    ctx.beginPath();
    ctx.ellipse(0, ny, ed * 0.22, ed * 0.15, 0, 0, Math.PI * 2);
    ctx.fill();
    // Animated tongue when mouth opens
    if (anchor.mouthOpen || Math.sin(timeSec * 3) > 0.92) {
      const my = anchor.mouthY - anchor.centerY;
      ctx.fillStyle = '#FB7185';
      ctx.beginPath();
      ctx.ellipse(0, my + ed * 0.26, ed * 0.17, ed * 0.28, 0, 0, Math.PI * 2);
      ctx.fill();
    }
  } else if (lensId === 'heart_crown') {
    const count = 5;
    for (let i = 0; i < count; i++) {
      const t = (i / (count - 1)) - 0.5;
      const hx = t * ed * 1.75;
      const hy = -ed * 1.15 - Math.cos(t * Math.PI) * ed * 0.28 + Math.sin(timeSec * 3 + i) * 4;
      ctx.font = `${Math.round(ed * 0.38)}px serif`;
      ctx.textAlign = 'center';
      ctx.fillText('❤️', hx, hy);
    }
  } else if (lensId === 'sparkle_blush') {
    const ny = anchor.noseY - anchor.centerY;
    const gL = ctx.createRadialGradient(-ed * 0.62, ny, 2, -ed * 0.62, ny, ed * 0.36);
    gL.addColorStop(0, 'rgba(251,113,133,0.48)');
    gL.addColorStop(1, 'rgba(251,113,133,0)');
    ctx.fillStyle = gL;
    ctx.beginPath();
    ctx.arc(-ed * 0.62, ny, ed * 0.36, 0, Math.PI * 2);
    ctx.fill();
    const gR = ctx.createRadialGradient(ed * 0.62, ny, 2, ed * 0.62, ny, ed * 0.36);
    gR.addColorStop(0, 'rgba(251,113,133,0.48)');
    gR.addColorStop(1, 'rgba(251,113,133,0)');
    ctx.fillStyle = gR;
    ctx.beginPath();
    ctx.arc(ed * 0.62, ny, ed * 0.36, 0, Math.PI * 2);
    ctx.fill();
    ctx.font = `${Math.round(ed * 0.28)}px serif`;
    ctx.textAlign = 'center';
    ctx.fillText('✨', -ed * 0.85, ny - ed * 0.35 + Math.sin(timeSec * 4) * 3);
    ctx.fillText('✨', ed * 0.85, ny - ed * 0.35 - Math.sin(timeSec * 4) * 3);
  } else if (lensId === 'kruz_flame') {
    const pulse = 1 + Math.sin(timeSec * 5) * 0.08;
    ctx.font = `${Math.round(ed * 0.72 * pulse)}px serif`;
    ctx.textAlign = 'center';
    ctx.fillText('🔥', 0, -ed * 1.1);
    ctx.strokeStyle = 'rgba(255,79,4,0.65)';
    ctx.lineWidth = Math.max(3, ed * 0.06);
    ctx.beginPath();
    ctx.ellipse(0, -ed * 1.18, ed * 0.92, ed * 0.18, 0, 0, Math.PI * 2);
    ctx.stroke();
  } else if (lensId === 'angel_halo') {
    ctx.strokeStyle = '#FDE047';
    ctx.shadowColor = '#FACC15';
    ctx.shadowBlur = 16;
    ctx.lineWidth = Math.max(4, ed * 0.075);
    ctx.beginPath();
    ctx.ellipse(0, -ed * 1.2 + Math.sin(timeSec * 2.5) * 5, ed * 0.82, ed * 0.22, 0, 0, Math.PI * 2);
    ctx.stroke();
  } else if (lensId === 'butterfly_glow') {
    const ny = anchor.noseY - anchor.centerY;
    ctx.font = `${Math.round(ed * 0.42)}px serif`;
    ctx.textAlign = 'center';
    ctx.fillText('🦋', -ed * 0.75, ny - ed * 0.18 + Math.sin(timeSec * 5) * 4);
    ctx.fillText('🦋', ed * 0.8, -ed * 0.95 - Math.sin(timeSec * 4) * 4);
  }

  ctx.restore();
}
