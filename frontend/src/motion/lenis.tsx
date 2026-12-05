import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import Lenis from 'lenis';
import { useCrickBroStore } from '../store/useCrickBroStore';

const LenisContext = createContext<Lenis | null>(null);

export function useLenis(): Lenis | null {
  return useContext(LenisContext);
}

/**
 * Provides inertial Lenis smooth scrolling across the application shell.
 * Automatically disables itself under reduced-motion, low-power mode, or test/JSDOM environments.
 */
export function SmoothScrollProvider({ children }: { children: ReactNode }) {
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const lowPowerMode = useCrickBroStore((s) => s.lowPowerMode);
  const setReducedMotion = useCrickBroStore((s) => s.setReducedMotion);
  const [lenisInstance, setLenisInstance] = useState<Lenis | null>(null);

  useEffect(() => {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return;
    const mq = window.matchMedia('(prefers-reduced-motion: reduce)');
    setReducedMotion(mq.matches);
    const onChange = (e: MediaQueryListEvent) => setReducedMotion(e.matches);
    mq.addEventListener('change', onChange);
    return () => mq.removeEventListener('change', onChange);
  }, [setReducedMotion]);

  useEffect(() => {
    const isTestEnv =
      typeof navigator !== 'undefined' && navigator.userAgent.toLowerCase().includes('jsdom');
    if (typeof window === 'undefined' || isTestEnv || reducedMotion || lowPowerMode) {
      setLenisInstance(null);
      return;
    }

    const lenis = new Lenis({
      lerp: 0.085,
      smoothWheel: true,
      wheelMultiplier: 0.95,
    });

    setLenisInstance(lenis);
    let rafId = 0;

    const raf = (time: number) => {
      lenis.raf(time);
      rafId = window.requestAnimationFrame(raf);
    };
    rafId = window.requestAnimationFrame(raf);

    return () => {
      window.cancelAnimationFrame(rafId);
      lenis.destroy();
      setLenisInstance(null);
    };
  }, [reducedMotion, lowPowerMode]);

  return <LenisContext.Provider value={lenisInstance}>{children}</LenisContext.Provider>;
}
