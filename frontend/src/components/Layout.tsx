import { Suspense, lazy, useEffect } from 'react';
import { AnimatePresence, motion } from 'framer-motion';
import { Outlet, useLocation } from 'react-router-dom';
import { SmoothScrollProvider } from '../motion/lenis';
import { sceneCameraPan } from '../motion/variants';
import { useCrickBroStore } from '../store/useCrickBroStore';
import { CustomCursor } from './CustomCursor';
import { Footer } from './Footer';
import { Navbar } from './Navbar';

const LazyOpeningCinema = lazy(() =>
  import('../experience/OpeningCinemaScene').then((m) => ({ default: m.OpeningCinemaScene }))
);

export function Layout() {
  const location = useLocation();
  const lowPowerMode = useCrickBroStore((s) => s.lowPowerMode);
  const setLowPowerMode = useCrickBroStore((s) => s.setLowPowerMode);
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const introSeen = useCrickBroStore((s) => s.introSeen);
  const replayRequested = useCrickBroStore((s) => s.replayRequested);
  const showOpening = !introSeen || replayRequested;

  // Automatic low-power fallback heuristic when save-data or <= 2 hardware cores detected (unless already saved)
  useEffect(() => {
    if (typeof window === 'undefined') return;
    try {
      const saved = window.localStorage.getItem('crickbro_preferences_v1');
      if (saved) return;
      const nav = navigator as Navigator & { connection?: { saveData?: boolean } };
      if (nav.connection?.saveData || (navigator.hardwareConcurrency && navigator.hardwareConcurrency <= 2)) {
        setLowPowerMode(true);
      }
    } catch {
      // Ignore storage/hardware read errors
    }
  }, [setLowPowerMode]);

  return (
    <SmoothScrollProvider>
      <div className="min-h-screen bg-night-pitch text-floodlight flex flex-col relative">
        <a
          href="#main-content"
          className="sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-[100] focus:px-4 focus:py-2 focus:rounded-control focus:bg-floodlight focus:text-night-pitch focus:text-xs focus:font-semibold"
        >
          Skip to pitch content
        </a>

        {/* Atmospheric Night Stadium Layers (pointer-events-none, disabled in low-power mode) */}
        {!lowPowerMode && (
          <>
            <div
              className="pointer-events-none fixed inset-0 z-0 cb-vignette"
              data-testid="stadium-vignette"
              aria-hidden="true"
            />
            <div className="pointer-events-none fixed inset-0 z-[1] cb-film-grain opacity-75" aria-hidden="true" />
          </>
        )}

        {showOpening && (
          <Suspense fallback={null}>
            <LazyOpeningCinema />
          </Suspense>
        )}

        <CustomCursor />
        <Navbar />

        <main
          id="main-content"
          tabIndex={-1}
          className="flex-1 max-w-7xl w-full mx-auto px-4 sm:px-6 py-8 relative z-10 overflow-x-clip focus:outline-none"
        >
          {reducedMotion ? (
            <div key={location.pathname}>
              <Outlet />
            </div>
          ) : (
            <AnimatePresence mode="wait">
              <motion.div
                key={location.pathname}
                variants={sceneCameraPan}
                initial="initial"
                animate="animate"
                exit="exit"
              >
                <Outlet />
              </motion.div>
            </AnimatePresence>
          )}
        </main>

        <Footer />
      </div>
    </SmoothScrollProvider>
  );
}
