import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { History, PlusCircle, RefreshCw, Trophy } from 'lucide-react';
import { cricketApi } from '../api/client';
import { EmptyState, ErrorState, LoadingSkeleton } from '../components/StateFeedback';
import type { MatchSummaryResponse } from '../types/cricket';

export function DashboardPage() {
  const [matches, setMatches] = useState<MatchSummaryResponse[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const loadMatches = async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await cricketApi.listMatches();
      setMatches(data);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load matches');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void loadMatches();
  }, []);

  const completedCount = matches.filter((m) => m.status === 'COMPLETED').length;
  const activeCount = matches.filter((m) => m.status === 'IN_PROGRESS').length;
  const replayCount = matches.filter((m) => m.source === 'CRICSHEET_REPLAY').length;

  return (
    <div className="space-y-7">
      <div className="flex flex-col sm:flex-row sm:items-end sm:justify-between gap-4 border-b border-hairline pb-6">
        <div>
          <div className="text-xs font-semibold text-forestMid">Match Lab</div>
          <h1 className="font-editorial text-3xl sm:text-4xl text-forest mt-1">
            Simulation & Custom Matches
          </h1>
          <p className="text-sm text-inkMuted mt-1">
            Score custom matches ball-by-ball through the MatchEngine or inspect imported Cricsheet replays.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => void loadMatches()}
            className="inline-flex items-center gap-2 px-3.5 py-2 rounded-control text-xs font-medium bg-surface border border-hairline text-ink hover:border-forestMid"
          >
            <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
            <span>Refresh</span>
          </button>
          <Link
            to="/replay"
            className="inline-flex items-center gap-2 px-3.5 py-2 rounded-control text-xs font-medium bg-surface border border-hairline text-ink hover:border-forestMid"
          >
            <History className="h-3.5 w-3.5 text-amberClay" aria-hidden="true" />
            <span>Import Replay</span>
          </Link>
          <Link
            to="/matches/new"
            className="inline-flex items-center gap-2 px-4 py-2 rounded-control text-xs font-semibold bg-forest text-paper hover:bg-forestMid transition-colors"
          >
            <PlusCircle className="h-3.5 w-3.5" aria-hidden="true" />
            <span>New Match</span>
          </Link>
        </div>
      </div>

      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
        <div className="bg-surface border border-hairline rounded-card p-4 shadow-editorial">
          <div className="text-xs font-medium text-inkMuted">Total Matches</div>
          <div className="text-2xl font-bold text-ink mt-1 tabular-nums">{matches.length}</div>
        </div>
        <div className="bg-surface border border-hairline rounded-card p-4 shadow-editorial">
          <div className="text-xs font-medium text-inkMuted">In Progress</div>
          <div className="text-2xl font-bold text-forest mt-1 tabular-nums">{activeCount}</div>
        </div>
        <div className="bg-surface border border-hairline rounded-card p-4 shadow-editorial">
          <div className="text-xs font-medium text-inkMuted">Completed</div>
          <div className="text-2xl font-bold text-ink mt-1 tabular-nums">{completedCount}</div>
        </div>
        <div className="bg-surface border border-hairline rounded-card p-4 shadow-editorial">
          <div className="text-xs font-medium text-inkMuted">Historical Replays</div>
          <div className="text-2xl font-bold text-amberClay mt-1 tabular-nums">{replayCount}</div>
        </div>
      </div>

      {loading ? (
        <LoadingSkeleton rows={2} message="Loading matches from backend..." />
      ) : error ? (
        <ErrorState
          title="Unable to load matches"
          message={error}
          onRetry={() => void loadMatches()}
        />
      ) : matches.length === 0 ? (
        <EmptyState
          title="No matches recorded yet"
          description="Create a custom T20 match to score ball-by-ball events or import a Cricsheet JSON file for historical replay."
          action={
            <div className="flex flex-wrap justify-center gap-3">
              <Link
                to="/matches/new"
                className="px-4 py-2 rounded-control text-xs font-semibold bg-forest text-paper hover:bg-forestMid"
              >
                Create Match
              </Link>
              <Link
                to="/replay"
                className="px-4 py-2 rounded-control text-xs font-medium bg-surface border border-hairline text-ink hover:border-forestMid"
              >
                Open Historical Replay
              </Link>
            </div>
          }
        />
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {matches.map((match) => (
            <div
              key={match.matchId}
              className="bg-surface border border-hairline rounded-panel p-5 shadow-editorial flex flex-col justify-between gap-4 hover:border-forestMid transition-colors"
            >
              <div className="space-y-3">
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <div className="flex items-center gap-2">
                      <span
                        className={`text-[11px] font-semibold px-2.5 py-0.5 rounded-full border ${
                          match.status === 'COMPLETED'
                            ? 'bg-oat text-inkMuted border-hairline'
                            : match.status === 'IN_PROGRESS'
                            ? 'bg-pitchSoft text-forest border-forest/20'
                            : 'bg-amberClaySoft text-amberClay border-amberClay/25'
                        }`}
                      >
                        {match.status}
                      </span>
                      <span className="text-[11px] font-mono text-inkMuted px-2 py-0.5 rounded bg-paper border border-hairline">
                        {match.source === 'CRICSHEET_REPLAY' ? 'REPLAY' : 'CUSTOM'}
                      </span>
                    </div>
                    <h2 className="font-editorial text-xl text-forest mt-2">
                      {match.teamA} vs {match.teamB}
                    </h2>
                    {match.venue && (
                      <p className="text-xs text-inkMuted mt-0.5">
                        {match.venue} {match.matchDate ? `· ${match.matchDate}` : ''}
                      </p>
                    )}
                  </div>
                  <span className="text-xs font-mono text-inkMuted tabular-nums">
                    {match.oversPerInnings} ov
                  </span>
                </div>

                <div className="grid grid-cols-2 gap-3 pt-3 border-t border-hairline text-xs">
                  <div>
                    <div className="text-inkMuted">1st Innings</div>
                    <div className="font-semibold text-ink mt-0.5 tabular-nums">
                      {match.innings1Score}
                    </div>
                  </div>
                  <div>
                    <div className="text-inkMuted">2nd Innings</div>
                    <div className="font-semibold text-ink mt-0.5 tabular-nums">
                      {match.innings2Score ??
                        (match.target ? `Target ${match.target}` : 'Not started')}
                    </div>
                  </div>
                </div>

                {match.resultSummary && (
                  <div className="flex items-center gap-2 text-xs font-semibold text-forest bg-pitchSoft/65 border border-forest/20 rounded-control px-3 py-2">
                    <Trophy className="h-3.5 w-3.5 text-amberClay shrink-0" aria-hidden="true" />
                    <span>{match.resultSummary}</span>
                  </div>
                )}
              </div>

              <div className="flex flex-wrap items-center gap-2 pt-3 border-t border-hairline">
                <Link
                  to={`/matches/${match.matchId}`}
                  className="px-3.5 py-1.5 rounded-control text-xs font-semibold bg-forest text-paper hover:bg-forestMid transition-colors"
                >
                  Match Details
                </Link>
                {match.source === 'CRICSHEET_REPLAY' && (
                  <>
                    <Link
                      to={`/replay/${match.matchId}`}
                      className="px-3.5 py-1.5 rounded-control text-xs font-medium bg-paper text-ink border border-hairline hover:border-forestMid"
                    >
                      Replay Controls
                    </Link>
                    <Link
                      to={`/replay/${match.matchId}/results`}
                      className="px-3.5 py-1.5 rounded-control text-xs font-medium bg-paper text-ink border border-hairline hover:border-forestMid"
                    >
                      Replay Results
                    </Link>
                  </>
                )}
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
