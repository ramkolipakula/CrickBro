import { motion } from 'framer-motion';
import { CINEMATIC_EASE } from '../../motion/easings';
import { useCrickBroStore } from '../../store/useCrickBroStore';
import type { WinProbabilityTrendPoint } from '../../types/cricket';

/**
 * Living Win-Probability Momentum River:
 * Draws an animated, flowing curve across overs with 50% equilibrium line and turning-point nodes.
 */
export function MomentumRiver({
  trend,
  battingTeam,
  bowlingTeam,
  currentBattingProb,
}: {
  trend: WinProbabilityTrendPoint[];
  battingTeam: string;
  bowlingTeam: string;
  currentBattingProb: number;
}) {
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);

  const points =
    trend.length >= 2
      ? trend
      : [
          { label: 'Start', overNumber: 0, runs: 0, wickets: 0, battingWinProbability: 50, bowlingWinProbability: 50 },
          {
            label: 'Now',
            overNumber: 17,
            runs: 160,
            wickets: 4,
            battingWinProbability: currentBattingProb,
            bowlingWinProbability: 100 - currentBattingProb,
          },
        ];

  const width = 560;
  const height = 160;
  const padX = 24;
  const padY = 18;

  const coords = points.map((pt, idx) => {
    const x = padX + (idx / Math.max(1, points.length - 1)) * (width - padX * 2);
    const y = padY + ((100 - pt.battingWinProbability) / 100) * (height - padY * 2);
    return { x, y, pt };
  });

  const linePath = coords
    .map((c, idx) => `${idx === 0 ? 'M' : 'L'} ${c.x.toFixed(1)} ${c.y.toFixed(1)}`)
    .join(' ');
  const areaPath = `${linePath} L ${coords[coords.length - 1].x.toFixed(1)} ${height - padY} L ${coords[0].x.toFixed(1)} ${height - padY} Z`;

  return (
    <div className="rounded-card bg-night-pitch/70 border border-hairline p-4 space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2 text-xs font-mono">
        <span className="text-floodlight-muted">MOMENTUM RIVER</span>
        <div className="flex items-center gap-3 tabular-nums">
          <span className="text-turf-live">
            {battingTeam} {currentBattingProb.toFixed(1)}%
          </span>
          <span className="text-leather-bright">
            {bowlingTeam} {(100 - currentBattingProb).toFixed(1)}%
          </span>
        </div>
      </div>

      <svg
        viewBox={`0 0 ${width} ${height}`}
        className="w-full h-36"
        role="img"
        aria-label={`Win probability momentum river: ${battingTeam} ${currentBattingProb.toFixed(1)}%`}
      >
        <defs>
          <linearGradient id="river-fill" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#3DF0FF" stopOpacity="0.32" />
            <stop offset="100%" stopColor="#0F3D2A" stopOpacity="0.04" />
          </linearGradient>
        </defs>

        {/* 50% Momentum Midline */}
        <line
          x1={padX}
          y1={height / 2}
          x2={width - padX}
          y2={height / 2}
          stroke="rgba(245,243,234,0.14)"
          strokeDasharray="4 4"
        />

        <path d={areaPath} fill="url(#river-fill)" />

        <motion.path
          d={linePath}
          fill="none"
          stroke="#3DF0FF"
          strokeWidth="2.5"
          strokeLinecap="round"
          initial={reducedMotion ? false : { pathLength: 0 }}
          animate={{ pathLength: 1 }}
          transition={{ duration: 0.9, ease: CINEMATIC_EASE }}
        />

        {coords.map(({ x, y, pt }, idx) => (
          <g key={idx}>
            <circle cx={x} cy={y} r="3.5" fill="#F5F3EA" stroke="#05080A" strokeWidth="1.5" />
            <text
              x={x}
              y={height - 3}
              textAnchor="middle"
              fill="#727D76"
              fontSize="9"
              fontFamily="JetBrains Mono"
            >
              {pt.label}
            </text>
          </g>
        ))}
      </svg>
    </div>
  );
}
