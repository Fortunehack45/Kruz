/**
 * Kruz AR Lenses & Photographic Color Filters (14 built-in presets).
 * - Uses MediaPipe FaceLandmarker (478 3D landmarks + blendshapes) with GPU -> CPU fallback.
 * - Projects normalized landmarks through the exact video cover-crop rectangle so AR overlays
 *   stay locked to eyes, temples, cheeks, nose, forehead, and mouth on every aspect ratio.
 * - Sorts eye corners in screen space BEFORE computing roll angle to prevent 180-deg flip on selfie cams.
 * - Renders custom vector/gradient/blend-mode artwork (ZERO system emojis).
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
  // 8 Face-Tracked Vector AR Lenses
  { id: 'y2k_shades', label: 'Chrome Y2K', kind: 'ar', cssFilter: 'contrast(1.06) saturate(1.08)', accent: '#38BDF8', badge: 'AR' },
  { id: 'cyber_visor', label: 'Cyber Visor', kind: 'ar', cssFilter: 'contrast(1.1) saturate(1.22) hue-rotate(-8deg)', accent: '#A855F7', badge: 'AR' },
  { id: 'sparkle_blush', label: 'Soft Glam', kind: 'ar', cssFilter: 'brightness(1.05) saturate(1.1) contrast(0.97)', accent: '#FB7185', badge: 'AR' },
  { id: 'cat_glam', label: 'Velvet Cat', kind: 'ar', cssFilter: 'brightness(1.04) contrast(1.05) saturate(1.08)', accent: '#F472B6', badge: 'AR' },
  { id: 'puppy', label: 'Puppy', kind: 'ar', cssFilter: 'contrast(1.03) saturate(1.08)', accent: '#F59E0B', badge: 'AR' },
  { id: 'kruz_flame', label: 'Kruz Aura', kind: 'ar', cssFilter: 'contrast(1.07) saturate(1.18)', accent: '#FF4F04', badge: 'AR' },
  { id: 'angel_halo', label: 'Golden Halo', kind: 'ar', cssFilter: 'brightness(1.06) contrast(0.97)', accent: '#FDE047', badge: 'AR' },
  { id: 'butterfly_glow', label: 'Monarch', kind: 'ar', cssFilter: 'brightness(1.04) saturate(1.16)', accent: '#C084FC', badge: 'AR' },
  // 6 Photographic Color Grades
  { id: 'golden_hour', label: 'Golden Hour', kind: 'filter', cssFilter: 'sepia(0.24) saturate(1.36) brightness(1.05) contrast(1.04)', accent: '#F59E0B' },
  { id: 'lagos_neon', label: 'Lagos Neon', kind: 'filter', cssFilter: 'contrast(1.16) saturate(1.35) hue-rotate(8deg)', accent: '#EC4899' },
  { id: 'vhs_90s', label: '90s VHS', kind: 'filter', cssFilter: 'contrast(1.1) saturate(0.84) sepia(0.16) brightness(0.98)', accent: '#22C55E' },
  { id: 'soft_glow', label: 'Soft Glow', kind: 'filter', cssFilter: 'brightness(1.07) contrast(0.94) saturate(1.06)', accent: '#F9A8D4' },
  { id: 'editorial_bw', label: 'Noir B&W', kind: 'filter', cssFilter: 'grayscale(1) contrast(1.26) brightness(1.02)', accent: '#94A3B8' },
  { id: 'digicam_2005', label: 'Digicam 05', kind: 'filter', cssFilter: 'contrast(1.14) saturate(1.24) sepia(0.1) brightness(1.03)', accent: '#60A5FA' },
];

export interface VideoCropRect {
  sx: number;
  sy: number;
  sw: number;
  sh: number;
  vw: number;
  vh: number;
}

export interface Point2D {
  x: number;
  y: number;
}

export interface DetectedFaceAnchor {
  leftEye: Point2D;
  rightEye: Point2D;
  eyeCenter: Point2D;
  noseBridge: Point2D;
  noseTip: Point2D;
  forehead: Point2D;
  chin: Point2D;
  leftTemple: Point2D;
  rightTemple: Point2D;
  leftCheek: Point2D;
  rightCheek: Point2D;
  mouthCenter: Point2D;
  eyeDist: number;
  mouthWidth: number;
  faceWidth: number;
  faceHeight: number;
  angle: number;
  jawOpen: number;
  smile: number;
  tracked: boolean;
}

let landmarkerPromise: Promise<any | null> | null = null;

/**
 * Lazily loads MediaPipe FaceLandmarker from pinned CDN with GPU -> CPU fallback.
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
      const modelUrl =
        'https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task';
      try {
        return await vision.FaceLandmarker.createFromOptions(fileset, {
          baseOptions: { modelAssetPath: modelUrl, delegate: 'GPU' },
          outputFaceBlendshapes: true,
          runningMode: 'VIDEO',
          numFaces: 1,
        });
      } catch {
        return await vision.FaceLandmarker.createFromOptions(fileset, {
          baseOptions: { modelAssetPath: modelUrl, delegate: 'CPU' },
          outputFaceBlendshapes: true,
          runningMode: 'VIDEO',
          numFaces: 1,
        });
      }
    } catch {
      return null;
    }
  })();
  return landmarkerPromise;
}

function projectLm(
  lm: { x: number; y: number },
  w: number,
  h: number,
  mirrored: boolean,
  crop: VideoCropRect,
): Point2D {
  const rawX = (lm.x * crop.vw - crop.sx) / Math.max(1, crop.sw);
  const rawY = (lm.y * crop.vh - crop.sy) / Math.max(1, crop.sh);
  return {
    x: (mirrored ? 1 - rawX : rawX) * w,
    y: rawY * h,
  };
}

export function extractAnchorFromLandmarks(
  landmarks: Array<{ x: number; y: number }>,
  blendshapes: Array<{ categoryName: string; score: number }> | undefined,
  w: number,
  h: number,
  mirrored: boolean,
  crop: VideoCropRect,
): DetectedFaceAnchor {
  const pt = (idx: number) => projectLm(landmarks[idx], w, h, mirrored, crop);

  // Outer eye corners: sort in screen X so angle is ALWAYS upright [-pi/2, pi/2]
  const raw33 = pt(33);
  const raw263 = pt(263);
  const leftEye = raw33.x <= raw263.x ? raw33 : raw263;
  const rightEye = raw33.x <= raw263.x ? raw263 : raw33;

  const rawLeftTemple = pt(127);
  const rawRightTemple = pt(356);
  const leftTemple = rawLeftTemple.x <= rawRightTemple.x ? rawLeftTemple : rawRightTemple;
  const rightTemple = rawLeftTemple.x <= rawRightTemple.x ? rawRightTemple : rawLeftTemple;

  const rawLeftCheek = pt(50);
  const rawRightCheek = pt(280);
  const leftCheek = rawLeftCheek.x <= rawRightCheek.x ? rawLeftCheek : rawRightCheek;
  const rightCheek = rawLeftCheek.x <= rawRightCheek.x ? rawRightCheek : rawLeftCheek;

  const mLeft = pt(61);
  const mRight = pt(291);
  const mTop = pt(13);
  const mBot = pt(14);
  const fLeft = pt(234);
  const fRight = pt(454);
  const forehead = pt(10);
  const chin = pt(152);
  const noseBridge = pt(168);
  const noseTip = pt(1);

  const eyeDist = Math.max(20, Math.hypot(rightEye.x - leftEye.x, rightEye.y - leftEye.y));
  const angle = Math.atan2(rightEye.y - leftEye.y, rightEye.x - leftEye.x);
  const bs = (name: string) => (blendshapes || []).find((b) => b.categoryName === name)?.score ?? 0;

  return {
    leftEye,
    rightEye,
    eyeCenter: { x: (leftEye.x + rightEye.x) * 0.5, y: (leftEye.y + rightEye.y) * 0.5 },
    noseBridge,
    noseTip,
    forehead,
    chin,
    leftTemple,
    rightTemple,
    leftCheek,
    rightCheek,
    mouthCenter: { x: (mTop.x + mBot.x) * 0.5, y: (mTop.y + mBot.y) * 0.5 },
    eyeDist,
    mouthWidth: Math.max(16, Math.hypot(mRight.x - mLeft.x, mRight.y - mLeft.y)),
    faceWidth: Math.max(40, Math.hypot(fRight.x - fLeft.x, fRight.y - fLeft.y)),
    faceHeight: Math.max(50, Math.hypot(chin.x - forehead.x, chin.y - forehead.y)),
    angle,
    jawOpen: bs('jawOpen'),
    smile: (bs('mouthSmileLeft') + bs('mouthSmileRight')) * 0.5,
    tracked: true,
  };
}

function lerp(a: number, b: number, t: number): number {
  return a + (b - a) * t;
}

function lerpPt(a: Point2D, b: Point2D, t: number): Point2D {
  return { x: lerp(a.x, b.x, t), y: lerp(a.y, b.y, t) };
}

function lerpAngle(a: number, b: number, t: number): number {
  let diff = ((b - a + Math.PI) % (Math.PI * 2)) - Math.PI;
  if (diff < -Math.PI) diff += Math.PI * 2;
  return a + diff * t;
}

export function smoothFaceAnchor(
  prev: DetectedFaceAnchor | null,
  next: DetectedFaceAnchor,
  alpha = 0.44,
): DetectedFaceAnchor {
  if (!prev) return next;
  return {
    leftEye: lerpPt(prev.leftEye, next.leftEye, alpha),
    rightEye: lerpPt(prev.rightEye, next.rightEye, alpha),
    eyeCenter: lerpPt(prev.eyeCenter, next.eyeCenter, alpha),
    noseBridge: lerpPt(prev.noseBridge, next.noseBridge, alpha),
    noseTip: lerpPt(prev.noseTip, next.noseTip, alpha),
    forehead: lerpPt(prev.forehead, next.forehead, alpha),
    chin: lerpPt(prev.chin, next.chin, alpha),
    leftTemple: lerpPt(prev.leftTemple, next.leftTemple, alpha),
    rightTemple: lerpPt(prev.rightTemple, next.rightTemple, alpha),
    leftCheek: lerpPt(prev.leftCheek, next.leftCheek, alpha),
    rightCheek: lerpPt(prev.rightCheek, next.rightCheek, alpha),
    mouthCenter: lerpPt(prev.mouthCenter, next.mouthCenter, alpha),
    eyeDist: lerp(prev.eyeDist, next.eyeDist, alpha),
    mouthWidth: lerp(prev.mouthWidth, next.mouthWidth, alpha),
    faceWidth: lerp(prev.faceWidth, next.faceWidth, alpha),
    faceHeight: lerp(prev.faceHeight, next.faceHeight, alpha),
    angle: lerpAngle(prev.angle, next.angle, alpha),
    jawOpen: lerp(prev.jawOpen, next.jawOpen, 0.55),
    smile: lerp(prev.smile, next.smile, 0.55),
    tracked: true,
  };
}

function drawFourPointStar(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  r: number,
  fill: string,
  rotation = 0,
) {
  ctx.save();
  ctx.translate(x, y);
  ctx.rotate(rotation);
  ctx.fillStyle = fill;
  ctx.beginPath();
  for (let i = 0; i < 8; i++) {
    const rad = i % 2 === 0 ? r : r * 0.24;
    const a = (i * Math.PI) / 4;
    if (i === 0) ctx.moveTo(Math.cos(a) * rad, Math.sin(a) * rad);
    else ctx.lineTo(Math.cos(a) * rad, Math.sin(a) * rad);
  }
  ctx.closePath();
  ctx.fill();
  ctx.restore();
}

function drawButterfly(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  size: number,
  flap: number,
  hueA: string,
  hueB: string,
  tilt: number,
) {
  ctx.save();
  ctx.translate(x, y);
  ctx.rotate(tilt);
  const wScale = 0.48 + 0.52 * Math.abs(Math.cos(flap));
  for (const side of [-1, 1]) {
    ctx.save();
    ctx.scale(side * wScale, 1);
    const g = ctx.createRadialGradient(size * 0.4, -size * 0.2, 2, size * 0.5, -size * 0.1, size * 1.1);
    g.addColorStop(0, hueA);
    g.addColorStop(1, hueB);
    ctx.fillStyle = g;
    ctx.beginPath();
    ctx.moveTo(0, 0);
    ctx.bezierCurveTo(size * 0.5, -size * 0.95, size * 1.25, -size * 0.55, size * 0.9, size * 0.1);
    ctx.bezierCurveTo(size * 0.55, size * 0.2, size * 0.2, size * 0.12, 0, 0);
    ctx.fill();
    ctx.beginPath();
    ctx.moveTo(0, size * 0.04);
    ctx.bezierCurveTo(size * 0.65, size * 0.12, size * 0.78, size * 0.72, size * 0.22, size * 0.62);
    ctx.bezierCurveTo(size * 0.08, size * 0.55, 0, size * 0.3, 0, size * 0.04);
    ctx.fill();
    ctx.strokeStyle = 'rgba(255,255,255,0.55)';
    ctx.lineWidth = Math.max(0.8, size * 0.04);
    ctx.stroke();
    ctx.restore();
  }
  ctx.fillStyle = '#1E1B4B';
  ctx.beginPath();
  ctx.ellipse(0, size * 0.14, size * 0.08, size * 0.36, 0, 0, Math.PI * 2);
  ctx.fill();
  ctx.restore();
}

/** Transforms a world point into local face coordinates centered at eyeCenter rotated by -angle. */
function toLocal(p: Point2D, origin: Point2D, angle: number): Point2D {
  const dx = p.x - origin.x;
  const dy = p.y - origin.y;
  const c = Math.cos(-angle);
  const s = Math.sin(-angle);
  return { x: dx * c - dy * s, y: dx * s + dy * c };
}

