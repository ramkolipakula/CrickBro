import { useState } from 'react';
import { motion } from 'framer-motion';
import { soundEngine } from '../../audio/soundEngine';
import { CINEMATIC_EASE } from '../../motion/easings';
import { useCrickBroStore } from '../../store/useCrickBroStore';

interface FighterProfile {
  name: string;
  role: string;
  team: string;
  accentHex: string;
  headlineMetricLabel: string;
  headlineMetricValue: string;
  metrics: Array<{ label: string; score: number; display: string }>;
}

interface MatchupPair {
  id: string;
  buttonLabel: string;
  title: string;
  subtitle: string;
  left: FighterProfile;
  right: FighterProfile;
}

const MATCHUPS: MatchupPair[] = [
  {
    id: 'verma-starc',
    buttonLabel: 'Verma vs Starc',
    title: 'Arjun Verma vs Mitchell Starc',
    subtitle: 'Death Overs · 145+ kph Left-Arm Pace vs 360° Finisher',
    left: {
      name: 'Arjun Verma',
      role: 'Finisher · RHB',
      team: 'IND',
      accentHex: '#3DF0FF',
      headlineMetricLabel: 'Death Strike Rate',
      headlineMetricValue: '198.4',
      metrics: [
        { label: 'Pace Strike Rate', score: 88, display: '183.3' },
        { label: 'Boundary %', score: 74, display: '24.6%' },
        { label: 'Pressure Calm', score: 92, display: '92/100' },
      ],
    },
    right: {
      name: 'Mitchell Starc',
      role: 'Strike Pace · LAF',
      team: 'AUS',
      accentHex: '#E8B84A',
      headlineMetricLabel: 'Yorker Accuracy',
      headlineMetricValue: '76.2%',
      metrics: [
        { label: 'Dot Ball %', score: 69, display: '38.4%' },
        { label: 'Death Wickets', score: 84, display: '14 wkts' },
        { label: 'Avg Velocity', score: 91, display: '146 kph' },
      ],
    },
  },
  {
    id: 'ind-aus-death',
    buttonLabel: 'IND vs AUS · Death',
    title: 'India vs Australia (Overs 16–20)',
    subtitle: 'Squad Tactical Split · Chase Execution vs Pace Defense',
    left: {
      name: 'India Chase Unit',
      role: 'Batting Group',
      team: 'IND',
      accentHex: '#38B87C',
      headlineMetricLabel: 'Death Run Rate',
      headlineMetricValue: '11.4 RPO',
      metrics: [
        { label: 'Boundary Freq', score: 82, display: '1 per 4.1b' },
        { label: 'Sixes / Innings', score: 79, display: '6.8' },
        { label: 'Chase Win %', score: 71, display: '71.0%' },
      ],
    },
    right: {
      name: 'Australia Pace Trio',
      role: 'Bowling Attack',
      team: 'AUS',
      accentHex: '#D92330',
      headlineMetricLabel: 'Death Economy',
      headlineMetricValue: '8.92',
      metrics: [
        { label: 'Slower-Ball Control', score: 80, display: '80/100' },
        { label: 'False Shot %', score: 76, display: '29.2%' },
        { label: 'Defend Rate', score: 68, display: '68.0%' },
      ],
    },
  },
];

/**
 * Split-Screen Head-to-Head Fight-Card Intro with VS slam animation.
 */
