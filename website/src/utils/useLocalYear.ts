import { useEffect, useState } from 'react';

const MAX_TIMEOUT_MS = 24 * 60 * 60 * 1000;

export function getLocalYear(): number {
  return new Date().getFullYear();
}

/**
 * Returns the visitor's local calendar year and rolls over automatically
 * at midnight on January 1 if the tab remains open across the year boundary.
 */
export function useLocalYear(): number {
  const [year, setYear] = useState<number>(() => getLocalYear());

  useEffect(() => {
    let timerId: number | null = null;

    const scheduleCheck = () => {
      if (timerId !== null) {
        window.clearTimeout(timerId);
        timerId = null;
      }
      const now = new Date();
      const currentYear = now.getFullYear();
      setYear((prev) => (prev === currentYear ? prev : currentYear));
      const nextJan1 = new Date(currentYear + 1, 0, 1, 0, 0, 1, 0).getTime();
      const delay = Math.max(1000, Math.min(nextJan1 - now.getTime(), MAX_TIMEOUT_MS));
      timerId = window.setTimeout(scheduleCheck, delay);
    };

    const onVisibility = () => {
      if (!document.hidden) scheduleCheck();
    };

    scheduleCheck();
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      if (timerId !== null) window.clearTimeout(timerId);
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, []);

  return year;
}

export function applyCurrentYear(text: string, year: number = getLocalYear()): string {
  return text.replace(/\{\{CURRENT_YEAR\}\}/g, String(year));
}