/** Draws photographic split-tones, blooms, and vintage film overlays for color filters. */
export function drawFilterGradeOverlay(
  ctx: CanvasRenderingContext2D,
  lensId: string,
  w: number,
  h: number,
  timeSec: number,
) {
  if (!lensId || lensId === 'none') return;
  ctx.save();
  if (lensId === 'golden_hour') {
    const g = ctx.createLinearGradient(0, 0, w, h);
    g.addColorStop(0, 'rgba(255, 166, 43, 0.20)');
    g.addColorStop(0.55, 'rgba(255, 108, 28, 0.08)');
    g.addColorStop(1, 'rgba(65, 28, 60, 0.16)');
    ctx.globalCompositeOperation = 'soft-light';
    ctx.fillStyle = g;
    ctx.fillRect(0, 0, w, h);
    const flare = ctx.createRadialGradient(w * 0.82, h * 0.14, 10, w * 0.82, h * 0.14, w * 0.65);
    flare.addColorStop(0, 'rgba(255, 232, 163, 0.26)');
    flare.addColorStop(1, 'rgba(255, 180, 90, 0)');
    ctx.globalCompositeOperation = 'screen';
    ctx.fillStyle = flare;
    ctx.fillRect(0, 0, w, h);
  } else if (lensId === 'lagos_neon') {
    const g = ctx.createLinearGradient(0, 0, w, h);
    g.addColorStop(0, 'rgba(236, 72, 153, 0.22)');
    g.addColorStop(0.5, 'rgba(139, 92, 246, 0.14)');
    g.addColorStop(1, 'rgba(6, 182, 212, 0.24)');
    ctx.globalCompositeOperation = 'soft-light';
    ctx.fillStyle = g;
    ctx.fillRect(0, 0, w, h);
    const vig = ctx.createRadialGradient(w * 0.5, h * 0.5, Math.min(w, h) * 0.3, w * 0.5, h * 0.5, Math.max(w, h) * 0.72);
    vig.addColorStop(0, 'rgba(0,0,0,0)');
    vig.addColorStop(1, 'rgba(24, 10, 38, 0.42)');
    ctx.globalCompositeOperation = 'source-over';
    ctx.fillStyle = vig;
    ctx.fillRect(0, 0, w, h);
  } else if (lensId === 'soft_glow') {
    const bloom = ctx.createRadialGradient(w * 0.5, h * 0.42, 20, w * 0.5, h * 0.42, w * 0.78);
    bloom.addColorStop(0, 'rgba(255, 228, 238, 0.18)');
    bloom.addColorStop(1, 'rgba(255, 190, 215, 0)');
    ctx.globalCompositeOperation = 'screen';
    ctx.fillStyle = bloom;
    ctx.fillRect(0, 0, w, h);
  } else if (lensId === 'editorial_bw') {
    const vig = ctx.createRadialGradient(w * 0.5, h * 0.46, Math.min(w, h) * 0.24, w * 0.5, h * 0.5, Math.max(w, h) * 0.72);
    vig.addColorStop(0, 'rgba(0,0,0,0)');
    vig.addColorStop(1, 'rgba(0,0,0,0.44)');
    ctx.fillStyle = vig;
    ctx.fillRect(0, 0, w, h);
  } else if (lensId === 'digicam_2005') {
    const tint = ctx.createLinearGradient(0, 0, 0, h);
    tint.addColorStop(0, 'rgba(96, 165, 250, 0.12)');
    tint.addColorStop(1, 'rgba(245, 158, 11, 0.12)');
    ctx.globalCompositeOperation = 'overlay';
    ctx.fillStyle = tint;
    ctx.fillRect(0, 0, w, h);
    ctx.globalCompositeOperation = 'source-over';
    ctx.font = `700 ${Math.max(15, Math.round(w * 0.032))}px ui-monospace, SFMono-Regular, monospace`;
    ctx.fillStyle = 'rgba(255, 159, 64, 0.92)';
    const d = new Date();
    const label = `'05 ${String(d.getMonth() + 1).padStart(2, '0')} ${String(d.getDate()).padStart(2, '0')}`;
    ctx.fillText(label, w - Math.round(w * 0.28), h * 0.93);
  } else if (lensId === 'vhs_90s') {
    ctx.fillStyle = 'rgba(255,255,255,0.035)';
    for (let y = 0; y < h; y += 5) ctx.fillRect(0, y, w, 1.5);
    const pad = Math.round(w * 0.06);
    const bl = Math.round(w * 0.05);
    ctx.strokeStyle = 'rgba(255,255,255,0.65)';
    ctx.lineWidth = 2.5;
    ctx.beginPath();
    ctx.moveTo(pad, pad + bl); ctx.lineTo(pad, pad); ctx.lineTo(pad + bl, pad);
    ctx.moveTo(w - pad - bl, pad); ctx.lineTo(w - pad, pad); ctx.lineTo(w - pad, pad + bl);
    ctx.moveTo(pad, h - pad - bl); ctx.lineTo(pad, h - pad); ctx.lineTo(pad + bl, h - pad);
    ctx.moveTo(w - pad - bl, h - pad); ctx.lineTo(w - pad, h - pad); ctx.lineTo(w - pad, h - pad - bl);
    ctx.stroke();
    const blink = Math.floor(timeSec * 2) % 2 === 0;
    if (blink) {
      ctx.fillStyle = '#EF4444';
      ctx.beginPath();
      ctx.arc(pad + 14, pad + 34, 7, 0, Math.PI * 2);
      ctx.fill();
    }
    ctx.fillStyle = 'rgba(255,255,255,0.92)';
    ctx.font = `700 ${Math.max(14, Math.round(w * 0.03))}px ui-monospace, monospace`;
    ctx.fillText('REC', pad + 28, pad + 40);
    const now = new Date();
    ctx.fillText(
      `PLAY  ${now.toLocaleDateString('en-GB')}  ${now.toTimeString().slice(0, 8)}`,
      pad,
      h - pad - 12,
    );
  }
  ctx.restore();
}