export function HeadToHeadFightCard() {
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const [selectedId, setSelectedId] = useState<string>(MATCHUPS[0].id);
  const active = MATCHUPS.find((m) => m.id === selectedId) ?? MATCHUPS[0];

  return (
    <section className="cb-glass-card rounded-panel p-6 sm:p-7 space-y-5 overflow-hidden">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-hairline pb-4">
        <div>
          <div className="font-mono text-[11px] text-telemetry">HEAD-TO-HEAD FIGHT CARD</div>
          <h2 className="font-display text-2xl sm:text-3xl tracking-wide text-floodlight mt-0.5">
            {active.title}
          </h2>
          <p className="text-xs text-floodlight-muted">{active.subtitle}</p>
        </div>

        <div className="flex flex-wrap items-center gap-2" role="group" aria-label="Select head-to-head matchup">
          {MATCHUPS.map((pair) => (
            <button
              key={pair.id}
              type="button"
              onClick={() => {
                void soundEngine.play('batCrack');
                setSelectedId(pair.id);
              }}
              className={`px-3 py-1.5 rounded-control text-xs font-mono border transition-colors ${
                pair.id === active.id
                  ? 'bg-floodlight text-night-pitch border-floodlight font-semibold'
                  : 'bg-surface-raised border-hairline text-floodlight-muted hover:text-floodlight'
              }`}
            >
              {pair.buttonLabel}
            </button>
          ))}
        </div>
      </div>

      {/* Split-Screen Slam Grid */}
      <div
        key={active.id}
        className="grid grid-cols-1 md:grid-cols-11 gap-4 items-center"
        data-testid="fight-card-split"
      >
        {/* Left Fighter */}
        <motion.div
          initial={reducedMotion ? false : { x: -34, opacity: 0 }}
          animate={{ x: 0, opacity: 1 }}
          transition={{ duration: 0.45, ease: CINEMATIC_EASE }}
          className="md:col-span-5 rounded-card bg-night-pitch/75 border border-hairline p-5 space-y-4"
        >
          <div className="flex items-start justify-between gap-3">
            <div>
              <div className="font-mono text-[11px] text-floodlight-muted">{active.left.role}</div>
              <div className="font-display text-3xl text-floodlight tracking-wide mt-0.5">
                {active.left.name}
              </div>
            </div>
            <div className="text-right">
              <div className="font-mono text-[10px] text-floodlight-dim">
                {active.left.headlineMetricLabel}
              </div>
              <div
                className="font-mono text-2xl font-bold tabular-nums"
                style={{ color: active.left.accentHex }}
              >
                {active.left.headlineMetricValue}
              </div>
            </div>
          </div>

          <div className="space-y-2.5">
            {active.left.metrics.map((m) => (
              <div key={m.label} className="space-y-1">
                <div className="flex justify-between text-xs font-mono">
                  <span className="text-floodlight-muted">{m.label}</span>
                  <span className="text-floodlight tabular-nums">{m.display}</span>
                </div>
                <div className="h-1.5 rounded-full bg-surface-raised overflow-hidden">
                  <motion.div
                    initial={reducedMotion ? false : { width: 0 }}
                    animate={{ width: `${m.score}%` }}
                    transition={{ duration: 0.65, ease: CINEMATIC_EASE }}
                    className="h-full rounded-full"
                    style={{ backgroundColor: active.left.accentHex }}
                  />
                </div>
              </div>
            ))}
          </div>
        </motion.div>

        {/* Center VS Slam Medallion */}
        <div className="md:col-span-1 flex justify-center">
          <motion.div
            initial={reducedMotion ? false : { scale: 1.8, opacity: 0 }}
            animate={{ scale: 1, opacity: 1 }}
            transition={{ duration: 0.36, delay: 0.14, ease: CINEMATIC_EASE }}
            className="w-12 h-12 rounded-full bg-leather border border-floodlight/35 flex items-center justify-center font-display text-xl tracking-wider text-floodlight shadow-rim"
          >
            VS
          </motion.div>
        </div>

        {/* Right Fighter */}
        <motion.div
          initial={reducedMotion ? false : { x: 34, opacity: 0 }}
          animate={{ x: 0, opacity: 1 }}
          transition={{ duration: 0.45, ease: CINEMATIC_EASE }}
          className="md:col-span-5 rounded-card bg-night-pitch/75 border border-hairline p-5 space-y-4"
        >
          <div className="flex items-start justify-between gap-3">
            <div>
              <div className="font-mono text-[11px] text-floodlight-muted">{active.right.role}</div>
              <div className="font-display text-3xl text-floodlight tracking-wide mt-0.5">
                {active.right.name}
              </div>
            </div>
            <div className="text-right">
              <div className="font-mono text-[10px] text-floodlight-dim">
                {active.right.headlineMetricLabel}
              </div>
              <div
                className="font-mono text-2xl font-bold tabular-nums"
                style={{ color: active.right.accentHex }}
              >
                {active.right.headlineMetricValue}
              </div>
            </div>
          </div>

          <div className="space-y-2.5">
            {active.right.metrics.map((m) => (
              <div key={m.label} className="space-y-1">
                <div className="flex justify-between text-xs font-mono">
                  <span className="text-floodlight-muted">{m.label}</span>
                  <span className="text-floodlight tabular-nums">{m.display}</span>
                </div>
                <div className="h-1.5 rounded-full bg-surface-raised overflow-hidden">
                  <motion.div
                    initial={reducedMotion ? false : { width: 0 }}
                    animate={{ width: `${m.score}%` }}
                    transition={{ duration: 0.65, ease: CINEMATIC_EASE }}
                    className="h-full rounded-full"
                    style={{ backgroundColor: active.right.accentHex }}
                  />
                </div>
              </div>
            ))}
          </div>
        </motion.div>
      </div>
    </section>
  );
}
