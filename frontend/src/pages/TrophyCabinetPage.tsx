import { Suspense, lazy, useMemo, useState } from 'react';
import { motion, AnimatePresence } from 'framer-motion';
import { Award, Lock, Unlock } from 'lucide-react';
import { soundEngine } from '../audio/soundEngine';
import { INITIAL_TROPHIES, type TrophyAchievement } from '../data/showcaseData';
import { CINEMATIC_EASE } from '../motion/easings';
import { useCrickBroStore } from '../store/useCrickBroStore';

const LazyTrophyCanvas = lazy(() =>
  import('../experience/TrophyCabinetCanvas').then((m) => ({ default: m.TrophyCabinetCanvas }))
);

function detectWebGL(): boolean {
  if (typeof window === 'undefined') return false;
  if (navigator.userAgent.toLowerCase().includes('jsdom')) return false;
  try {
    const c = document.createElement('canvas');
    return Boolean(c.getContext('webgl2') || c.getContext('webgl'));
  } catch {
    return false;
  }
}

export function TrophyCabinetPage() {
  const lowPowerMode = useCrickBroStore((s) => s.lowPowerMode);
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const webglReady = useMemo(() => detectWebGL() && !lowPowerMode, [lowPowerMode]);

  const [trophies, setTrophies] = useState<TrophyAchievement[]>(INITIAL_TROPHIES);
  const [selectedId, setSelectedId] = useState(INITIAL_TROPHIES[0].id);
  const [unlockBanner, setUnlockBanner] = useState<string | null>(null);

  const selected = trophies.find((t) => t.id === selectedId) ?? trophies[0];
  const colorHex =
    selected.rarity === 'GOLD' ? '#E8B84A' : selected.rarity === 'CRIMSON' ? '#D92330' : '#3DF0FF';

  const unlockTrophy = (id: string) => {
    void soundEngine.play('trophyChime');
    setTrophies((prev) =>
      prev.map((t) => (t.id === id ? { ...t, unlocked: true } : t))
    );
    const target = trophies.find((t) => t.id === id);
    if (target) {
      setUnlockBanner(`${target.title} unlocked — "${target.commentaryLine}"`);
    }
  };

  return (
    <div className="space-y-8">
      <div className="border-b border-hairline pb-5 space-y-1.5">
        <div className="font-mono text-xs text-trophy">PROFILE · 3D TROPHY CABINET</div>
        <h1 className="font-display text-4xl sm:text-5xl text-floodlight">
          Honors Under the Lights
        </h1>
        <p className="text-sm text-floodlight-muted max-w-2xl">
          Inspect unlocked stadium honors in 3D or claim pending tactical milestones with a golden stinger.
        </p>
      </div>

      <AnimatePresence>
        {unlockBanner && (
          <motion.div
            initial={reducedMotion ? false : { opacity: 0, y: -8 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.35, ease: CINEMATIC_EASE }}
            data-testid="trophy-unlock-banner"
            className="rounded-panel border border-trophy/55 bg-trophy-soft px-5 py-4 flex items-center justify-between gap-3"
          >
            <div className="flex items-center gap-3">
              <Award className="w-5 h-5 text-trophy shrink-0" strokeWidth={1.5} aria-hidden="true" />
              <span className="text-xs sm:text-sm font-medium text-floodlight">{unlockBanner}</span>
            </div>
            <button
              type="button"
              onClick={() => setUnlockBanner(null)}
              className="text-xs font-mono text-trophy hover:text-floodlight"
            >
              Dismiss
            </button>
          </motion.div>
        )}
      </AnimatePresence>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* 3D Trophy Showcase Stage */}
        <div className="lg:col-span-6 cb-glass-card rounded-panel overflow-hidden border border-hairline">
          <div className="relative h-80 bg-night-pitch">
            {webglReady ? (
              <Suspense fallback={<TrophyFallbackEmblem color={colorHex} unlocked={selected.unlocked} />}>
                <LazyTrophyCanvas color={colorHex} unlocked={selected.unlocked} />
              </Suspense>
            ) : (
              <TrophyFallbackEmblem color={colorHex} unlocked={selected.unlocked} />
            )}

            <div className="pointer-events-none absolute top-4 left-4 font-mono text-[11px] px-2.5 py-1 rounded bg-night-pitch/85 border border-hairline text-floodlight-muted">
              {webglReady ? 'DRAG TO ORBIT · 3D STAGE' : '2D FALLBACK · LOW POWER'}
            </div>
          </div>

          <div className="p-6 border-t border-hairline space-y-2">
            <div className="flex items-center justify-between">
              <h2 className="font-display text-3xl text-floodlight">{selected.title}</h2>
              <span className="font-mono text-xs text-trophy">{selected.rarity}</span>
            </div>
            <p className="text-xs text-floodlight-muted">{selected.subtitle}</p>
            <p className="text-xs text-trophy italic">"{selected.commentaryLine}"</p>
          </div>
        </div>

        {/* Badge Cabinet Grid */}
        <div className="lg:col-span-6 space-y-3">
          {trophies.map((trophy) => {
            const active = trophy.id === selected.id;
            return (
              <div
                key={trophy.id}
                className={`cb-glass-card rounded-card p-5 flex items-center justify-between gap-4 transition-colors ${
                  active ? 'border-trophy/60 bg-surface-elevated/80' : ''
                }`}
              >
                <button
                  type="button"
                  onClick={() => {
                    void soundEngine.play('leatherTap');
                    setSelectedId(trophy.id);
                  }}
                  className="flex items-start gap-3.5 text-left flex-1 min-w-0"
                >
                  <div
                    className={`w-10 h-10 rounded-control border flex items-center justify-center shrink-0 ${
                      trophy.unlocked
                        ? 'bg-trophy-soft border-trophy/45 text-trophy'
                        : 'bg-night-pitch border-hairline text-floodlight-dim'
                    }`}
                  >
                    {trophy.unlocked ? (
                      <Unlock className="w-4 h-4" strokeWidth={1.5} aria-hidden="true" />
                    ) : (
                      <Lock className="w-4 h-4" strokeWidth={1.5} aria-hidden="true" />
                    )}
                  </div>
                  <div className="min-w-0">
                    <div className="font-display text-2xl text-floodlight leading-none">
                      {trophy.title}
                    </div>
                    <div className="text-xs text-floodlight-muted mt-1">{trophy.subtitle}</div>
                  </div>
                </button>

                {!trophy.unlocked ? (
                  <button
                    type="button"
                    onClick={() => {
                      setSelectedId(trophy.id);
                      unlockTrophy(trophy.id);
                    }}
                    className="px-3.5 py-2 rounded-control bg-trophy text-night-pitch text-xs font-semibold hover:opacity-90 shrink-0"
                  >
                    Unlock Badge
                  </button>
                ) : (
                  <span className="font-mono text-[11px] text-turf-live shrink-0">CLAIMED</span>
                )}
              </div>
            );
          })}
        </div>
      </div>
    </div>
  );
}

function TrophyFallbackEmblem({ color, unlocked }: { color: string; unlocked: boolean }) {
  return (
    <div className="w-full h-full flex items-center justify-center bg-gradient-to-b from-[#05080A] to-[#0B1410]">
      <div
        className="w-28 h-28 rounded-full border-2 flex items-center justify-center"
        style={{
          borderColor: unlocked ? color : 'rgba(245,243,234,0.16)',
          backgroundColor: unlocked ? 'rgba(232, 184, 74, 0.08)' : 'rgba(12, 18, 21, 0.8)',
        }}
      >
        <Award className="w-12 h-12" style={{ color: unlocked ? color : '#727D76' }} strokeWidth={1.5} />
      </div>
    </div>
  );
}