/** Draws sculpted vector AR lens overlays locked to exact MediaPipe face landmarks. */
export function drawArLensOverlay(
  ctx: CanvasRenderingContext2D,
  lensId: string,
  anchor: DetectedFaceAnchor,
  w: number,
  h: number,
  timeSec: number,
) {
  if (!lensId || lensId === 'none') return;
  drawFilterGradeOverlay(ctx, lensId, w, h, timeSec);

  const isAr = KRUZ_AR_LENSES.some((l) => l.id === lensId && l.kind === 'ar');
  if (!isAr || !anchor.tracked) return;

  const o = anchor.eyeCenter;
  const ang = anchor.angle;
  const ed = anchor.eyeDist;
  const lNose = toLocal(anchor.noseTip, o, ang);
  const lForehead = toLocal(anchor.forehead, o, ang);
  const lCheekL = toLocal(anchor.leftCheek, o, ang);
  const lCheekR = toLocal(anchor.rightCheek, o, ang);
  const lMouth = toLocal(anchor.mouthCenter, o, ang);

  ctx.save();
  ctx.translate(o.x, o.y);
  ctx.rotate(ang);

  if (lensId === 'y2k_shades') {
    const span = ed * 1.48;
    const hLens = ed * 0.42;
    // Soft shadow under shades
    ctx.save();
    ctx.fillStyle = 'rgba(0,0,0,0.28)';
    ctx.filter = 'blur(8px)';
    ctx.beginPath();
    ctx.ellipse(0, hLens * 0.34, span * 0.56, hLens * 0.5, 0, 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();

    // Iridescent dark lens gradient
    const lensGrad = ctx.createLinearGradient(-span * 0.55, -hLens * 0.5, span * 0.55, hLens * 0.55);
    lensGrad.addColorStop(0, '#0F172A');
    lensGrad.addColorStop(0.32, '#1E293B');
    lensGrad.addColorStop(0.55, '#090D16');
    lensGrad.addColorStop(0.85, '#1D4ED8');
    lensGrad.addColorStop(1, '#0F172A');

    // Chrome rim gradient
    const rimGrad = ctx.createLinearGradient(-span * 0.6, -hLens * 0.5, span * 0.6, hLens * 0.5);
    rimGrad.addColorStop(0, '#E2E8F0');
    rimGrad.addColorStop(0.35, '#94A3B8');
    rimGrad.addColorStop(0.55, '#FFFFFF');
    rimGrad.addColorStop(0.8, '#64748B');
    rimGrad.addColorStop(1, '#F8FAFC');

    // Sculpted wrap-around Y2K silhouette
    ctx.beginPath();
    ctx.moveTo(-span * 0.6, -hLens * 0.36);
    ctx.bezierCurveTo(-span * 0.34, -hLens * 0.62, -span * 0.08, -hLens * 0.36, 0, -hLens * 0.22);
    ctx.bezierCurveTo(span * 0.08, -hLens * 0.36, span * 0.34, -hLens * 0.62, span * 0.6, -hLens * 0.36);
    ctx.bezierCurveTo(span * 0.64, hLens * 0.02, span * 0.52, hLens * 0.48, span * 0.2, hLens * 0.44);
    ctx.bezierCurveTo(span * 0.06, hLens * 0.42, span * 0.04, hLens * 0.14, 0, hLens * 0.08);
    ctx.bezierCurveTo(-span * 0.04, hLens * 0.14, -span * 0.06, hLens * 0.42, -span * 0.2, hLens * 0.44);
    ctx.bezierCurveTo(-span * 0.52, hLens * 0.48, -span * 0.64, hLens * 0.02, -span * 0.6, -hLens * 0.36);
    ctx.closePath();
    ctx.fillStyle = lensGrad;
    ctx.fill();
    ctx.lineWidth = Math.max(2.5, ed * 0.045);
    ctx.strokeStyle = rimGrad;
    ctx.stroke();

    // Animated diagonal glass sheen
    ctx.save();
    ctx.clip();
    const sheenX = -span * 0.8 + ((timeSec * 0.45) % 1) * span * 1.6;
    const sg = ctx.createLinearGradient(sheenX - 30, -hLens, sheenX + 30, hLens);
    sg.addColorStop(0, 'rgba(255,255,255,0)');
    sg.addColorStop(0.5, 'rgba(255,255,255,0.34)');
    sg.addColorStop(1, 'rgba(255,255,255,0)');
    ctx.fillStyle = sg;
    ctx.fillRect(-span, -hLens, span * 2, hLens * 2);
    ctx.restore();
  } else if (lensId === 'cyber_visor') {
    const wVisor = ed * 1.9;
    const hVisor = ed * 0.48;
    const vg = ctx.createLinearGradient(-wVisor * 0.5, -hVisor * 0.5, wVisor * 0.5, hVisor * 0.5);
    vg.addColorStop(0, 'rgba(168, 85, 247, 0.52)');
    vg.addColorStop(0.5, 'rgba(255, 79, 4, 0.44)');
    vg.addColorStop(1, 'rgba(56, 189, 248, 0.54)');
    ctx.fillStyle = vg;
    ctx.beginPath();
    ctx.moveTo(-wVisor * 0.5, -hVisor * 0.38);
    ctx.lineTo(wVisor * 0.5, -hVisor * 0.38);
    ctx.lineTo(wVisor * 0.45, hVisor * 0.46);
    ctx.lineTo(ed * 0.14, hVisor * 0.46);
    ctx.lineTo(0, hVisor * 0.22);
    ctx.lineTo(-ed * 0.14, hVisor * 0.46);
    ctx.lineTo(-wVisor * 0.45, hVisor * 0.46);
    ctx.closePath();
    ctx.fill();
    ctx.strokeStyle = 'rgba(255,255,255,0.85)';
    ctx.lineWidth = Math.max(1.8, ed * 0.028);
    ctx.stroke();
    // Moving scan gleam
    const gx = -wVisor * 0.5 + ((Math.sin(timeSec * 2.2) + 1) * 0.5) * wVisor;
    const glow = ctx.createLinearGradient(gx - 24, 0, gx + 24, 0);
    glow.addColorStop(0, 'rgba(255,255,255,0)');
    glow.addColorStop(0.5, 'rgba(255,255,255,0.55)');
    glow.addColorStop(1, 'rgba(255,255,255,0)');
    ctx.fillStyle = glow;
    ctx.fillRect(gx - 24, -hVisor * 0.36, 48, hVisor * 0.72);
  } else if (lensId === 'sparkle_blush') {
    for (const c of [lCheekL, lCheekR]) {
      const r = ed * 0.42;
      const g = ctx.createRadialGradient(c.x, c.y, 2, c.x, c.y, r);
      g.addColorStop(0, 'rgba(255, 114, 133, 0.38)');
      g.addColorStop(0.55, 'rgba(255, 148, 122, 0.18)');
      g.addColorStop(1, 'rgba(255, 148, 122, 0)');
      ctx.fillStyle = g;
      ctx.beginPath();
      ctx.ellipse(c.x, c.y, r * 1.15, r * 0.78, 0, 0, Math.PI * 2);
      ctx.fill();
    }
    // Delicate natural freckles across bridge & cheeks
    ctx.fillStyle = 'rgba(130, 74, 52, 0.35)';
    const freckleOffsets = [
      [-0.55, 0.08], [-0.42, 0.04], [-0.66, 0.14], [-0.34, 0.11],
      [0.55, 0.08], [0.42, 0.04], [0.66, 0.14], [0.34, 0.11],
      [-0.14, 0.0], [0.02, -0.02], [0.16, 0.01],
    ];
    for (const [ox, oy] of freckleOffsets) {
      ctx.beginPath();
      ctx.arc(lNose.x + ox * ed * 0.72, lNose.y - ed * 0.14 + oy * ed * 0.72, Math.max(1.2, ed * 0.016), 0, Math.PI * 2);
      ctx.fill();
    }
    // Animated 4-point star glints
    const pulseA = 0.75 + 0.35 * Math.sin(timeSec * 4.2);
    const pulseB = 0.75 + 0.35 * Math.cos(timeSec * 3.8);
    drawFourPointStar(ctx, lCheekL.x - ed * 0.24, lCheekL.y - ed * 0.26, ed * 0.15 * pulseA, 'rgba(255,255,255,0.92)', timeSec * 0.3);
    drawFourPointStar(ctx, lCheekR.x + ed * 0.28, lCheekR.y - ed * 0.22, ed * 0.13 * pulseB, 'rgba(255,244,214,0.92)', -timeSec * 0.3);
    drawFourPointStar(ctx, lForehead.x + ed * 0.42, lForehead.y + ed * 0.12, ed * 0.09 * pulseA, 'rgba(255,255,255,0.86)', 0.2);
  } else if (lensId === 'cat_glam') {
    const earBaseY = lForehead.y - ed * 0.14;
    for (const side of [-1, 1]) {
      ctx.save();
      ctx.translate(side * ed * 0.72, earBaseY);
      ctx.rotate(side * 0.22);
      // Outer velvet ear
      const eg = ctx.createLinearGradient(0, -ed * 0.78, 0, ed * 0.1);
      eg.addColorStop(0, '#1C1917');
      eg.addColorStop(1, '#3F3A38');
      ctx.fillStyle = eg;
      ctx.beginPath();
      ctx.moveTo(-ed * 0.34, ed * 0.08);
      ctx.quadraticCurveTo(-ed * 0.04, -ed * 0.92, 0, -ed * 0.82);
      ctx.quadraticCurveTo(ed * 0.36, -ed * 0.42, ed * 0.34, ed * 0.08);
      ctx.closePath();
      ctx.fill();
      // Blush inner ear
      ctx.fillStyle = 'rgba(244, 114, 182, 0.72)';
      ctx.beginPath();
      ctx.moveTo(-ed * 0.17, ed * 0.02);
      ctx.quadraticCurveTo(0, -ed * 0.56, 0, -ed * 0.52);
      ctx.quadraticCurveTo(ed * 0.18, -ed * 0.26, ed * 0.17, ed * 0.02);
      ctx.closePath();
      ctx.fill();
      ctx.restore();
    }
    // Cute velvet nose
    ctx.fillStyle = '#F472B6';
    ctx.beginPath();
    ctx.moveTo(lNose.x - ed * 0.13, lNose.y - ed * 0.06);
    ctx.quadraticCurveTo(lNose.x, lNose.y - ed * 0.12, lNose.x + ed * 0.13, lNose.y - ed * 0.06);
    ctx.quadraticCurveTo(lNose.x, lNose.y + ed * 0.14, lNose.x - ed * 0.13, lNose.y - ed * 0.06);
    ctx.fill();
    // Delicate whiskers
    ctx.strokeStyle = 'rgba(255,255,255,0.78)';
    ctx.lineWidth = Math.max(1.4, ed * 0.02);
    for (const side of [-1, 1]) {
      for (const dy of [-0.08, 0.04, 0.16]) {
        ctx.beginPath();
        ctx.moveTo(lNose.x + side * ed * 0.28, lNose.y + dy * ed);
        ctx.quadraticCurveTo(
          lNose.x + side * ed * 0.68,
          lNose.y + (dy - 0.05) * ed,
          lNose.x + side * ed * 1.05,
          lNose.y + (dy + 0.04) * ed,
        );
        ctx.stroke();
      }
    }
  } else if (lensId === 'puppy') {
    const earBaseY = lForehead.y - ed * 0.1;
    for (const side of [-1, 1]) {
      ctx.save();
      ctx.translate(side * ed * 0.94, earBaseY + ed * 0.06);
      ctx.rotate(side * (0.42 + Math.sin(timeSec * 2.5) * 0.04));
      const eg = ctx.createLinearGradient(0, -ed * 0.4, 0, ed * 0.9);
      eg.addColorStop(0, '#9A6337');
      eg.addColorStop(0.55, '#6F4221');
      eg.addColorStop(1, '#4A2B14');
      ctx.fillStyle = eg;
      ctx.beginPath();
      ctx.ellipse(0, ed * 0.24, ed * 0.34, ed * 0.68, 0, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();
    }
    // Glossy nose locked to noseTip
    ctx.fillStyle = '#1E1410';
    ctx.beginPath();
    ctx.ellipse(lNose.x, lNose.y, ed * 0.24, ed * 0.16, 0, 0, Math.PI * 2);
    ctx.fill();
    ctx.fillStyle = 'rgba(255,255,255,0.45)';
    ctx.beginPath();
    ctx.ellipse(lNose.x - ed * 0.07, lNose.y - ed * 0.05, ed * 0.07, ed * 0.035, -0.3, 0, Math.PI * 2);
    ctx.fill();
    // Expressive tongue only when mouth opens
    if (anchor.jawOpen > 0.25) {
      const ext = Math.min(1, (anchor.jawOpen - 0.2) * 2.2);
      ctx.fillStyle = '#FB7185';
      ctx.beginPath();
      ctx.moveTo(lMouth.x - ed * 0.16, lMouth.y + ed * 0.02);
      ctx.bezierCurveTo(
        lMouth.x - ed * 0.2, lMouth.y + ed * 0.55 * ext,
        lMouth.x + ed * 0.2, lMouth.y + ed * 0.55 * ext,
        lMouth.x + ed * 0.16, lMouth.y + ed * 0.02,
      );
      ctx.closePath();
      ctx.fill();
      ctx.strokeStyle = 'rgba(159,18,57,0.45)';
      ctx.lineWidth = Math.max(1.5, ed * 0.02);
      ctx.beginPath();
      ctx.moveTo(lMouth.x, lMouth.y + ed * 0.04);
      ctx.lineTo(lMouth.x, lMouth.y + ed * 0.36 * ext);
      ctx.stroke();
    }
  } else if (lensId === 'kruz_flame') {
    const cy = lForehead.y - ed * 0.42;
    ctx.save();
    ctx.globalCompositeOperation = 'screen';
    const aura = ctx.createRadialGradient(0, cy, ed * 0.05, 0, cy, ed * 1.15);
    aura.addColorStop(0, 'rgba(255, 138, 61, 0.5)');
    aura.addColorStop(0.55, 'rgba(255, 79, 4, 0.22)');
    aura.addColorStop(1, 'rgba(255, 79, 4, 0)');
    ctx.fillStyle = aura;
    ctx.beginPath();
    ctx.arc(0, cy, ed * 1.15, 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();

    // Sculpted layered flame ring
    const sway = Math.sin(timeSec * 4.5) * ed * 0.05;
    for (let i = 0; i < 3; i++) {
      const s = 1 - i * 0.26;
      const g = ctx.createLinearGradient(0, cy - ed * 0.58 * s, 0, cy + ed * 0.2 * s);
      g.addColorStop(0, i === 2 ? '#FEF08A' : i === 1 ? '#FB923C' : '#FF4F04');
      g.addColorStop(1, 'rgba(255, 79, 4, 0.1)');
      ctx.fillStyle = g;
      ctx.beginPath();
      ctx.moveTo(0, cy + ed * 0.16 * s);
      ctx.bezierCurveTo(-ed * 0.36 * s, cy - ed * 0.08 * s, -ed * 0.24 * s + sway, cy - ed * 0.42 * s, sway * 0.7, cy - ed * 0.62 * s);
      ctx.bezierCurveTo(ed * 0.24 * s + sway, cy - ed * 0.42 * s, ed * 0.36 * s, cy - ed * 0.08 * s, 0, cy + ed * 0.16 * s);
      ctx.fill();
    }
    // Floating embers
    for (let i = 0; i < 6; i++) {
      const phase = ((timeSec * 0.65 + i * 0.19) % 1);
      const ex = Math.sin(i * 2.1 + timeSec * 2) * ed * 0.55;
      const ey = cy - phase * ed * 0.95;
      ctx.fillStyle = `rgba(255, 210, 120, ${(1 - phase) * 0.85})`;
      ctx.beginPath();
      ctx.arc(ex, ey, Math.max(1.5, ed * 0.032 * (1 - phase * 0.5)), 0, Math.PI * 2);
      ctx.fill();
    }
  } else if (lensId === 'angel_halo') {
    const hy = lForehead.y - ed * 0.52 + Math.sin(timeSec * 2.2) * 3;
    ctx.save();
    ctx.shadowColor = '#FDE047';
    ctx.shadowBlur = 24;
    ctx.strokeStyle = 'rgba(254, 240, 138, 0.95)';
    ctx.lineWidth = Math.max(5, ed * 0.085);
    ctx.beginPath();
    ctx.ellipse(0, hy, ed * 0.86, ed * 0.18, 0, 0, Math.PI * 2);
    ctx.stroke();
    ctx.strokeStyle = '#FFFFFF';
    ctx.lineWidth = Math.max(2, ed * 0.025);
    ctx.beginPath();
    ctx.ellipse(0, hy, ed * 0.86, ed * 0.18, 0, 0, Math.PI * 2);
    ctx.stroke();
    ctx.restore();
    drawFourPointStar(ctx, -ed * 0.92, hy - ed * 0.1, ed * 0.12, '#FEF9C3', timeSec * 0.5);
    drawFourPointStar(ctx, ed * 0.88, hy + ed * 0.08, ed * 0.1, '#FFFFFF', -timeSec * 0.4);
  } else if (lensId === 'butterfly_glow') {
    const baseY = lForehead.y - ed * 0.34;
    drawButterfly(ctx, -ed * 0.68, baseY + Math.sin(timeSec * 2.4) * 5, ed * 0.36, timeSec * 6.5, '#F5D0FE', '#A855F7', -0.25);
    drawButterfly(ctx, 0, baseY - ed * 0.24 + Math.cos(timeSec * 2.1) * 4, ed * 0.42, timeSec * 7.1 + 1.2, '#FFEDD5', '#FF4F04', 0);
    drawButterfly(ctx, ed * 0.68, baseY + Math.sin(timeSec * 2.6 + 1) * 5, ed * 0.34, timeSec * 6.2 + 2.4, '#BAE6FD', '#6366F1', 0.25);
  }

  ctx.restore();
}
