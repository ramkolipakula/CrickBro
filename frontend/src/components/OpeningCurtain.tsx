import { useEffect, useState } from 'react';
import { ArrowRight, Compass, X } from 'lucide-react';
import { AnalystCharacter } from './AnalystCharacter';

interface OpeningCurtainProps {
  onExploreMatches: () => void;
  onSeeHowItWorks: () => void;
  forceOpen?: boolean;
  onDismiss?: () => void;
}

const SESSION_KEY = 'crickbro_opening_seen_v1';

export function OpeningCurtain({
  onExploreMatches,
  onSeeHowItWorks,
  forceOpen = false,
  onDismiss,
}: OpeningCurtainProps) {
  const [visible, setVisible] = useState<boolean>(() => {
    if (forceOpen) return true;
    try {
      return window.sessionStorage.getItem(SESSION_KEY) !== '1';
    } catch {
      return false;
    }
  });
  const [curtainsParted, setCurtainsParted] = useState(false);

  useEffect(() => {
    if (forceOpen) {
      setVisible(true);
      setCurtainsParted(false);
    }
  }, [forceOpen]);

  useEffect(() => {
    if (!visible) return;
    const prefersReduced =
      typeof window !== 'undefined' &&
      window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
    if (prefersReduced) {
      setCurtainsParted(true);
      return;
    }
    const timer = window.setTimeout(() => setCurtainsParted(true), 160);
    return () => window.clearTimeout(timer);
  }, [visible]);

  const closeCurtain = (callback?: () => void) => {
    try {
      window.sessionStorage.setItem(SESSION_KEY, '1');
    } catch {
      // Ignore storage errors
    }
    setVisible(false);
    onDismiss?.();
    callback?.();
  };

  if (!visible) return null;

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-morning-pitch overflow-hidden"
      role="dialog"
      aria-modal="true"
      aria-labelledby="opening-headline"
      data-testid="opening-curtain"
    >
      {/* Early-morning Test cricket pitch illustration background */}
      <svg
        viewBox="0 0 1200 720"
        preserveAspectRatio="xMidYMid slice"
        className="absolute inset-0 w-full h-full pointer-events-none select-none opacity-80"
        aria-hidden="true"
      >
        <defs>
          <radialGradient id="morning-sun" cx="76%" cy="22%" r="48%">
            <stop offset="0%" stopColor="#FFFDF6" stopOpacity="1" />
            <stop offset="45%" stopColor="#EAF0E5" stopOpacity="0.6" />
            <stop offset="100%" stopColor="#F7F5EE" stopOpacity="0" />
          </radialGradient>
          <linearGradient id="pitch-strip" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#7D9B63" stopOpacity="0.22" />
            <stop offset="100%" stopColor="#2F6B50" stopOpacity="0.14" />
          </linearGradient>
        </defs>

        <rect width="1200" height="720" fill="url(#morning-sun)" />
        {/* Outfield subtle horizon ring */}
        <ellipse cx="600" cy="640" rx="560" ry="220" fill="#EAF0E5" opacity="0.7" />
        {/* 22-yard pitch perspective */}
        <polygon points="555,440 645,440 720,720 480,720" fill="url(#pitch-strip)" stroke="#7D9B63" strokeOpacity="0.35" strokeWidth="1.5" />
        {/* Crease markings */}
        <line x1="538" y1="490" x2="662" y2="490" stroke="#FFFFFF" strokeWidth="2.5" opacity="0.85" />
        <line x1="510" y1="590" x2="690" y2="590" stroke="#FFFFFF" strokeWidth="2.5" opacity="0.85" />
        {/* Stumps silhouette */}
        <g stroke="#123F32" strokeWidth="2.4" strokeLinecap="round" opacity="0.65">
          <line x1="592" y1="452" x2="592" y2="490" />
          <line x1="600" y1="452" x2="600" y2="490" />
          <line x1="608" y1="452" x2="608" y2="490" />
          <line x1="590" y1="452" x2="610" y2="452" />
        </g>
        {/* Red leather cricket ball */}
        <g transform="translate(725, 575)">
          <circle cx="0" cy="0" r="24" fill="#B64035" />
          <circle cx="-6" cy="-7" r="7" fill="#D5665B" opacity="0.45" />
          <path d="M -17 -15 Q 0 0 -17 15" stroke="#F7F5EE" strokeWidth="1.6" strokeDasharray="3 2" fill="none" />
          <path d="M -13 -18 Q 5 0 -13 18" stroke="#F7F5EE" strokeWidth="1.4" strokeDasharray="3 2" fill="none" />
        </g>
      </svg>

      {/* Architectural pavilion curtain panels */}
      <div
        className={`fixed inset-y-0 left-0 w-1/2 bg-paper border-r border-hairline z-20 pointer-events-none ${
          curtainsParted ? 'curtain-panel-left-open' : ''
        }`}
        aria-hidden="true"
      />
      <div
        className={`fixed inset-y-0 right-0 w-1/2 bg-paper border-l border-hairline z-20 pointer-events-none ${
          curtainsParted ? 'curtain-panel-right-open' : ''
        }`}
        aria-hidden="true"
      />

      {/* Top Skip / Enter control — always immediately reachable */}
      <div className="fixed top-5 right-5 z-30">
        <button
          type="button"
          onClick={() => closeCurtain()}
          className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-control text-xs font-medium bg-surface/90 backdrop-blur border border-hairline text-ink hover:bg-surface shadow-editorial transition-colors"
        >
          <span>Skip to Matchday</span>
          <X className="h-3.5 w-3.5" aria-hidden="true" />
        </button>
      </div>

      {/* Main editorial stage */}
      <div className="relative z-10 max-w-5xl mx-auto px-6 py-10 grid grid-cols-1 md:grid-cols-12 gap-8 items-center">
        <div className="md:col-span-7 space-y-6 animate-editorial-in">
          <div className="inline-flex items-center gap-2.5 px-3 py-1 rounded-full bg-surface border border-hairline text-xs font-medium text-forest">
            <span className="h-2 w-2 rounded-full bg-cricketRed" aria-hidden="true" />
            <span>CrickBro · The Art of the Match</span>
          </div>

          <h1
            id="opening-headline"
            className="font-editorial text-4xl sm:text-5xl lg:text-6xl text-forest leading-[1.1]"
          >
            Every match has a moment.
          </h1>

          <p className="text-base sm:text-lg text-inkMuted max-w-xl leading-relaxed">
            CrickBro helps you understand the moments that change cricket.
          </p>

          <div className="flex flex-wrap items-center gap-3 pt-2">
            <button
              type="button"
              onClick={() => closeCurtain(onExploreMatches)}
              className="inline-flex items-center gap-2 px-5 py-3 rounded-control text-sm font-semibold bg-forest text-paper hover:bg-forestMid transition-colors shadow-editorial"
            >
              <span>Explore Matches</span>
              <ArrowRight className="h-4 w-4" aria-hidden="true" />
            </button>
            <button
              type="button"
              onClick={() => closeCurtain(onSeeHowItWorks)}
              className="inline-flex items-center gap-2 px-5 py-3 rounded-control text-sm font-medium bg-surface border border-hairline text-ink hover:border-forestMid transition-colors"
            >
              <Compass className="h-4 w-4 text-forestMid" aria-hidden="true" />
              <span>See How CrickBro Works</span>
            </button>
          </div>
        </div>

        <div className="md:col-span-5 flex flex-col items-center md:items-end animate-editorial-in">
          <div className="bg-surface/90 backdrop-blur border border-hairline rounded-panel p-6 shadow-editorial max-w-xs w-full flex flex-col items-center text-center">
            <AnalystCharacter variant="hero" />
            <div className="mt-3 text-sm font-semibold text-forest">Bro — Your Match Analyst</div>
            <p className="mt-1 text-xs text-inkMuted leading-relaxed">
              From morning pitch tension to final-over bowling choices, I translate the match into plain language.
            </p>
          </div>
        </div>
      </div>
    </div>
  );
}
