import { useEffect, useMemo, useRef, useState } from 'react';

interface VirtualListOptions {
  count: number;
  estimateSize?: number;
  overscan?: number;
  enabled?: boolean;
}

/**
 * Lightweight zero-dependency dynamic windowing hook supporting both
 * document/window scroll (desktop) and element scroll (mobile .shell-main).
 * Falls back transparently when disabled or when item count is small (<= 24).
 */
export function useVirtualList({
  count,
  estimateSize = 240,
  overscan = 6,
  enabled = true,
}: VirtualListOptions) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const sizesRef = useRef<Map<number, number>>(new Map());
  const [range, setRange] = useState<{ start: number; end: number }>({
    start: 0,
    end: Math.min(count, 24),
  });
  const [measureEpoch, setMeasureEpoch] = useState(0);

  const shouldVirtualize = enabled && count > 24;

  const offsets = useMemo(() => {
    const arr = new Float64Array(count + 1);
    let acc = 0;
    for (let i = 0; i < count; i += 1) {
      arr[i] = acc;
      acc += sizesRef.current.get(i) ?? estimateSize;
    }
    arr[count] = acc;
    return arr;
  }, [count, estimateSize, measureEpoch]);

  useEffect(() => {
    if (!shouldVirtualize) {
      setRange({ start: 0, end: count });
      return undefined;
    }

    let rafId = 0;
    const updateWindow = () => {
      rafId = 0;
      const el = containerRef.current;
      if (!el) return;
      const scroller = el.closest('.shell-main') as HTMLElement | null;
      const isDesktopDoc = typeof window !== 'undefined' && window.innerWidth >= 768 && (!scroller || getComputedStyle(scroller).overflowY === 'visible');
      const rect = el.getBoundingClientRect();
      const viewportH = isDesktopDoc ? window.innerHeight : (scroller?.clientHeight || window.innerHeight);
      const viewTop = isDesktopDoc ? -rect.top : (scroller ? scroller.getBoundingClientRect().top - rect.top : -rect.top);
      const viewBottom = viewTop + viewportH;

      // Binary search for start index
      let lo = 0;
      let hi = count - 1;
      while (lo < hi) {
        const mid = (lo + hi) >> 1;
        if (offsets[mid + 1] < viewTop) lo = mid + 1;
        else hi = mid;
      }
      const start = Math.max(0, lo - overscan);

      let end = lo;
      while (end < count && offsets[end] <= viewBottom) {
        end += 1;
      }
      end = Math.min(count, end + overscan);

      setRange((prev) => (prev.start === start && prev.end === end ? prev : { start, end }));
    };

    const schedule = () => {
      if (!rafId) rafId = window.requestAnimationFrame(updateWindow);
    };

    updateWindow();
    const scroller = containerRef.current?.closest('.shell-main') as HTMLElement | null;
    window.addEventListener('scroll', schedule, { passive: true });
    window.addEventListener('resize', schedule, { passive: true });
    scroller?.addEventListener('scroll', schedule, { passive: true });

    return () => {
      if (rafId) window.cancelAnimationFrame(rafId);
      window.removeEventListener('scroll', schedule);
      window.removeEventListener('resize', schedule);
      scroller?.removeEventListener('scroll', schedule);
    };
  }, [shouldVirtualize, count, offsets, overscan]);

  const measureElement = (index: number) => (node: HTMLElement | null) => {
    if (!node || !shouldVirtualize) return;
    const h = node.getBoundingClientRect().height;
    if (h > 0 && Math.abs((sizesRef.current.get(index) ?? 0) - h) > 2) {
      sizesRef.current.set(index, h);
      setMeasureEpoch((n) => n + 1);
    }
  };

  if (!shouldVirtualize) {
    return {
      containerRef,
      virtualized: false,
      startIndex: 0,
      endIndex: count,
      paddingTop: 0,
      paddingBottom: 0,
      measureElement,
    };
  }

  const startIndex = Math.max(0, Math.min(range.start, count));
  const endIndex = Math.max(startIndex, Math.min(range.end, count));
  const paddingTop = offsets[startIndex] || 0;
  const paddingBottom = Math.max(0, (offsets[count] || 0) - (offsets[endIndex] || 0));

  return {
    containerRef,
    virtualized: true,
    startIndex,
    endIndex,
    paddingTop,
    paddingBottom,
    measureElement,
  };
}
