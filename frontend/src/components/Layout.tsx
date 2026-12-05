import { Suspense, lazy } from 'react';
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
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const introSeen = useCrickBroStore((s) => s.introSeen);
  const replayRequested = useCrickBroStore((s) => s.replayRequested);
  const showOpening = !introSeen || replayRequested;

  return (
    <SmoothScrollProvider>
      <div className="min-h-screen bg-night-pitch text-floodlight flex flex-col relative">
        {/* Atmospheric Night Stadium Layers (pointer-events-none, disabled in low-power mode) */}
        {!lowPowerMode && (
          <>
            <div className="pointer-events-none fixed inset-0 z-0 cb-vignette" aria-hidden="true" />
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

        <main className="flex-1 max-w-7xl w-full mx-auto px-4 sm:px-6 py-8 relative z-10 overflow-x-clip">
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
