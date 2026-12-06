import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { motion } from 'framer-motion';
import { Award, Film, Play } from 'lucide-react';
import { soundEngine } from '../audio/soundEngine';
import { WagonWheelAndPitchMap } from '../components/cockpit/WagonWheelAndPitchMap';
import { PLAYER_BIOPICS } from '../data/showcaseData';
import { CINEMATIC_EASE } from '../motion/easings';
import { useCrickBroStore } from '../store/useCrickBroStore';

export function PlayerBiopicPage() {
  const { playerId } = useParams<{ playerId?: string }>();
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);

  const initial = PLAYER_BIOPICS.find((p) => p.id === playerId) ?? PLAYER_BIOPICS[0];
  const [selectedId, setSelectedId] = useState(initial.id);
  const player = PLAYER_BIOPICS.find((p) => p.id === selectedId) ?? PLAYER_BIOPICS[0];

  const width = 560;
  const height = 160;
  const padX = 28;
  const padY = 24;
  const points = player.careerCurve.map((pt, idx) => {
    const x = padX + (idx / Math.max(1, player.careerCurve.length - 1)) * (width - padX * 2);
    const y = padY + ((100 - pt.rating) / 100) * (height - padY * 2);
    return { x, y, pt };
  });
  const curvePath = points
    .map((p, idx) => `${idx === 0 ? 'M' : 'L'} ${p.x.toFixed(1)} ${p.y.toFixed(1)}`)
    .join(' ');

  return (
    <div className="space-y-12">
      {/* Player Switcher & Opening Title Card */}
      <section className="cb-glass-card rounded-panel p-7 sm:p-10 space-y-6">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-hairline pb-4">
          <div className="font-mono text-xs text-trophy">
            THE BIOPIC · JERSEY #{player.jerseyNumber} · {player.country.toUpperCase()}
          </div>
          <div className="flex flex-wrap items-center gap-2">
            {PLAYER_BIOPICS.map((p) => (
              <button
                key={p.id}
                type="button"
                onClick={() => {
                  void soundEngine.play('leatherTap');
                  setSelectedId(p.id);
                }}
                className={`px-3 py-1.5 rounded-control text-xs font-mono border transition-colors ${
                  p.id === player.id
                    ? 'bg-floodlight text-night-pitch border-floodlight font-semibold'
                    : 'bg-surface-raised border-hairline text-floodlight-muted hover:text-floodlight'
                }`}
              >
                {p.name}
              </button>
            ))}
          </div>
        </div>

        <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-end">
          <div className="lg:col-span-7 space-y-3">
            <div className="text-xs font-medium text-telemetry">{player.role}</div>
            <h1 className="font-display text-5xl sm:text-7xl tracking-wide text-floodlight leading-none">
              {player.name}
            </h1>
            <p className="text-base text-floodlight-muted max-w-xl leading-relaxed">
              {player.tagline}
            </p>
          </div>

          <div className="lg:col-span-5 grid grid-cols-3 gap-3 tabular-nums">
            <div className="rounded-card bg-night-pitch/70 border border-hairline p-4">
              <div className="text-[11px] font-mono text-floodlight-muted">
                {player.careerStats.runsOrWicketsLabel}
              </div>
              <div className="text-2xl font-mono font-bold text-floodlight mt-1">
                {player.careerStats.runsOrWickets}
              </div>
            </div>
            <div className="rounded-card bg-night-pitch/70 border border-hairline p-4">
              <div className="text-[11px] font-mono text-floodlight-muted">
                {player.careerStats.strikeRateOrEcoLabel}
              </div>
              <div className="text-2xl font-mono font-bold text-telemetry mt-1">
                {player.careerStats.strikeRateOrEco}
              </div>
            </div>
            <div className="rounded-card bg-night-pitch/70 border border-hairline p-4">
              <div className="text-[11px] font-mono text-floodlight-muted">
                {player.careerStats.highestLabel}
              </div>
              <div className="text-2xl font-mono font-bold text-trophy mt-1">
                {player.careerStats.highest}
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* Self-Drawing Career Graph */}
      <section className="cb-glass-card rounded-panel p-6 sm:p-8 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h2 className="font-display text-3xl text-floodlight">Career Ascent Trajectory</h2>
            <p className="text-xs text-floodlight-muted">
              Pressure-adjusted impact rating drawn across six seasons.
            </p>
          </div>
          <Link
            to="/reels"
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-control bg-surface-raised border border-hairline text-xs font-medium text-floodlight hover:border-trophy/50"
          >
            <Film className="w-3.5 h-3.5 text-trophy" strokeWidth={1.5} aria-hidden="true" />
            <span>Watch Signature Clips</span>
          </Link>
        </div>

        <svg viewBox={`0 0 ${width} ${height}`} className="w-full h-44" role="img" aria-label="Career impact trajectory">
          <motion.path
            d={curvePath}
            fill="none"
            stroke="#E8B84A"
            strokeWidth="2.8"
            strokeLinecap="round"
            initial={reducedMotion ? false : { pathLength: 0 }}
            whileInView={{ pathLength: 1 }}
            viewport={{ once: true, amount: 0.4 }}
            transition={{ duration: 1.0, ease: CINEMATIC_EASE }}
          />
          {points.map(({ x, y, pt }) => (
            <g key={pt.year}>
              <circle cx={x} cy={y} r="4.5" fill="#F5F3EA" stroke="#05080A" strokeWidth="1.5" />
              <text x={x} y={height - 4} textAnchor="middle" fill="#A4ADA6" fontSize="10" fontFamily="JetBrains Mono">
                {pt.year}
              </text>
            </g>
          ))}
        </svg>
      </section>

      {/* Film Chapters */}
      <section className="space-y-4">
        <h2 className="font-display text-3xl text-floodlight">Film Chapters</h2>
        <div className="grid grid-cols-1 md:grid-cols-3 gap-5">
          {player.chapters.map((ch, idx) => (
            <motion.article
              key={ch.roman}
              initial={reducedMotion ? false : { opacity: 0, y: 16 }}
              whileInView={{ opacity: 1, y: 0 }}
              viewport={{ once: true, amount: 0.2 }}
              transition={{ duration: 0.5, delay: idx * 0.08, ease: CINEMATIC_EASE }}
              className="cb-glass-card rounded-card p-6 flex flex-col justify-between gap-5"
            >
              <div className="space-y-2.5">
                <div className="font-mono text-xs text-trophy">{ch.roman}</div>
                <h3 className="font-display text-3xl text-floodlight">{ch.title}</h3>
                <p className="text-xs text-floodlight-muted leading-relaxed">{ch.narrative}</p>
              </div>
              <div className="pt-3 border-t border-hairline flex items-baseline justify-between">
                <span className="text-[11px] font-mono text-floodlight-dim">{ch.statLabel}</span>
                <span className="font-mono text-base font-bold text-telemetry tabular-nums">
                  {ch.statValue}
                </span>
              </div>
            </motion.article>
          ))}
        </div>
      </section>

      {/* Scroll-Filled Shot Map */}
      <WagonWheelAndPitchMap shots={player.signatureShots} />

      {/* Gold Milestones */}
      <section className="space-y-4">
        <div className="flex items-center gap-2">
          <Award className="w-5 h-5 text-trophy" strokeWidth={1.5} aria-hidden="true" />
          <h2 className="font-display text-3xl text-floodlight">Milestone Moments in Gold</h2>
        </div>
        <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
          {player.milestones.map((m) => (
            <div
              key={m.title}
              className="cb-glass-card rounded-card border-trophy/35 bg-trophy-soft/35 p-5 space-y-2"
            >
              <div className="flex items-center justify-between text-xs font-mono text-trophy">
                <span>{m.year}</span>
                <span className="font-bold">{m.figure}</span>
              </div>
              <div className="font-display text-2xl text-floodlight">{m.title}</div>
              <div className="flex items-center justify-between text-xs text-floodlight-muted pt-1">
                <span>{m.venue}</span>
                <Link
                  to="/reels"
                  className="inline-flex items-center gap-1 text-trophy hover:text-floodlight"
                >
                  <Play className="w-3 h-3" strokeWidth={1.5} aria-hidden="true" />
                  <span>Replay</span>
                </Link>
              </div>
            </div>
          ))}
        </div>
      </section>
    </div>
  );
}
