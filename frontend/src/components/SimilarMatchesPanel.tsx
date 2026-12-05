import { Link } from 'react-router-dom';
import { ArrowUpRight, History, Trophy } from 'lucide-react';
import type { HistoricalScenarioSearchResponse } from '../types/cricket';
import { EmptyState } from './StateFeedback';

export function SimilarMatchesPanel({
  data,
  isSample = false,
}: {
  data: HistoricalScenarioSearchResponse;
  isSample?: boolean;
}) {
  return (
    <div className="space-y-5">
      <div className="bg-surface border border-hairline rounded-panel p-5 shadow-editorial flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-start gap-3">
          <div className="h-9 w-9 rounded-control bg-amberClaySoft border border-amberClay/25 flex items-center justify-center shrink-0">
            <History className="h-4 w-4 text-amberClay" aria-hidden="true" />
          </div>
          <div>
            <div className="flex flex-wrap items-center gap-2">
              <h3 className="font-editorial text-lg text-forest">Historical Situation Comparison</h3>
              <span className="text-[11px] font-semibold px-2.5 py-0.5 rounded-full bg-amberClaySoft text-amberClay border border-amberClay/25">
                {isSample ? 'Sample Illustration' : 'Archived Match Data'}
              </span>
            </div>
            <p className="text-xs text-inkMuted mt-0.5">{data.message}</p>
          </div>
        </div>
        <div className="text-xs text-inkMuted font-mono tabular-nums">
          Archive: {data.archivedMatchesCount} match(es) · {data.evaluatedSnapshotsCount} snapshots
        </div>
      </div>

      {data.matches.length === 0 ? (
        <EmptyState
          title="No matching historical situations yet"
          description="Import Cricsheet T20 JSON matches into your PostgreSQL archive to compare live chases against real historical outcomes."
          action={
            <Link
              to="/replay"
              className="inline-flex items-center gap-2 px-4 py-2 rounded-control text-xs font-semibold bg-forest text-paper hover:bg-forestMid transition-colors"
            >
              Import Cricsheet Match
            </Link>
          }
        />
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {data.matches.map((m) => (
            <article
              key={`${m.matchId}-${m.inningsNumber}`}
              className="bg-surface border border-hairline rounded-panel p-5 shadow-editorial space-y-4"
            >
              <div className="flex items-start justify-between gap-3">
                <div>
                  <div className="text-[11px] font-mono text-inkMuted">
                    {m.format} · Innings {m.inningsNumber} · {m.matchDate}
                  </div>
                  <h4 className="font-editorial text-lg text-forest mt-0.5">{m.teams}</h4>
                  <div className="text-xs text-inkMuted">{m.venue}</div>
                </div>
                <span className="text-xs font-semibold tabular-nums px-2.5 py-1 rounded-full bg-pitchSoft text-forest border border-forest/20 shrink-0">
                  {m.similarityScore}% match
                </span>
              </div>

              <div className="bg-paper border border-hairline rounded-card p-3.5 text-xs space-y-1">
                <div className="text-inkMuted font-medium">Why this match is similar</div>
                <div className="font-semibold text-ink tabular-nums">{m.similarSituation}</div>
              </div>

              <div className="grid grid-cols-3 gap-2.5 text-xs tabular-nums">
                <div className="bg-paper border border-hairline rounded-control p-2.5">
                  <div className="text-inkMuted text-[11px]">Runs Afterward</div>
                  <div className="font-bold text-ink text-sm mt-0.5">
                    {m.runsScoredInRemainingOvers}
                  </div>
                </div>
                <div className="bg-paper border border-hairline rounded-control p-2.5">
                  <div className="text-inkMuted text-[11px]">Wickets Lost</div>
                  <div className="font-bold text-cricketRed text-sm mt-0.5">
                    {m.wicketsLostInRemainingOvers}
                  </div>
                </div>
                <div className="bg-paper border border-hairline rounded-control p-2.5">
                  <div className="text-inkMuted text-[11px]">Chasing Won</div>
                  <div className="font-bold text-ink text-sm mt-0.5">
                    {m.chasingTeamWon === null ? 'N/A' : m.chasingTeamWon ? 'Yes' : 'No'}
                  </div>
                </div>
              </div>

              <div className="flex items-center justify-between pt-3 border-t border-hairline text-xs">
                <span className="inline-flex items-center gap-1.5 text-forest font-semibold">
                  <Trophy className="h-3.5 w-3.5 text-amberClay" aria-hidden="true" />
                  {m.finalResult}
                </span>
                {!isSample && (
                  <Link
                    to={`/matches/${m.matchId}`}
                    className="inline-flex items-center gap-1 text-forestMid hover:text-forest font-semibold"
                  >
                    <span>Inspect Match</span>
                    <ArrowUpRight className="h-3.5 w-3.5" aria-hidden="true" />
                  </Link>
                )}
              </div>
            </article>
          ))}
        </div>
      )}
    </div>
  );
}
