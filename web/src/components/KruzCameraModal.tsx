import { useEffect, useRef, useState } from 'react';
import { CameraRotate, Check, GridFour, Lightning, Timer, X } from '@phosphor-icons/react';
import {
  drawArLensOverlay,
  extractAnchorFromLandmarks,
  KRUZ_AR_LENSES,
  loadOptionalFaceLandmarker,
  smoothFaceAnchor,
  type DetectedFaceAnchor,
} from '../utils/arFaceFilters';

interface KruzCameraModalProps {
  onCapture: (result: { file: File; previewUrl: string; type: 'image' | 'video'; filterId: string }) => void;
  onClose: () => void;
  onToast?: (msg: string) => void;
}

/**
 * Unified Kruz Direct In-App Camera with real-time MediaPipe FaceLandmarker AR Lenses,
 * exact cover-crop landmark projection, EMA jitter smoothing, and 6 photographic grades.
 */
export function KruzCameraModal({ onCapture, onClose, onToast }: KruzCameraModalProps) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const landmarkerRef = useRef<any | null>(null);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const chunksRef = useRef<Blob[]>([]);
  const rafRef = useRef<number>(0);

  const smoothAnchorRef = useRef<DetectedFaceAnchor | null>(null);
  const lastSeenAtRef = useRef<number>(0);
  const lastVideoTimeRef = useRef<number>(-1);
  const lastVideoTsRef = useRef<number>(0);

  const [facing, setFacing] = useState<'user' | 'environment'>('user');
  const [lensId, setLensId] = useState<string>('none');
  const [flashOn, setFlashOn] = useState(false);
  const [gridOn, setGridOn] = useState(false);
  const [timerSec, setTimerSec] = useState<0 | 3 | 10>(0);
  const [countdown, setCountdown] = useState<number>(0);
  const [recording, setRecording] = useState(false);
  const [cameraReady, setCameraReady] = useState(false);
  const [trackerState, setTrackerState] = useState<'loading' | 'ready' | 'unavailable'>('loading');
  const [faceDetected, setFaceDetected] = useState(false);
  const [captured, setCaptured] = useState<{ file: File; previewUrl: string; type: 'image' | 'video' } | null>(null);

  const lensRef = useRef(lensId);
  lensRef.current = lensId;
  const facingRef = useRef(facing);
  facingRef.current = facing;

  useEffect(() => {
    let alive = true;
    void loadOptionalFaceLandmarker().then((lm) => {
      if (!alive) return;
      landmarkerRef.current = lm;
      setTrackerState(lm ? 'ready' : 'unavailable');
    });
    return () => {
      alive = false;
    };
  }, []);

  useEffect(() => {
    let cancelled = false;
    const start = async () => {
      streamRef.current?.getTracks().forEach((t) => t.stop());
      setCameraReady(false);
      smoothAnchorRef.current = null;
      lastVideoTimeRef.current = -1;
      try {
        const stream = await navigator.mediaDevices.getUserMedia({
          video: { facingMode: facing, width: { ideal: 1080 }, height: { ideal: 1920 } },
          audio: true,
        });
        if (cancelled) {
          stream.getTracks().forEach((t) => t.stop());
          return;
        }
        streamRef.current = stream;
        if (videoRef.current) {
          videoRef.current.srcObject = stream;
          await videoRef.current.play();
          setCameraReady(true);
        }
      } catch {
        onToast?.('Allow camera access to snap photos and apply lenses.');
      }
    };
    void start();
    return () => {
      cancelled = true;
      streamRef.current?.getTracks().forEach((t) => t.stop());
    };
  }, [facing]);

  useEffect(() => {
    const draw = (ts: number) => {
      const video = videoRef.current;
      const canvas = canvasRef.current;
      if (video && canvas && video.readyState >= 2 && video.videoWidth > 0 && video.videoHeight > 0) {
        const w = canvas.width;
        const h = canvas.height;
        const ctx = canvas.getContext('2d');
        if (ctx) {
          const activeLens = KRUZ_AR_LENSES.find((l) => l.id === lensRef.current) || KRUZ_AR_LENSES[0];
          const vw = video.videoWidth;
          const vh = video.videoHeight;
          const vRatio = vw / Math.max(1, vh);
          const cRatio = w / Math.max(1, h);
          let sx = 0;
          let sy = 0;
          let sw = vw;
          let sh = vh;
          if (vRatio > cRatio) {
            sw = vh * cRatio;
            sx = (vw - sw) / 2;
          } else {
            sh = vw / cRatio;
            sy = (vh - sh) / 2;
          }
          const mirrored = facingRef.current === 'user';

          ctx.save();
          const supportsCanvasFilter = typeof ctx.filter === 'string';
          if (supportsCanvasFilter) ctx.filter = activeLens.cssFilter;
          if (mirrored) {
            ctx.translate(w, 0);
            ctx.scale(-1, 1);
          }
          ctx.drawImage(video, sx, sy, sw, sh, 0, 0, w, h);
          ctx.restore();
          // Safari/WebKit fallback: guarantee Noir B&W is truly monochrome even if ctx.filter is ignored
          if (activeLens.id === 'editorial_bw' && !supportsCanvasFilter) {
            const imgData = ctx.getImageData(0, 0, w, h);
            const d = imgData.data;
            for (let i = 0; i < d.length; i += 4) {
              let l = 0.299 * d[i] + 0.587 * d[i + 1] + 0.114 * d[i + 2];
              l = Math.max(0, Math.min(255, (l - 128) * 1.26 + 128));
              d[i] = l;
              d[i + 1] = l;
              d[i + 2] = l;
            }
            ctx.putImageData(imgData, 0, 0);
          }

          if (activeLens.kind === 'ar') {
            const lm = landmarkerRef.current;
            if (lm && video.currentTime !== lastVideoTimeRef.current) {
              lastVideoTimeRef.current = video.currentTime;
              const nextTs = Math.max(lastVideoTsRef.current + 1, Math.round(performance.now()));
              lastVideoTsRef.current = nextTs;
              try {
                const res = lm.detectForVideo(video, nextTs);
                if (res?.faceLandmarks?.[0]) {
                  const rawAnchor = extractAnchorFromLandmarks(
                    res.faceLandmarks[0],
                    res.faceBlendshapes?.[0]?.categories,
                    w,
                    h,
                    mirrored,
                    { sx, sy, sw, sh, vw, vh },
                  );
                  smoothAnchorRef.current = smoothFaceAnchor(smoothAnchorRef.current, rawAnchor, 0.45);
                  lastSeenAtRef.current = ts;
                }
              } catch {
                // Skip single bad frame
              }
            }
            const activeAnchor =
              smoothAnchorRef.current && ts - lastSeenAtRef.current < 380 ? smoothAnchorRef.current : null;
            setFaceDetected((prev) => (prev !== Boolean(activeAnchor) ? Boolean(activeAnchor) : prev));
            if (activeAnchor) {
              drawArLensOverlay(ctx, activeLens.id, activeAnchor, w, h, ts / 1000);
            }
          } else if (activeLens.kind === 'filter') {
            const dummy = smoothAnchorRef.current;
            drawArLensOverlay(
              ctx,
              activeLens.id,
              dummy || {
                leftEye: { x: 0, y: 0 },
                rightEye: { x: 0, y: 0 },
                eyeCenter: { x: 0, y: 0 },
                noseBridge: { x: 0, y: 0 },
                noseTip: { x: 0, y: 0 },
                forehead: { x: 0, y: 0 },
                chin: { x: 0, y: 0 },
                leftTemple: { x: 0, y: 0 },
                rightTemple: { x: 0, y: 0 },
                leftCheek: { x: 0, y: 0 },
                rightCheek: { x: 0, y: 0 },
                mouthCenter: { x: 0, y: 0 },
                eyeDist: 1,
                mouthWidth: 1,
                faceWidth: 1,
                faceHeight: 1,
                angle: 0,
                jawOpen: 0,
                smile: 0,
                tracked: false,
              },
              w,
              h,
              ts / 1000,
            );
          }
        }
      }
      rafRef.current = requestAnimationFrame(draw);
    };
    rafRef.current = requestAnimationFrame(draw);
    return () => cancelAnimationFrame(rafRef.current);
  }, []);

  const snapPhoto = () => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    canvas.toBlob(
      (blob) => {
        if (!blob) return;
        const file = new File([blob], `kruz_snap_${Date.now()}.jpg`, { type: 'image/jpeg' });
        const previewUrl = URL.createObjectURL(blob);
        setCaptured({ file, previewUrl, type: 'image' });
      },
      'image/jpeg',
      0.92,
    );
  };

  const triggerShutter = () => {
    if (timerSec > 0) {
      setCountdown(timerSec);
      const id = window.setInterval(() => {
        setCountdown((prev) => {
          if (prev <= 1) {
            window.clearInterval(id);
            snapPhoto();
            return 0;
          }
          return prev - 1;
        });
      }, 1000);
      return;
    }
    snapPhoto();
  };

  const startVideo = () => {
    const canvas = canvasRef.current;
    if (!canvas || recording) return;
    try {
      const cStream = canvas.captureStream(30);
      const audioTrack = streamRef.current?.getAudioTracks()?.[0];
      if (audioTrack) cStream.addTrack(audioTrack);
      const mr = new MediaRecorder(cStream, {
        mimeType: MediaRecorder.isTypeSupported('video/webm;codecs=vp8') ? 'video/webm;codecs=vp8' : 'video/webm',
      });
      chunksRef.current = [];
      mr.ondataavailable = (e) => {
        if (e.data.size > 0) chunksRef.current.push(e.data);
      };
      mr.onstop = () => {
        const blob = new Blob(chunksRef.current, { type: 'video/webm' });
        const file = new File([blob], `kruz_vid_${Date.now()}.webm`, { type: 'video/webm' });
        setCaptured({ file, previewUrl: URL.createObjectURL(blob), type: 'video' });
      };
      recorderRef.current = mr;
      mr.start();
      setRecording(true);
    } catch {
      onToast?.('Video capture is unavailable on this browser.');
    }
  };

  const stopVideo = () => {
    if (recorderRef.current && recording) {
      recorderRef.current.stop();
      setRecording(false);
    }
  };

  const activePreset = KRUZ_AR_LENSES.find((l) => l.id === lensId) || KRUZ_AR_LENSES[0];

  return (
    <div style={{ position: 'fixed', inset: 0, zIndex: 320, background: '#000', display: 'flex', flexDirection: 'column', color: '#fff' }}>
      <video ref={videoRef} playsInline muted style={{ display: 'none' }} />

      <div style={{ position: 'relative', flex: 1, overflow: 'hidden', background: '#0C0C0E' }}>
        {captured ? (
          captured.type === 'video' ? (
            <video src={captured.previewUrl} autoPlay loop playsInline controls style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
          ) : (
            <img src={captured.previewUrl} alt="Captured snap" style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
          )
        ) : (
          <canvas ref={canvasRef} width={720} height={1280} style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
        )}

        {flashOn && !captured && <div style={{ position: 'absolute', inset: 0, background: 'rgba(255,255,255,0.12)', pointerEvents: 'none' }} />}
        {gridOn && !captured && (
          <div style={{ position: 'absolute', inset: 0, pointerEvents: 'none', backgroundImage: 'linear-gradient(to right, rgba(255,255,255,0.22) 1px, transparent 1px), linear-gradient(to bottom, rgba(255,255,255,0.22) 1px, transparent 1px)', backgroundSize: '33.33% 33.33%' }} />
        )}
        {countdown > 0 && (
          <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: 92, fontWeight: 900, textShadow: '0 6px 28px rgba(0,0,0,0.65)' }}>
            {countdown}
          </div>
        )}

        {!captured && activePreset.kind === 'ar' && (
          <div
            style={{
              position: 'absolute',
              top: 'calc(64px + var(--safe-top))',
              left: '50%',
              transform: 'translateX(-50%)',
              display: 'inline-flex',
              alignItems: 'center',
              gap: 6,
              padding: '5px 12px',
              borderRadius: 999,
              background: 'rgba(12,12,14,0.62)',
              border: '1px solid rgba(255,255,255,0.12)',
              fontSize: 11.5,
              fontWeight: 700,
              pointerEvents: 'none',
            }}
          >
            <span
              style={{
                width: 7,
                height: 7,
                borderRadius: '50%',
                background: trackerState === 'loading' ? '#FACC15' : faceDetected ? '#22C55E' : '#FF4F04',
              }}
            />
            {trackerState === 'loading'
              ? 'Loading face tracking…'
              : trackerState === 'unavailable'
                ? 'Color mode (tracker blocked)'
                : faceDetected
                  ? 'Face locked'
                  : 'Align your face'}
          </div>
        )}

        {/* Top bar */}
        <div style={{ position: 'absolute', top: 'calc(14px + var(--safe-top))', left: 16, right: 16, display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
          <button type="button" onClick={captured ? () => setCaptured(null) : onClose} aria-label="Close" style={{ width: 40, height: 40, borderRadius: '50%', background: 'rgba(12,12,14,0.6)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer' }}>
            <X size={20} weight="bold" />
          </button>
          {!captured && (
            <div style={{ display: 'flex', gap: 8 }}>
              <button type="button" onClick={() => setFlashOn((v) => !v)} aria-label="Flash" style={{ width: 38, height: 38, borderRadius: '50%', background: flashOn ? '#FF4F04' : 'rgba(12,12,14,0.6)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer' }}>
                <Lightning size={18} weight={flashOn ? 'fill' : 'regular'} />
              </button>
              <button type="button" onClick={() => setTimerSec((t) => (t === 0 ? 3 : t === 3 ? 10 : 0))} aria-label="Timer" style={{ height: 38, padding: '0 12px', borderRadius: 999, background: timerSec > 0 ? '#FF4F04' : 'rgba(12,12,14,0.6)', color: '#fff', display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 12, fontWeight: 800, border: 'none', cursor: 'pointer' }}>
                <Timer size={16} />
                {timerSec > 0 ? `${timerSec}s` : 'Off'}
              </button>
              <button type="button" onClick={() => setGridOn((v) => !v)} aria-label="Grid" style={{ width: 38, height: 38, borderRadius: '50%', background: gridOn ? '#FF4F04' : 'rgba(12,12,14,0.6)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer' }}>
                <GridFour size={18} />
              </button>
              <button type="button" onClick={() => setFacing((f) => (f === 'user' ? 'environment' : 'user'))} aria-label="Flip camera" style={{ width: 38, height: 38, borderRadius: '50%', background: 'rgba(12,12,14,0.6)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer' }}>
                <CameraRotate size={18} />
              </button>
            </div>
          )}
        </div>
      </div>

      {/* Bottom controls */}
      <div style={{ background: '#0C0C0E', padding: '12px 12px calc(18px + var(--safe-bottom))', display: 'flex', flexDirection: 'column', gap: 14 }}>
        {!captured ? (
          <>
            {/* Snapchat-style Lens Carousel */}
            <div style={{ display: 'flex', gap: 8, overflowX: 'auto', padding: '2px 4px', scrollbarWidth: 'none' }}>
              {KRUZ_AR_LENSES.map((lens) => {
                const active = lensId === lens.id;
                return (
                  <button
                    key={lens.id}
                    type="button"
                    onClick={() => setLensId(lens.id)}
                    style={{
                      flexShrink: 0,
                      display: 'inline-flex',
                      flexDirection: 'column',
                      alignItems: 'center',
                      gap: 5,
                      background: 'transparent',
                      border: 'none',
                      cursor: 'pointer',
                      color: active ? '#FFFFFF' : 'rgba(255,255,255,0.68)',
                      fontSize: 10.5,
                      fontWeight: active ? 800 : 600,
                    }}
                  >
                    <span
                      style={{
                        width: 48,
                        height: 48,
                        borderRadius: '50%',
                        background: active ? 'linear-gradient(135deg, #FF4F04, #FF8A3D)' : 'rgba(255,255,255,0.08)',
                        border: active ? '2.5px solid #FFFFFF' : `1.5px solid ${lens.accent}88`,
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        fontSize: 11,
                        fontWeight: 900,
                        color: '#fff',
                        boxShadow: active ? '0 0 0 3px rgba(255,79,4,0.35)' : 'none',
                      }}
                    >
                      {lens.kind === 'ar' ? 'AR' : lens.kind === 'none' ? '•' : lens.label.slice(0, 2).toUpperCase()}
                    </span>
                    <span style={{ maxWidth: 60, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{lens.label}</span>
                  </button>
                );
              })}
            </div>

            {/* Shutter row */}
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 28 }}>
              <button
                type="button"
                onClick={recording ? stopVideo : startVideo}
                style={{
                  padding: '8px 14px',
                  borderRadius: 999,
                  background: recording ? '#EF4444' : 'rgba(255,255,255,0.1)',
                  color: '#fff',
                  fontSize: 12,
                  fontWeight: 800,
                  border: 'none',
                  cursor: 'pointer',
                }}
              >
                {recording ? 'Stop' : 'Video'}
              </button>
              <button
                type="button"
                disabled={!cameraReady}
                onClick={triggerShutter}
                aria-label="Take photo"
                style={{
                  width: 72,
                  height: 72,
                  borderRadius: '50%',
                  background: '#FFFFFF',
                  border: `5px solid ${lensId !== 'none' ? '#FF4F04' : 'rgba(255,255,255,0.32)'}`,
                  cursor: cameraReady ? 'pointer' : 'not-allowed',
                }}
              />
              <span style={{ width: 54, textAlign: 'center', fontSize: 11, color: 'rgba(255,255,255,0.5)', fontWeight: 700 }}>
                {facing === 'user' ? 'Front' : 'Rear'}
              </span>
            </div>
          </>
        ) : (
          <div style={{ display: 'flex', gap: 10 }}>
            <button
              type="button"
              onClick={() => setCaptured(null)}
              style={{ flex: 1, height: 48, borderRadius: 999, background: 'rgba(255,255,255,0.1)', color: '#fff', fontSize: 14, fontWeight: 800, border: 'none', cursor: 'pointer' }}
            >
              Retake
            </button>
            <button
              type="button"
              onClick={() => onCapture({ ...captured, filterId: lensId })}
              style={{ flex: 2, height: 48, borderRadius: 999, background: '#FF4F04', color: '#fff', fontSize: 14.5, fontWeight: 800, border: 'none', cursor: 'pointer', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 8 }}
            >
              <Check size={18} weight="bold" /> Use {captured.type === 'video' ? 'Video' : 'Photo'}
            </button>
          </div>
        )}
      </div>
    </div>
  );
}
