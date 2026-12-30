import { useRef, useState } from 'react';
import type { CSSProperties, PointerEvent } from 'react';

interface DraggableSheetOptions {
  allowExpand?: boolean;
  defaultHeight?: string;
  expandedHeight?: string;
  onDismiss: () => void;
}

/** Smooth velocity-aware pointer-driven drag sheet (dismisses off full panel height, zero stall). */
export function useDraggableSheet({
  allowExpand = true,
  defaultHeight,
  expandedHeight = '93%',
  onDismiss,
}: DraggableSheetOptions) {
  const [expanded, setExpanded] = useState(false);
  const [isDragging, setIsDragging] = useState(false);
  const [dragY, setDragY] = useState(0);
  const [exitDurMs, setExitDurMs] = useState(220);
  const startYRef = useRef<number | null>(null);
  const latestYRef = useRef(0);
  const lastMoveTimeRef = useRef(0);
  const lastMoveYRef = useRef(0);
  const velocityYRef = useRef(0);
  const dismissingRef = useRef(false);
  const panelElRef = useRef<HTMLElement | null>(null);
  const rafMoveRef = useRef<number | null>(null);

  const measureDismissTarget = () => {
    const h = panelElRef.current?.offsetHeight || 0;
    const vh = typeof window !== 'undefined' ? window.innerHeight : 844;
    return Math.max(h, vh * 0.78) + 48;
  };

  const onPointerDown = (e: PointerEvent<HTMLElement>) => {
    if (dismissingRef.current) return;
    if ((e.target as HTMLElement).closest('button')) return;
    panelElRef.current = (e.currentTarget.closest('.sheet-panel, .pm-sheet-panel, .modal-sheet') as HTMLElement | null) || e.currentTarget.parentElement;
    startYRef.current = e.clientY;
    latestYRef.current = 0;
    lastMoveYRef.current = e.clientY;
    lastMoveTimeRef.current = e.timeStamp || performance.now();
    velocityYRef.current = 0;
    setIsDragging(true);
    try {
      e.currentTarget.setPointerCapture(e.pointerId);
    } catch {
      // ignore if capture unsupported
    }
  };

  const onPointerMove = (e: PointerEvent<HTMLElement>) => {
    if (startYRef.current === null || dismissingRef.current) return;
    const now = e.timeStamp || performance.now();
    const dt = now - lastMoveTimeRef.current;
    if (dt > 4) {
      velocityYRef.current = ((e.clientY - lastMoveYRef.current) / dt) * 1000;
      lastMoveYRef.current = e.clientY;
      lastMoveTimeRef.current = now;
    }
    const raw = e.clientY - startYRef.current;
    const clamped = raw < 0 ? (allowExpand && !expanded ? Math.max(-44, raw) : raw * 0.16) : raw;
    latestYRef.current = clamped;
    if (rafMoveRef.current === null) {
      rafMoveRef.current = window.requestAnimationFrame(() => {
        rafMoveRef.current = null;
        setDragY(latestYRef.current);
      });
    }
  };

  const endDrag = () => {
    if (rafMoveRef.current !== null) {
      window.cancelAnimationFrame(rafMoveRef.current);
      rafMoveRef.current = null;
    }
    if (startYRef.current === null) return;
    const delta = latestYRef.current;
    const vy = velocityYRef.current;
    startYRef.current = null;
    latestYRef.current = 0;
    velocityYRef.current = 0;
    setIsDragging(false);

    const dismissOffscreen = () => {
      dismissingRef.current = true;
      const target = measureDismissTarget();
      const rem = Math.max(1, target - delta);
      const speed = Math.max(vy, 2400);
      const dur = Math.min(200, Math.max(95, Math.round((rem / speed) * 1000)));
      setExitDurMs(dur);
      setDragY(target);
      window.setTimeout(() => {
        dismissingRef.current = false;
        onDismiss();
      }, dur);
    };

    if (allowExpand && expanded) {
      const panelH = panelElRef.current?.offsetHeight || 640;
      if (delta >= Math.max(190, panelH * 0.42) || vy >= 1500) {
        dismissOffscreen();
        return;
      }
      if (delta > 56 || vy > 600) {
        setExpanded(false);
      }
      setExitDurMs(220);
      setDragY(0);
      return;
    }

    if (delta > 92 || (delta > 24 && vy > 850) || vy > 1350) {
      dismissOffscreen();
      return;
    }
    if (allowExpand && !expanded && (delta < -42 || vy < -680)) {
      setExpanded(true);
    }
    setExitDurMs(220);
    setDragY(0);
  };

  const handleProps = {
    onPointerDown,
    onPointerMove,
    onPointerUp: endDrag,
    onPointerCancel: endDrag,
    className: `sheet-handle-zone ${isDragging ? 'dragging' : ''}`,
  };

  const heightStyle = defaultHeight ? (expanded ? expandedHeight : defaultHeight) : undefined;
  const panelStyle: CSSProperties = {
    ...(heightStyle ? { height: heightStyle } : {}),
    transform: `translateY(${dragY}px)`,
    transition: isDragging
      ? 'none'
      : `transform ${exitDurMs}ms cubic-bezier(0.22, 1, 0.36, 1), height 0.26s cubic-bezier(0.22, 1, 0.36, 1)`,
  };

  const denom = Math.max(panelElRef.current?.offsetHeight || 620, 420);
  const fade = Math.min(1, Math.max(0, dragY / denom));
  const backdropStyle: CSSProperties = {
    background: `rgba(0, 0, 0, ${(0.64 * (1 - fade)).toFixed(3)})`,
    transition: isDragging ? 'none' : `background-color ${exitDurMs}ms ease`,
  };

  return { expanded, isDragging, dragY, handleProps, panelStyle, backdropStyle };
}
