import { createContext, useCallback, useContext, useMemo, useRef, useState, type ReactNode } from 'react';

interface ChromeState {
  chromeHidden: boolean;
  headerOffsetPx: number;
  feedScrolled: boolean;
}

interface ChromeActions {
  setChromeHidden: (hidden: boolean) => void;
  resetChrome: () => void;
  handleMainScroll: (el: HTMLElement, autoHideChrome: boolean) => void;
}

const ChromeStateContext = createContext<ChromeState>({
  chromeHidden: false,
  headerOffsetPx: 0,
  feedScrolled: false,
});

const ChromeActionsContext = createContext<ChromeActions>({
  setChromeHidden: () => {},
  resetChrome: () => {},
  handleMainScroll: () => {},
});

export function ChromeProvider({ children }: { children: ReactNode }) {
  const [chromeHidden, setChromeHidden] = useState(false);
  const [headerOffsetPx, setHeaderOffsetPx] = useState(0);
  const [feedScrolled, setFeedScrolled] = useState(false);
  const headerOffsetRef = useRef(0);
  const lastScrollTopRef = useRef(0);

  const resetChrome = useCallback(() => {
    lastScrollTopRef.current = 0;
    headerOffsetRef.current = 0;
    setHeaderOffsetPx(0);
    setChromeHidden(false);
    setFeedScrolled(false);
  }, []);

  const handleMainScroll = useCallback((el: HTMLElement, autoHideChrome: boolean) => {
    if (!autoHideChrome) return;
    if (el.scrollHeight <= el.clientHeight + 8) {
      lastScrollTopRef.current = 0;
      headerOffsetRef.current = 0;
      setHeaderOffsetPx(0);
      setChromeHidden(false);
      setFeedScrolled(false);
      return;
    }
    const st = Math.max(0, el.scrollTop);
    const delta = st - lastScrollTopRef.current;
    lastScrollTopRef.current = st;
    const nextOffset = st <= 0 ? 0 : Math.max(0, Math.min(56, headerOffsetRef.current + delta));
    if (nextOffset !== headerOffsetRef.current) {
      headerOffsetRef.current = nextOffset;
      setHeaderOffsetPx(nextOffset);
      setChromeHidden(nextOffset >= 48);
    }
    const nextScrolled = st > nextOffset + 4;
    setFeedScrolled((prev) => (prev === nextScrolled ? prev : nextScrolled));
  }, []);

  const stateValue = useMemo(
    () => ({ chromeHidden, headerOffsetPx, feedScrolled }),
    [chromeHidden, headerOffsetPx, feedScrolled],
  );

  const actionsValue = useMemo(
    () => ({ setChromeHidden, resetChrome, handleMainScroll }),
    [setChromeHidden, resetChrome, handleMainScroll],
  );

  return (
    <ChromeActionsContext.Provider value={actionsValue}>
      <ChromeStateContext.Provider value={stateValue}>
        {children}
      </ChromeStateContext.Provider>
    </ChromeActionsContext.Provider>
  );
}

export function useChrome() {
  return useContext(ChromeStateContext);
}

export function useChromeActions() {
  return useContext(ChromeActionsContext);
}
