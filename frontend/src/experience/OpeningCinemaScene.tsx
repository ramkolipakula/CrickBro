import {
  Component,
  Suspense,
  lazy,
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from 'react';
import gsap from 'gsap';
import { Volume2, VolumeX, X } from 'lucide-react';
import { soundEngine } from '../audio/soundEngine';
import { CricketBallIcon } from '../components/icons/CricketIcons';
import { useCrickBroStore } from '../store/useCrickBroStore';
import type { OpeningDirectorState } from './StadiumOpeningCanvas';

const LazyStadiumCanvas = lazy(() =>
  import('./StadiumOpeningCanvas').then((m) => ({ default: m.StadiumOpeningCanvas }))
);

class WebGLErrorBoundary extends Component<
  { fallback: ReactNode; children: ReactNode },
  { hasError: boolean }
> {
  state = { hasError: false };
  static getDerivedStateFromError() {
    return { hasError: true };
  }
  render() {
    if (this.state.hasError) return this.props.fallback;
    return this.props.children;
  }
}

function detectWebGL(): boolean {
  if (typeof window === 'undefined') return false;
  if (navigator.userAgent.toLowerCase().includes('jsdom')) return false;
  try {
    const canvas = document.createElement('canvas');
    return Boolean(canvas.getContext('webgl2') || canvas.getContext('webgl'));
  } catch {
    return false;
  }
}

type StagePhase = 'GATE' | 'PLAYING' | 'REDUCED_STATIC';

interface OpeningCinemaSceneProps {
  forceOpen?: boolean;
  onComplete?: () => void;
}

const INITIAL_DIRECTOR: OpeningDirectorState = {
  coldLight: 0,
  seamGlow: 0.2,
  rimPulse: 0,
  camX: 0,
  camY: 0.15,
  camZ: 5.2,
  lookX: 0,
  lookY: 0,
  lookZ: 0,
  ballX: 0,
  ballY: 0,
  ballZ: 0,
  ballScale: 1,
  ballSpin: 0.75,
  bank1: 0,
  bank2: 0,
  bank3: 0,
  bank4: 0,
  crowdIntensity: 0,
  sparkBurst: 0,
  chromaticSplit: 0,
};

/**
 * 13.5s GSAP-choreographed Stadium Opening Cinema:
 * 1. Scoreboard preloader -> "Tap to enter the stadium" audio unlock gate
 * 2. 8-beat GSAP master timeline synced to Web Audio / MP3 stems & R3F 3D stage
 * 3. Skip control appears after 2s, remembers preference, and Navbar "Intro" replays anytime.
 */
export function OpeningCinemaScene({ forceOpen = false, onComplete }: OpeningCinemaSceneProps) {
  const introSeen = useCrickBroStore((s) => s.introSeen);
  const replayRequested = useCrickBroStore((s) => s.replayRequested);
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const lowPowerMode = useCrickBroStore((s) => s.lowPowerMode);
  const markIntroSeen = useCrickBroStore((s) => s.markIntroSeen);
  const setMuted = useCrickBroStore((s) => s.setMuted);

  const isOpen = forceOpen || replayRequested || !introSeen;
  const webglReady = useMemo(() => detectWebGL() && !lowPowerMode, [lowPowerMode]);

  const [stagePhase, setStagePhase] = useState<StagePhase>(() =>
    reducedMotion ? 'REDUCED_STATIC' : 'GATE'
  );
  const [loadScore, setLoadScore] = useState(0);
  const [skipVisible, setSkipVisible] = useState(false);
  const [beatCaption, setBeatCaption] = useState('THE TUNNEL IS QUIET');
  const [eyeCloseUp, setEyeCloseUp] = useState(false);

  const directorRef = useRef<OpeningDirectorState>({ ...INITIAL_DIRECTOR });
  const rootRef = useRef<HTMLDivElement>(null);
  const topBarRef = useRef<HTMLDivElement>(null);
  const bottomBarRef = useRef<HTMLDivElement>(null);
  const impactFlashRef = useRef<HTMLDivElement>(null);
  const titleWrapRef = useRef<HTMLDivElement>(null);
  const titleLettersRef = useRef<HTMLDivElement>(null);
  const lightSweepRef = useRef<HTMLDivElement>(null);
  const taglineRef = useRef<HTMLParagraphElement>(null);
  const flareRefs = useRef<Array<HTMLDivElement | null>>([]);
  const tlRef = useRef<gsap.core.Timeline | null>(null);

  useEffect(() => {
    if (!isOpen) return;
    setStagePhase(reducedMotion ? 'REDUCED_STATIC' : 'GATE');
    setSkipVisible(false);
    setEyeCloseUp(false);
    setBeatCaption('THE TUNNEL IS QUIET');
    directorRef.current = { ...INITIAL_DIRECTOR };
  }, [isOpen, reducedMotion]);

  // Scoreboard preloader digit count-up (000 -> 100)
  useEffect(() => {
    if (!isOpen || stagePhase !== 'GATE') return;
    setLoadScore(0);
    let current = 0;
    const timer = window.setInterval(() => {
      current = Math.min(100, current + 20);
      setLoadScore(current);
      if (current >= 100) window.clearInterval(timer);
    }, 90);
    return () => window.clearInterval(timer);
  }, [isOpen, stagePhase]);

  const finishIntro = useCallback(() => {
    tlRef.current?.kill();
    tlRef.current = null;
    soundEngine.stopAll();
    markIntroSeen();
    onComplete?.();
  }, [markIntroSeen, onComplete]);

  // Master 13.5s GSAP Cinema Timeline
  useEffect(() => {
    if (!isOpen || stagePhase !== 'PLAYING') return;

    const skipTimer = window.setTimeout(() => setSkipVisible(true), 2000);
    const d = directorRef.current;
    Object.assign(d, INITIAL_DIRECTOR);

    const ctx = gsap.context(() => {
      const tl = gsap.timeline({
        onComplete: () => {
          finishIntro();
        },
      });
      tlRef.current = tl;

      // Beat 1: 0.0s - 1.2s BLACK & distant crowd murmur
      tl.call(() => setBeatCaption('00.00 · TUNNEL SILENCE'), [], 0)
        .call(() => void soundEngine.play('crowdMurmur'), [], 0.85);

      // Beat 2: 1.2s - 3.4s Single cold light clicks on, dust motes, seam emerges
      tl.call(() => setBeatCaption('01.20 · THE SEAM IN DARKNESS'), [], 1.2)
        .to(d, { coldLight: 1, seamGlow: 0.85, duration: 0.55, ease: 'power2.out' }, 1.2)
        .call(() => setSkipVisible(true), [], 2.0);

      // Beat 3: 3.4s - 5.2s Camera pushes into seam + Heartbeat synced rim pulse
      tl.call(() => setBeatCaption('03.40 · HEARTBEAT AT THE CREASE'), [], 3.4)
        .to(d, { camZ: 2.05, camY: 0.05, ballSpin: 0.45, duration: 1.7, ease: 'power2.inOut' }, 3.4)
        .call(() => void soundEngine.play('heartbeat'), [], 3.6)
        .to(d, { rimPulse: 1, duration: 0.14, yoyo: true, repeat: 1 }, 3.6)
        .call(() => void soundEngine.play('heartbeat'), [], 4.4)
        .to(d, { rimPulse: 1, duration: 0.14, yoyo: true, repeat: 1 }, 4.4);

      // Beat 4: 5.2s - 7.4s 4 Floodlight towers ignite L -> R + 50,000 fan lights
      tl.call(() => setBeatCaption('05.20 · FLOODLIGHTS IGNITE'), [], 5.2)
        .to(d, { camZ: 6.4, camY: 1.4, lookZ: -14, duration: 1.8, ease: 'power3.out' }, 5.2);

      const bankTimes = [5.25, 5.65, 6.05, 6.45];
      bankTimes.forEach((time, idx) => {
        const key = `bank${idx + 1}` as 'bank1' | 'bank2' | 'bank3' | 'bank4';
        tl.call(() => void soundEngine.play('floodlightChunk'), [], time)
          .to(d, { [key]: 1, duration: 0.18, ease: 'power2.out' }, time)
          .to(
            flareRefs.current[idx],
            { opacity: 0.9, scaleX: 1.15, duration: 0.16, ease: 'power2.out' },
            time
          )
          .to(
            flareRefs.current[idx],
            { opacity: 0.25, scaleX: 1, duration: 0.5, ease: 'power2.out' },
            time + 0.16
          );
      });

      tl.to(d, { crowdIntensity: 1, duration: 1.2, ease: 'power2.out' }, 5.8);

      // Beat 5: 7.4s - 9.15s Ball bowled down pitch toward batter's eyes
      tl.call(() => setBeatCaption('07.40 · RELEASED AT 148 KPH'), [], 7.4)
        .call(() => void soundEngine.play('ballWhip'), [], 7.45)
        .to(
          d,
          {
            ballZ: -17.5,
            ballY: -0.65,
            ballSpin: 16,
            camZ: -14.8,
            camY: -0.45,
            lookZ: -20,
            duration: 1.45,
            ease: 'power3.in',
          },
          7.4
        )
        .call(() => setEyeCloseUp(true), [], 8.35);

      // Beat 6: 9.15s - 10.65s Sharp CRACK, controlled single impact flash, shake & slow-mo arc
      tl.call(() => {
        setEyeCloseUp(false);
        setBeatCaption('09.15 · SWEET SPOT IMPACT');
        void soundEngine.play('batCrack');
      }, [], 9.15)
        .to(d, { chromaticSplit: 1, sparkBurst: 1, duration: 0.08 }, 9.15)
        .to(impactFlashRef.current, { opacity: 0.55, duration: 0.06 }, 9.15)
        .to(impactFlashRef.current, { opacity: 0, duration: 0.35, ease: 'power2.out' }, 9.21)
        .fromTo(
          rootRef.current,
          { x: -6, y: 4 },
          { x: 0, y: 0, duration: 0.35, ease: 'elastic.out(1, 0.35)' },
          9.15
        )
        .to(
          d,
          {
            ballY: 6.8,
            ballZ: -31,
            ballX: 1.4,
            ballSpin: 2.2,
            camY: 2.2,
            lookY: 4.4,
            chromaticSplit: 0,
            duration: 1.45,
            ease: 'power1.out',
          },
          9.2
        );

      // Beat 7: 10.65s - 12.5s Crowd ROAR + ball bursts into CRICKBRO title + light sweep
      tl.call(() => {
        setBeatCaption('10.65 · STADIUM ROAR');
        void soundEngine.play('crowdSwell');
      }, [], 10.65)
        .to(d, { ballScale: 0.01, sparkBurst: 0.4, duration: 0.35, ease: 'power2.in' }, 10.65)
        .to(titleWrapRef.current, { opacity: 1, duration: 0.25 }, 10.8)
        .fromTo(
          titleLettersRef.current?.children ? Array.from(titleLettersRef.current.children) : [],
          { opacity: 0, y: 26, scale: 1.18 },
          {
            opacity: 1,
            y: 0,
            scale: 1,
            stagger: 0.045,
            duration: 0.65,
            ease: 'power3.out',
          },
          10.85
        )
        .fromTo(
          lightSweepRef.current,
          { xPercent: -120, opacity: 0.9 },
          { xPercent: 140, opacity: 0, duration: 0.95, ease: 'power2.inOut' },
          11.2
        )
        .fromTo(
          taglineRef.current,
          { opacity: 0, y: 10 },
          { opacity: 1, y: 0, duration: 0.55, ease: 'power2.out' },
          11.55
        );

      // Beat 8: 12.4s - 13.6s Letterbox bars retract + dissolve into live home
      tl.to(topBarRef.current, { yPercent: -100, duration: 0.75, ease: 'power3.inOut' }, 12.45)
        .to(bottomBarRef.current, { yPercent: 100, duration: 0.75, ease: 'power3.inOut' }, 12.45)
        .to(rootRef.current, { opacity: 0, duration: 0.55, ease: 'power2.inOut' }, 12.95);
    }, rootRef);

    return () => {
      window.clearTimeout(skipTimer);
      ctx.revert();
    };
  }, [isOpen, stagePhase, finishIntro]);

  if (!isOpen) return null;

  const startCinema = (withAudio: boolean) => {
    setMuted(!withAudio);
    if (withAudio) {
      soundEngine.unlock();
      void soundEngine.play('batClick');
    }
    setStagePhase('PLAYING');
  };

  return (
    <div
      ref={rootRef}
      role="dialog"
      aria-modal="true"
      aria-label="CrickBro stadium opening scene"
      data-testid="opening-cinema"
      className="fixed inset-0 z-[80] bg-[#020406] text-floodlight overflow-hidden select-none"
    >
      {/* 3D R3F Stage or WebGL-less atmospheric fallback */}
      {stagePhase === 'PLAYING' && (
        <div className="absolute inset-0">
          {webglReady ? (
            <WebGLErrorBoundary fallback={<AtmosphericStageFallback />}>
              <Suspense fallback={<AtmosphericStageFallback />}>
                <LazyStadiumCanvas directorRef={directorRef} />
              </Suspense>
            </WebGLErrorBoundary>
          ) : (
            <AtmosphericStageFallback />
          )}
        </div>
      )}

      {/* 4 Anamorphic Floodlight Lens Flare Streaks */}
      {stagePhase === 'PLAYING' && (
        <div className="pointer-events-none absolute inset-x-0 top-[18%] flex justify-around px-6 z-10">
          {[0, 1, 2, 3].map((idx) => (
            <div
              key={idx}
              ref={(el) => {
                flareRefs.current[idx] = el;
              }}
              style={{ opacity: 0 }}
              className="h-[2px] w-44 bg-gradient-to-r from-transparent via-floodlight to-transparent blur-[1px]"
            />
          ))}
        </div>
      )}

      {/* Batter's Visor / Eye Close-Up Reflection (Beat 5) */}
      {eyeCloseUp && (
        <div
          className="pointer-events-none absolute inset-0 z-20 flex items-center justify-center bg-night-pitch/70 backdrop-blur-[2px]"
          aria-hidden="true"
        >
          <div className="relative w-72 h-28 rounded-full border border-floodlight/20 bg-gradient-to-b from-[#0C1215] to-[#040608] flex items-center justify-center overflow-hidden shadow-2xl">
            <div className="w-20 h-20 rounded-full bg-gradient-to-br from-[#231914] to-[#08090B] border border-floodlight/20 flex items-center justify-center">
              <div className="w-9 h-9 rounded-full bg-[#020304] flex items-center justify-center relative">
                <span className="w-3.5 h-3.5 rounded-full bg-leather-bright shadow-[0_0_10px_#D92330]" />
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Controlled Single Impact Flash (Beat 6) */}
      <div
        ref={impactFlashRef}
        style={{ opacity: 0 }}
        className="pointer-events-none absolute inset-0 z-30 bg-floodlight"
        aria-hidden="true"
      />

      {/* Beat 7: Assembling CRICKBRO Title & Tagline */}
      <div
        ref={titleWrapRef}
        style={{ opacity: stagePhase === 'REDUCED_STATIC' ? 1 : 0 }}
        className="pointer-events-none absolute inset-0 z-30 flex flex-col items-center justify-center px-6 text-center"
      >
        <div className="relative overflow-hidden py-2 px-4">
          <h1
            ref={titleLettersRef}
            aria-label="CRICKBRO"
            className="font-display text-6xl sm:text-8xl md:text-9xl tracking-[0.14em] text-floodlight flex items-center justify-center"
          >
            {'CRICKBRO'.split('').map((ch, idx) => (
              <span key={idx} aria-hidden="true" className="inline-block">
                {ch}
              </span>
            ))}
          </h1>
          <div
            ref={lightSweepRef}
            style={{ opacity: 0 }}
            className="absolute inset-y-0 w-1/3 bg-gradient-to-r from-transparent via-floodlight/35 to-transparent skew-x-[-18deg]"
          />
        </div>
        <p
          ref={taglineRef}
          style={{ opacity: stagePhase === 'REDUCED_STATIC' ? 1 : 0 }}
          className="mt-2 font-sans text-base sm:text-lg tracking-[0.04em] text-trophy font-medium"
        >
          Feel Every Ball.
        </p>

        {stagePhase === 'REDUCED_STATIC' && (
          <div className="pointer-events-auto mt-8 flex flex-wrap items-center justify-center gap-3">
            <button
              type="button"
              onClick={finishIntro}
              className="px-6 py-3 rounded-control bg-floodlight text-night-pitch text-sm font-semibold hover:bg-white transition-colors"
            >
              Enter the Stadium
            </button>
          </div>
        )}
      </div>

      {/* 2.39:1 Cinema Letterbox Bars */}
      {stagePhase === 'PLAYING' && (
        <>
          <div
            ref={topBarRef}
            className="pointer-events-none fixed top-0 inset-x-0 h-[10vh] bg-black z-40 border-b border-white/5"
            aria-hidden="true"
          />
          <div
            ref={bottomBarRef}
            className="pointer-events-none fixed bottom-0 inset-x-0 h-[10vh] bg-black z-40 border-t border-white/5 flex items-center justify-between px-6"
          >
            <span className="font-mono text-[11px] tracking-widest text-floodlight-muted">
              {beatCaption}
            </span>
            <span className="font-mono text-[11px] text-floodlight-dim">2.39:1 · FLOODLIGHT FEED</span>
          </div>
        </>
      )}

      {/* Scoreboard Preloader & Audio Unlock Gate ("Tap to enter the stadium") */}
      {stagePhase === 'GATE' && (
        <div className="relative z-50 h-full w-full flex flex-col items-center justify-center px-6 text-center bg-gradient-to-b from-[#020406] via-[#05080A] to-[#0B1410]">
          <div className="max-w-md w-full cb-glass-card rounded-panel p-8 space-y-6">
            <div className="flex items-center justify-between text-xs font-mono text-floodlight-muted border-b border-hairline pb-3">
              <span>STADIUM TUNNEL · GATE 01</span>
              <span className="tabular-nums text-telemetry">{String(loadScore).padStart(3, '0')}% READY</span>
            </div>

            <div className="mx-auto w-14 h-14 rounded-full bg-leather/20 border border-leather/45 flex items-center justify-center text-leather-bright">
              <CricketBallIcon className="w-7 h-7 cb-seam-spin" aria-hidden="true" />
            </div>

            <div className="space-y-2">
              <h1 className="font-display text-4xl sm:text-5xl tracking-wider text-floodlight">
                CRICKBRO
              </h1>
              <p className="text-sm text-floodlight-muted leading-relaxed">
                Fifty thousand floodlights are waiting. Sound brings the seam, the crack of willow, and the roar.
              </p>
            </div>

            <div className="space-y-2.5 pt-1">
              <button
                type="button"
                onClick={() => startCinema(true)}
                className="w-full inline-flex items-center justify-center gap-2 px-5 py-3 rounded-control bg-floodlight text-night-pitch text-sm font-semibold hover:bg-white transition-colors"
              >
                <Volume2 className="w-4 h-4" strokeWidth={1.5} aria-hidden="true" />
                <span>Tap to enter the stadium</span>
              </button>

              <div className="grid grid-cols-2 gap-2">
                <button
                  type="button"
                  onClick={() => startCinema(false)}
                  className="inline-flex items-center justify-center gap-1.5 px-3 py-2 rounded-control bg-surface-raised border border-hairline text-xs font-medium text-floodlight-muted hover:text-floodlight transition-colors"
                >
                  <VolumeX className="w-3.5 h-3.5" strokeWidth={1.5} aria-hidden="true" />
                  <span>Enter muted</span>
                </button>
                <button
                  type="button"
                  onClick={finishIntro}
                  className="inline-flex items-center justify-center gap-1.5 px-3 py-2 rounded-control bg-surface-raised border border-hairline text-xs font-medium text-floodlight-muted hover:text-floodlight transition-colors"
                >
                  <span>Skip straight in</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Skip Button (appears after 2.0s during playback) */}
      {stagePhase === 'PLAYING' && skipVisible && (
        <div className="fixed top-[12vh] right-6 z-50">
          <button
            type="button"
            onClick={finishIntro}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-control bg-surface-card/90 backdrop-blur border border-hairline text-xs font-medium text-floodlight hover:border-floodlight/30 transition-colors"
          >
            <span>Skip</span>
            <X className="h-3.5 w-3.5" strokeWidth={1.5} aria-hidden="true" />
          </button>
        </div>
      )}
    </div>
  );
}

function AtmosphericStageFallback() {
  return (
    <div className="w-full h-full bg-gradient-to-b from-[#020406] via-[#05080A] to-[#0B1410] flex items-center justify-center">
      <div className="w-28 h-28 rounded-full bg-leather/25 border border-leather-bright/50 flex items-center justify-center text-leather-bright">
        <CricketBallIcon className="w-12 h-12 cb-seam-spin" aria-hidden="true" />
      </div>
    </div>
  );
}
