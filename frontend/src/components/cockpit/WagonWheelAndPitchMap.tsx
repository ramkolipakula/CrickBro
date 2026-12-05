import { useState } from 'react';
import { motion } from 'framer-motion';
import { CINEMATIC_EASE } from '../../motion/easings';
import { useCrickBroStore } from '../../store/useCrickBroStore';

export interface ShotTrajectory {
  id: string;
  angleDeg: number;
  distancePct: number;
  runs: 0 | 1 | 2 | 4 | 6 | 'W';
  label: string;
  pitchZone: 'YORKER' | 'FULL' | 'GOOD' | 'SHORT';
  lineOffsetPct: number; // -35 (leg) to +35 (off)
  lengthPct: number; // 12 (yorker) to 78 (short)
}

export const SAMPLE_SHOT_TRAJECTORIES: ShotTrajectory[] = [
  { id: 's1', angleDeg: -52, distancePct: 92, runs: 6, label: 'Deep Square Leg · 98m Six', pitchZone: 'FULL', lineOffsetPct: -12, lengthPct: 24 },
  { id: 's2', angleDeg: 38, distancePct: 86, runs: 4, label: 'Extra Cover Drive · Four', pitchZone: 'FULL', lineOffsetPct: 24, lengthPct: 28 },
  { id: 's3', angleDeg: -15, distancePct: 48, runs: 1, label: 'Long-On Single', pitchZone: 'GOOD', lineOffsetPct: -4, lengthPct: 44 },
  { id: 's4', angleDeg: 112, distancePct: 88, runs: 4, label: 'Third Man Cut · Four', pitchZone: 'SHORT', lineOffsetPct: 30, lengthPct: 72 },
  { id: 's5', angleDeg: -85, distancePct: 95, runs: 6, label: 'Fine Leg Flick · 86m Six', pitchZone: 'YORKER', lineOffsetPct: -18, lengthPct: 16 },
  { id: 's6', angleDeg: 68, distancePct: 34, runs: 0, label: 'Beaten Outside Off · Dot', pitchZone: 'GOOD', lineOffsetPct: 26, lengthPct: 48 },
];

function strokeColorFor(runs: ShotTrajectory['runs']): string {
  if (runs === 6) return '#E8B84A';
  if (runs === 4) return '#3DF0FF';
  if (runs === 'W') return '#D92330';
  if (runs === 0) return '#727D76';
  return '#F5F3EA';
}

/**
 * Interactive 2D/3D-Perspective Wagon Wheel & Pitch Map Beehive.
 * Animates delivery trajectories live as deliveries arrive.
 */
