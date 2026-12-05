import { Suspense, lazy } from 'react';
import { Outlet, useLocation } from 'react-router-dom';
import { useCrickBroStore } from '../store/useCrickBroStore';
import { SmoothScrollProvider } from '../motion/lenis';
import { CustomCursor } from './CustomCursor';
import { Footer } from './Footer';
import { Navbar } from './Navbar';

const LazyOpeningCinema = lazy(() =>
  import('../experience/OpeningCinemaScene').then((m) => ({ default: m.OpeningCinemaScene }))
);

export function Layout() {
  const location = useLocation();
  const lowPowerMode = useCrickBroStore((s) => s.lowPowerMode);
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

        <main
          key={location.pathname}
          className="flex-1 max-w-7xl w-full mx-auto px-4 sm:px-6 py-8 relative z-10 cb-scene-enter"
        >
          <Outlet />
        </main>

        <Footer />
      </div>
    </SmoothScrollProvider>
  );
}
