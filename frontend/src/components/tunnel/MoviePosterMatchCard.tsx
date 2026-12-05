import { Link } from 'react-router-dom';
import { ArrowRight, MapPin, Radio } from 'lucide-react';
import { soundEngine } from '../../audio/soundEngine';
import { getTeamTint } from '../../data/tunnelContent';
import type { NormalizedMatchSummary } from '../../types/cricket';

interface MoviePosterMatchCardProps {
  match: NormalizedMatchSummary;
  winProbBatting?: number;
  isSimulated?: boolean;
}

/**
 * Movie-Poster Hero Card:
 * Team colors subtly bleed into the floodlight rim around a dark-glass score frame.
 */
export function MoviePosterMatchCard({
  match,
  winProbBatting = 58.4,
  isSimulated = false,
}: MoviePosterMatchCardProps) {
  const teamA = match.teams[0] ?? { name: 'Team A', shortName: 'TMA', logoUrl: null };
  const teamB = match.teams[1] ?? { name: 'Team B', shortName: 'TMB', logoUrl: null };
  const tintA = getTeamTint(teamA.name);
  const tintB = getTeamTint(teamB.name);

  const scoreFor = (teamName: string, idx: number) =>
    match.scores.find((s) => s.battingTeam.toLowerCase() === teamName.toLowerCase()) ??
    match.scores[idx];

  const scoreA = scoreFor(teamA.name, 0);
  const scoreB = scoreFor(teamB.name, 1);

  return (
    <div
      className="relative cb-glass-card rounded-panel p-6 sm:p-7 overflow-hidden"
      data-testid="movie-poster-match-card"
    >
      {/* Subtle Team-Color Floodlight Rim Bleed */}
      <div
        className="pointer-events-none absolute -top-16 -left-16 w-56 h-56 rounded-full blur-3xl opacity-30"
        style={{ background: tintA }}
        aria-hidden="true"
      />
      <div
        className="pointer-events-none absolute -bottom-16 -right-16 w-56 h-56 rounded-full blur-3xl opacity-25"
        style={{ background: tintB }}
        aria-hidden="true"
      />

      <div className="relative z-10 space-y-5">
        {/* Top Metadata Strip */}
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-hairline pb-3.5">
          <div className="flex items-center gap-2">
            {match.category === 'LIVE' ? (
              <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[11px] font-medium bg-leather-soft border border-leather-bright/40 text-floodlight">
                <Radio className="w-3 h-3 text-leather-bright" strokeWidth={1.5} aria-hidden="true" />
                <span>LIVE</span>
              </span>
            ) : (
              <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[11px] font-medium bg-surface-raised border border-hairline text-telemetry">
                <span>{match.category}</span>
              </span>
            )}
            <span className="font-mono text-[11px] px-2 py-0.5 rounded bg-night-pitch/80 border border-hairline text-floodlight-muted">
              {match.format}
            </span>
          </div>

          {isSimulated && (
            <span className="font-mono text-[11px] text-trophy">Simulated feed</span>
          )}
        </div>

        {/* Series & Poster Headline */}
        <div>
          <div className="text-xs text-floodlight-muted truncate">{match.seriesName}</div>
          <div className="mt-1 font-display text-3xl sm:text-4xl tracking-wide text-floodlight leading-none">
            {teamA.shortName} <span className="text-floodlight-dim">vs</span> {teamB.shortName}
          </div>
        </div>

        {/* Scoreboard Rows (Tabular Mono) */}
        <div className="space-y-2.5 bg-night-pitch/60 border border-hairline rounded-card p-4">
          {[
            { team: teamA, score: scoreA },
            { team: teamB, score: scoreB },
          ].map(({ team, score }) => (
            <div key={team.name} className="flex items-center justify-between gap-3">
              <div className="flex items-center gap-2.5 min-w-0">
                <span className="w-7 h-7 rounded-full bg-surface-raised border border-hairline flex items-center justify-center font-mono text-[11px] text-floodlight shrink-0">
                  {team.shortName}
                </span>
                <span className="text-sm font-medium text-floodlight truncate">{team.name}</span>
              </div>
              {score ? (
                <div className="font-mono text-base font-semibold text-floodlight tabular-nums shrink-0">
                  {score.runs}/{score.wickets}{' '}
                  <span className="text-xs font-normal text-floodlight-muted">({score.overs})</span>
                </div>
              ) : (
                <span className="font-mono text-xs text-floodlight-dim">Yet to bat</span>
              )}
            </div>
          ))}
        </div>

        {/* Status Line */}
        <p className="text-sm text-trophy font-medium leading-snug">{match.statusText}</p>

        {/* Win Probability Split Bar */}
        <div className="space-y-1.5">
          <div className="flex items-center justify-between text-[11px] font-mono text-floodlight-muted tabular-nums">
            <span>
              {teamA.shortName} {winProbBatting.toFixed(1)}%
            </span>
            <span>
              {teamB.shortName} {(100 - winProbBatting).toFixed(1)}%
            </span>
          </div>
          <div className="h-1.5 rounded-full bg-surface-raised overflow-hidden flex">
            <div
              className="h-full bg-turf-live transition-[width] duration-500 ease-cinematic"
              style={{ width: `${Math.max(8, Math.min(92, winProbBatting))}%` }}
            />
            <div
              className="h-full bg-leather-bright/80 flex-1"
            />
          </div>
        </div>

        {/* Footer Venue & CTA */}
        <div className="flex flex-wrap items-center justify-between gap-3 pt-1">
          <span className="inline-flex items-center gap-1.5 text-xs text-floodlight-muted truncate max-w-[200px]">
            <MapPin className="w-3.5 h-3.5 shrink-0" strokeWidth={1.5} aria-hidden="true" />
            <span className="truncate">{match.venue ?? 'Stadium Floodlights'}</span>
          </span>

          <Link
            to={`/live/${match.matchId}`}
            onClick={() => void soundEngine.play('batClick')}
            data-cursor="action"
            className="inline-flex items-center gap-2 px-4 py-2 rounded-control bg-floodlight text-night-pitch text-xs font-semibold hover:bg-white transition-colors"
          >
            <span>Open Match Cockpit</span>
            <ArrowRight className="w-3.5 h-3.5" strokeWidth={1.5} aria-hidden="true" />
          </Link>
        </div>
      </div>
    </div>
  );
}