export function WagonWheelAndPitchMap({
  shots = SAMPLE_SHOT_TRAJECTORIES,
}: {
  shots?: ShotTrajectory[];
}) {
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const [filter, setFilter] = useState<'ALL' | 'BOUNDARIES' | 'DOTS'>('ALL');
  const [activeShotId, setActiveShotId] = useState<string | null>(shots[0]?.id ?? null);

  const visibleShots = shots.filter((s) => {
    if (filter === 'BOUNDARIES') return s.runs === 4 || s.runs === 6;
    if (filter === 'DOTS') return s.runs === 0 || s.runs === 'W';
    return true;
  });

  const activeShot = visibleShots.find((s) => s.id === activeShotId) ?? visibleShots[0] ?? null;

  return (
    <div className="cb-glass-card rounded-panel p-6 space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h3 className="font-display text-2xl tracking-wide text-floodlight">
            Wagon Wheel & Pitch Beehive
          </h3>
          <p className="text-xs text-floodlight-muted">
            Click any shot arc or landing marker to inspect delivery length and boundary zone.
          </p>
        </div>

        <div className="flex items-center gap-1.5" role="group" aria-label="Filter shot map">
          {(['ALL', 'BOUNDARIES', 'DOTS'] as const).map((key) => (
            <button
              key={key}
              type="button"
              onClick={() => setFilter(key)}
              className={`px-3 py-1 rounded-control text-[11px] font-mono border transition-colors ${
                filter === key
                  ? 'bg-floodlight text-night-pitch border-floodlight font-semibold'
                  : 'bg-surface-raised border-hairline text-floodlight-muted hover:text-floodlight'
              }`}
            >
              {key}
            </button>
          ))}
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-center">
        {/* 360° Wagon Wheel */}
        <div className="lg:col-span-6 flex flex-col items-center">
          <svg
            viewBox="0 0 260 260"
            className="w-full max-w-[260px]"
            role="img"
            aria-label="Interactive cricket wagon wheel shot map"
          >
            {/* Stadium Outfield Rings */}
            <circle cx="130" cy="130" r="118" fill="#07150F" stroke="rgba(245,243,234,0.14)" strokeWidth="1.5" />
            <circle cx="130" cy="130" r="76" fill="none" stroke="rgba(245,243,234,0.08)" strokeDasharray="3 3" />
            <rect x="122" y="102" width="16" height="56" rx="2" fill="#1C291E" stroke="rgba(245,243,234,0.18)" />
            <circle cx="130" cy="118" r="2.5" fill="#F5F3EA" />

            {/* Shot Trajectory Arcs */}
            {visibleShots.map((shot) => {
              const rad = ((shot.angleDeg - 90) * Math.PI) / 180;
              const radius = (shot.distancePct / 100) * 114;
              const x2 = 130 + Math.cos(rad) * radius;
              const y2 = 118 + Math.sin(rad) * radius;
              const ctrlX = (130 + x2) / 2 + Math.sin(rad) * 14;
              const ctrlY = (118 + y2) / 2 - Math.cos(rad) * 10;
              const color = strokeColorFor(shot.runs);
              const isSelected = activeShot?.id === shot.id;

              return (
                <g
                  key={shot.id}
                  onClick={() => setActiveShotId(shot.id)}
                  className="cursor-pointer"
                >
                  <motion.path
                    d={`M 130 118 Q ${ctrlX.toFixed(1)} ${ctrlY.toFixed(1)} ${x2.toFixed(1)} ${y2.toFixed(1)}`}
                    fill="none"
                    stroke={color}
                    strokeWidth={isSelected ? 2.8 : 1.75}
                    strokeOpacity={isSelected ? 1 : 0.65}
                    initial={reducedMotion ? false : { pathLength: 0 }}
                    animate={{ pathLength: 1 }}
                    transition={{ duration: 0.55, ease: CINEMATIC_EASE }}
                  />
                  <circle cx={x2} cy={y2} r={isSelected ? 5 : 3.5} fill={color} />
                </g>
              );
            })}
          </svg>
        </div>

        {/* Pitch Map / Beehive */}
        <div className="lg:col-span-6 space-y-3">
          <svg
            viewBox="0 0 260 220"
            className="w-full max-w-[280px] mx-auto"
            role="img"
            aria-label="Pitch delivery length heatmap and beehive"
          >
            {/* 22-Yard Perspective Strip */}
            <polygon
              points="75,20 185,20 225,200 35,200"
              fill="#0F2119"
              stroke="rgba(245,243,234,0.16)"
              strokeWidth="1.5"
            />
            {/* Zone Guides */}
            <line x1="65" y1="54" x2="195" y2="54" stroke="rgba(245,243,234,0.12)" strokeDasharray="3 3" />
            <line x1="53" y1="112" x2="207" y2="112" stroke="rgba(245,243,234,0.12)" strokeDasharray="3 3" />
            <line x1="42" y1="162" x2="218" y2="162" stroke="rgba(245,243,234,0.18)" />
            {/* Stumps */}
            <line x1="121" y1="18" x2="121" y2="34" stroke="#E8B84A" strokeWidth="2" />
            <line x1="130" y1="18" x2="130" y2="34" stroke="#E8B84A" strokeWidth="2" />
            <line x1="139" y1="18" x2="139" y2="34" stroke="#E8B84A" strokeWidth="2" />

            <text x="16" y="42" fill="#727D76" fontSize="9" fontFamily="JetBrains Mono">YORKER</text>
            <text x="16" y="88" fill="#727D76" fontSize="9" fontFamily="JetBrains Mono">FULL</text>
            <text x="16" y="138" fill="#727D76" fontSize="9" fontFamily="JetBrains Mono">GOOD</text>
            <text x="16" y="182" fill="#727D76" fontSize="9" fontFamily="JetBrains Mono">SHORT</text>

            {visibleShots.map((shot) => {
              const y = 26 + (shot.lengthPct / 100) * 165;
              const x = 130 + shot.lineOffsetPct * 1.4;
              const color = strokeColorFor(shot.runs);
              const isSelected = activeShot?.id === shot.id;

              return (
                <g
                  key={shot.id}
                  onClick={() => setActiveShotId(shot.id)}
                  className="cursor-pointer"
                >
                  {isSelected && (
                    <circle cx={x} cy={y} r="10" fill="none" stroke={color} strokeOpacity="0.45" strokeWidth="1.5" />
                  )}
                  <circle cx={x} cy={y} r={isSelected ? 5.5 : 4} fill={color} />
                </g>
              );
            })}
          </svg>

          {/* Selected Shot Telemetry */}
          {activeShot && (
            <div className="rounded-card bg-night-pitch/70 border border-hairline px-4 py-2.5 flex items-center justify-between gap-2 text-xs">
              <span className="text-floodlight font-medium">{activeShot.label}</span>
              <span className="font-mono text-trophy shrink-0">
                {activeShot.pitchZone} · {activeShot.runs === 'W' ? 'OUT' : `${activeShot.runs} RUNS`}
              </span>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
