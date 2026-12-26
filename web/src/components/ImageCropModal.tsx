import { useEffect, useRef, useState } from 'react';

export type CropAspect = 'avatar-circle' | 'avatar-square' | 'banner';

interface ImageCropModalProps {
  src: string;
  aspect: CropAspect;
  title?: string;
  onCancel: () => void;
  onApply: (result: { dataUrl: string; file: File }) => void;
}

/**
 * Reusable X-style interactive image crop & adjust modal (drag to pan + slider/wheel zoom).
 * Reused across User Profile, Communities, and Group Chats.
 */
export function ImageCropModal({ src, aspect, title = 'Move and scale', onCancel, onApply }: ImageCropModalProps) {
  const stageRef = useRef<HTMLDivElement>(null);
  const imgRef = useRef<HTMLImageElement | null>(null);
  const [imgSize, setImgSize] = useState({ w: 0, h: 0 });
  const [stageSize, setStageSize] = useState({ w: 360, h: 480 });
  const [zoom, setZoom] = useState(1);
  const [offset, setOffset] = useState({ x: 0, y: 0 });
  const [dragging, setDragging] = useState(false);
  const dragStartRef = useRef({ x: 0, y: 0, ox: 0, oy: 0 });

  useEffect(() => {
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.onload = () => {
      imgRef.current = img;
      setImgSize({ w: img.naturalWidth, h: img.naturalHeight });
    };
    img.src = src;
  }, [src]);

  useEffect(() => {
    const el = stageRef.current;
    if (!el) return;
    const measure = () => setStageSize({ w: el.clientWidth || 360, h: el.clientHeight || 480 });
    measure();
    window.addEventListener('resize', measure);
    return () => window.removeEventListener('resize', measure);
  }, []);

  const pad = 24;
  const cropW =
    aspect === 'banner'
      ? Math.max(180, stageSize.w - pad * 2)
      : Math.max(140, Math.min(stageSize.w, stageSize.h) - pad * 2);
  const cropH = aspect === 'banner' ? cropW / 3 : cropW;
  const baseScale = imgSize.w > 0 && imgSize.h > 0 ? Math.max(cropW / imgSize.w, cropH / imgSize.h) : 1;
  const totalScale = baseScale * zoom;

  const clamp = (z: number, x: number, y: number) => {
    const s = baseScale * z;
    const maxX = Math.max(0, (imgSize.w * s - cropW) / 2);
    const maxY = Math.max(0, (imgSize.h * s - cropH) / 2);
    return {
      x: Math.max(-maxX, Math.min(maxX, x)),
      y: Math.max(-maxY, Math.min(maxY, y)),
    };
  };

  const applyZoom = (nextZoom: number) => {
    const z = Math.max(1, Math.min(4, nextZoom));
    setZoom(z);
    setOffset((prev) => clamp(z, prev.x, prev.y));
  };

  const handleApply = () => {
    const img = imgRef.current;
    if (!img || imgSize.w === 0) return;
    const outW = aspect === 'banner' ? 1200 : 512;
    const outH = aspect === 'banner' ? 400 : 512;
    const canvas = document.createElement('canvas');
    canvas.width = outW;
    canvas.height = outH;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const drawW = imgSize.w * totalScale;
    const drawH = imgSize.h * totalScale;
    const cropLeft = (stageSize.w - cropW) / 2;
    const cropTop = (stageSize.h - cropH) / 2;
    const imgLeft = stageSize.w / 2 - drawW / 2 + offset.x;
    const imgTop = stageSize.h / 2 - drawH / 2 + offset.y;

    const sx = Math.max(0, (cropLeft - imgLeft) / totalScale);
    const sy = Math.max(0, (cropTop - imgTop) / totalScale);
    const sw = Math.min(imgSize.w - sx, cropW / totalScale);
    const sh = Math.min(imgSize.h - sy, cropH / totalScale);

    ctx.drawImage(img, sx, sy, sw, sh, 0, 0, outW, outH);
    const dataUrl = canvas.toDataURL('image/jpeg', 0.88);
    canvas.toBlob(
      (blob) => {
        const file = new File([blob || new Blob()], `kruz-${aspect}-${Date.now()}.jpg`, { type: 'image/jpeg' });
        onApply({ dataUrl, file });
      },
      'image/jpeg',
      0.88,
    );
  };

  const borderRadius = aspect === 'avatar-circle' ? '50%' : aspect === 'avatar-square' ? '28px' : '0px';

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 200,
        background: '#000000',
        display: 'flex',
        flexDirection: 'column',
      }}
    >
      <header
        style={{
          height: 56,
          padding: '0 16px',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          background: 'rgba(0,0,0,0.92)',
          flexShrink: 0,
        }}
      >
        <button type="button" onClick={onCancel} style={{ color: '#FFFFFF', fontSize: 15, fontWeight: 500 }}>
          Cancel
        </button>
        <span style={{ color: '#FFFFFF', fontSize: 16, fontWeight: 700 }}>{title}</span>
        <button
          type="button"
          onClick={handleApply}
          disabled={imgSize.w === 0}
          style={{
            height: 32,
            padding: '0 16px',
            borderRadius: 99,
            background: imgSize.w > 0 ? '#FFFFFF' : '#3A3A40',
            color: imgSize.w > 0 ? '#0B0B0D' : '#8C8C94',
            fontSize: 13.5,
            fontWeight: 700,
          }}
        >
          Apply
        </button>
      </header>

      <div
        ref={stageRef}
        onPointerDown={(e) => {
          setDragging(true);
          dragStartRef.current = { x: e.clientX, y: e.clientY, ox: offset.x, oy: offset.y };
          (e.currentTarget as HTMLDivElement).setPointerCapture(e.pointerId);
        }}
        onPointerMove={(e) => {
          if (!dragging) return;
          const dx = e.clientX - dragStartRef.current.x;
          const dy = e.clientY - dragStartRef.current.y;
          setOffset(clamp(zoom, dragStartRef.current.ox + dx, dragStartRef.current.oy + dy));
        }}
        onPointerUp={() => setDragging(false)}
        onPointerCancel={() => setDragging(false)}
        onWheel={(e) => {
          e.preventDefault();
          applyZoom(zoom - e.deltaY * 0.002);
        }}
        style={{
          flex: 1,
          position: 'relative',
          overflow: 'hidden',
          touchAction: 'none',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          cursor: dragging ? 'grabbing' : 'grab',
        }}
      >
        {imgSize.w > 0 && (
          <img
            src={src}
            alt=""
            draggable={false}
            style={{
              width: imgSize.w * totalScale,
              height: imgSize.h * totalScale,
              transform: `translate(${offset.x}px, ${offset.y}px)`,
              userSelect: 'none',
              pointerEvents: 'none',
              maxWidth: 'none',
              maxHeight: 'none',
            }}
          />
        )}
        <div
          style={{
            position: 'absolute',
            width: cropW,
            height: cropH,
            borderRadius,
            border: '1.5px solid #FFFFFF',
            boxShadow: '0 0 0 9999px rgba(0, 0, 0, 0.72)',
            pointerEvents: 'none',
          }}
        />
      </div>

      <footer
        style={{
          padding: '16px 24px 24px',
          background: 'rgba(0,0,0,0.92)',
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          gap: 10,
          flexShrink: 0,
        }}
      >
        <span style={{ color: '#B3B3BC', fontSize: 12.5 }}>
          {aspect === 'banner' ? 'Drag and zoom to frame banner' : 'Drag and zoom to frame photo'}
        </span>
        <div style={{ width: '100%', maxWidth: 360, display: 'flex', alignItems: 'center', gap: 12 }}>
          <button type="button" onClick={() => applyZoom(zoom - 0.25)} style={{ color: '#FFFFFF', fontSize: 20 }}>
            −
          </button>
          <input
            type="range"
            min={1}
            max={4}
            step={0.05}
            value={zoom}
            onChange={(e) => applyZoom(Number(e.target.value))}
            style={{ flex: 1, accentColor: '#FF4F04' }}
          />
          <button type="button" onClick={() => applyZoom(zoom + 0.25)} style={{ color: '#FFFFFF', fontSize: 18 }}>
            +
          </button>
        </div>
        {(zoom > 1.02 || offset.x !== 0 || offset.y !== 0) && (
          <button
            type="button"
            onClick={() => {
              setZoom(1);
              setOffset({ x: 0, y: 0 });
            }}
            style={{ color: '#FF4F04', fontSize: 13, fontWeight: 700 }}
          >
            Reset
          </button>
        )}
      </footer>
    </div>
  );
}
