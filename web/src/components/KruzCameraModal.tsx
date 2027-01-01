import { useEffect, useRef, useState } from 'react';
import { CameraRotate, Check, GridFour, Lightning, Timer, X } from '@phosphor-icons/react';
import {
  drawArLensOverlay,
  extractAnchorFromLandmarks,
  fallbackFaceAnchor,
  KRUZ_AR_LENSES,
  loadOptionalFaceLandmarker,
} from '../utils/arFaceFilters';

interface KruzCameraModalProps {
  onCapture: (result: { file: File; previewUrl: string; type: 'image' | 'video'; filterId: string }) => void;
  onClose: () => void;
  onToast?: (msg: string) => void;
}

/**
 * Unified Kruz Direct In-App Camera with real-time Snapchat-style AR Face Lenses,
 * 6 Gen Z aesthetic filters, front/rear flip, flash light, 3s/10s timer, photo & video capture.
 */
export function KruzCameraModal({ onCapture, onClose, onToast }: KruzCameraModalProps) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const landmarkerRef = useRef<any | null>(null);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const chunksRef = useRef<Blob[]>([]);
  const rafRef = useRef<number>(0);

  const [facing, setFacing] = useState<'user' | 'environment'>('user');
  const [lensId, setLensId] = useState<string>('none');
  const [flashOn, setFlashOn] = useState(false);
  const [gridOn, setGridOn] = useState(false);
  const [timerSec, setTimerSec] = useState<0 | 3 | 10>(0);
  const [countdown, setCountdown] = useState<number>(0);
  const [recording, setRecording] = useState(false);
  const [cameraReady, setCameraReady] = useState(false);
  const [captured, setCaptured] = useState<{ file: File; previewUrl: string; type: 'image' | 'video' } | null>(null);

  const lensRef = useRef(lensId);
  lensRef.current = lensId;
  const facingRef = useRef(facing);
  facingRef.current = facing;

  useEffect(() => {
    let alive = true;
    void loadOptionalFaceLandmarker().then((lm) => {
      if (alive) landmarkerRef.current = lm;
    });
    return () => { alive = false; };
  }, []);

  useEffect(() => {
    let cancelled = false;
    const start = async () => {
      streamRef.current?.getTracks().forEach((t) => t.stop());
      setCameraReady(false);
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
      if (video && canvas && video.readyState >= 2) {
        const w = canvas.width;
        const h = canvas.height;
        const ctx = canvas.getContext('2d');
        if (ctx) {
          const activeLens = KRUZ_AR_LENSES.find((l) => l.id === lensRef.current) || KRUZ_AR_LENSES[0];
          ctx.save();
          ctx.filter = activeLens.cssFilter;
          const vRatio = video.videoWidth / Math.max(1, video.videoHeight);
          const cRatio = w / Math.max(1, h);
          let sx = 0, sy = 0, sw = video.videoWidth, sh = video.videoHeight;
          if (vRatio > cRatio) {
            sw = video.videoHeight * cRatio;
            sx = (video.videoWidth - sw) / 2;
          } else {
            sh = video.videoWidth / cRatio;
            sy = (video.videoHeight - sh) / 2;
          }
          if (facingRef.current === 'user') {
            ctx.translate(w, 0);
            ctx.scale(-1, 1);
          }
          ctx.drawImage(video, sx, sy, sw, sh, 0, 0, w, h);
          ctx.restore();

          if (activeLens.kind === 'ar' || activeLens.id === 'vhs_90s') {
            let anchor = fallbackFaceAnchor(w, h);
            const lm = landmarkerRef.current;
            if (lm && activeLens.kind === 'ar') {
              try {
                const res = lm.detectForVideo(video, ts);
                if (res?.faceLandmarks?.[0]) {
                  anchor = extractAnchorFromLandmarks(
                    res.faceLandmarks[0],
                    res.faceBlendshapes?.[0]?.categories,
                    w,
                    h,
                    facingRef.current === 'user',
                  );
                }
              } catch {
                // Keep smooth fallback anchor
              }
            }
            drawArLensOverlay(ctx, activeLens.id, anchor, w, h, ts / 1000);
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
      const mr = new MediaRecorder(cStream, { mimeType: MediaRecorder.isTypeSupported('video/webm;codecs=vp8') ? 'video/webm;codecs=vp8' : 'video/webm' });
      chunksRef.current = [];
      mr.ondataavailable = (e) => { if (e.data.size > 0) chunksRef.current.push(e.data); };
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
                <Timer size={16} weight="bold" /> {timerSec > 0 ? `${timerSec}s` : ''}
              </button>
              <button type="button" onClick={() => setGridOn((v) => !v)} aria-label="Grid" style={{ width: 38, height: 38, borderRadius: '50%', background: gridOn ? '#FF4F04' : 'rgba(12,12,14,0.6)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer' }}>
                <GridFour size={18} />
              </button>
              <button type="button" onClick={() => setFacing((f) => (f === 'user' ? 'environment' : 'user'))} aria-label="Flip camera" style={{ width: 38, height: 38, borderRadius: '50%', background: 'rgba(12,12,14,0.6)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer' }}>
                <CameraRotate size={19} weight="fill" />
              </button>
            </div>
          )}
        </div>
      </div>

      {/* Bottom controls & Snapchat-style lens carousel */}
      <div style={{ background: '#0C0C0E', padding: '14px 12px calc(18px + var(--safe-bottom))', display: 'flex', flexDirection: 'column', gap: 12 }}>
        {captured ? (
          <div style={{ display: 'flex', gap: 12, padding: '0 8px' }}>
            <button type="button" onClick={() => setCaptured(null)} style={{ flex: 1, height: 48, borderRadius: 999, background: 'rgba(255,255,255,0.1)', color: '#fff', fontSize: 14.5, fontWeight: 700, border: 'none', cursor: 'pointer' }}>
              Retake
            </button>
            <button
              type="button"
              onClick={() => onCapture({ ...captured, filterId: lensId })}
              style={{ flex: 1, height: 48, borderRadius: 999, background: '#FF4F04', color: '#fff', fontSize: 14.5, fontWeight: 800, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 6, border: 'none', cursor: 'pointer' }}
            >
              <Check size={18} weight="bold" /> Use {captured.type === 'video' ? 'Video' : 'Photo'}
            </button>
          </div>
        ) : (
          <>
            <div style={{ display: 'flex', gap: 8, overflowX: 'auto', paddingBottom: 4 }}>
              {KRUZ_AR_LENSES.map((l) => {
                const active = lensId === l.id;
                return (
                  <button
                    key={l.id}
                    type="button"
                    onClick={() => setLensId(l.id)}
                    style={{
                      flexShrink: 0,
                      padding: '6px 13px',
                      borderRadius: 999,
                      background: active ? '#FF4F04' : 'rgba(255,255,255,0.1)',
                      color: '#fff',
                      fontSize: 12,
                      fontWeight: active ? 800 : 600,
                      border: active ? '1.5px solid #FFFFFF' : '1px solid rgba(255,255,255,0.12)',
                      cursor: 'pointer',
                    }}
                  >
                    {l.badge ? `${l.badge} · ` : ''}{l.label}
                  </button>
                );
              })}
            </div>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 28 }}>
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
                  border: `5px solid ${lensId !== 'none' ? '#FF4F04' : 'rgba(255,255,255,0.35)'}`,
                  cursor: cameraReady ? 'pointer' : 'default',
                }}
              />
              <button
                type="button"
                disabled={!cameraReady}
                onClick={() => (recording ? stopVideo() : startVideo())}
                style={{
                  height: 40,
                  padding: '0 16px',
                  borderRadius: 999,
                  background: recording ? '#EF4444' : 'rgba(255,255,255,0.12)',
                  color: '#fff',
                  fontSize: 12.5,
                  fontWeight: 800,
                  border: 'none',
                  cursor: 'pointer',
                }}
              >
                {recording ? 'Stop ●' : 'Record Video'}
              </button>
            </div>
          </>
        )}
      </div>
    </div>
  );
}
