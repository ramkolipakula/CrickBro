import { useEffect, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { Compass, History } from 'lucide-react';
import { cricketApi } from '../api/client';
import { SimilarMatchesPanel } from '../components/SimilarMatchesPanel';
import { ErrorState } from '../components/StateFeedback';
import type {
  HistoricalScenarioSearchResponse,
  MatchFormat,
  MatchSummaryResponse,
} from '../types/cricket';

export function HistoricalScenariosPage() {
  const [format, setFormat] = useState<MatchFormat>('T20');
  const [inningsNumber, setInningsNumber] = useState(2);
  const [oversRemaining, setOversRemaining] = useState(3);
  const [score, setScore] = useState(160);
  const [target, setTarget] = useState(190);
  const [wicketsRemaining, setWicketsRemaining] = useState(5);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [results, setResults] = useState<HistoricalScenarioSearchResponse | null>(null);
  const [archivedMatches, setArchivedMatches] = useState<MatchSummaryResponse[]>([]);

  useEffect(() => {
    let active = true;
    cricketApi
      .listMatches()
      .then((list) => {
        if (active) setArchivedMatches(list);
      })
      .catch(() => {
        // Non-blocking archive list
      });
    return () => {
      active = false;
    };
  }, []);

  const handleSearch = async (e: FormEvent) => {
    e.preventDefault();
    setLoading(true);
    setError(null);
    try {
      const reqRuns = inningsNumber === 2 ? Math.max(0, target - score) : null;
      const rrr =
        reqRuns !== null && oversRemaining > 0
          ? Math.round((reqRuns / oversRemaining) * 100) / 100
          : null;
      const data = await cricketApi.searchHistoricalScenarios({
        format,
        inningsNumber,
        oversRemaining,
        score,
        target: inningsNumber === 2 ? target : null,
        wicketsRemaining,
        requiredRunRate: rrr,
        limit: 5,
      });
      setResults(data);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Scenario search failed');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="space-y-8">
      <div className="flex flex-col md:flex-row md:items-end justify-between gap-4 border-b border-hairline pb-6">
        <div className="space-y-1.5">
          <div className="inline-flex items-center gap-1.5 text-xs font-semibold text-amberClay">
            <Compass className="h-4 w-4" aria-hidden="true" />
            <span>Historical Matches</span>
          </div>
          <h1 className="font-editorial text-3xl sm:text-4xl text-forest">
            Historical Scenario Search
          </h1>
          <p className="text-sm text-inkMuted max-w-2xl">
            Compare any live chase or innings juncture against archived Cricsheet matches stored in PostgreSQL.
          </p>
        </div>

        <Link
          to="/replay"
          className="inline-flex items-center gap-2 px-4 py-2 rounded-control text-xs font-semibold bg-surface border border-hairline text-ink hover:border-forestMid shrink-0"
        >
          <History className="h-3.5 w-3.5 text-forestMid" aria-hidden="true" />
          <span>Import Cricsheet Match</span>
        </Link>
      </div>

      <form
        onSubmit={(e) => void handleSearch(e)}
        className="bg-surface border border-hairline rounded-panel p-5 shadow-editorial grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-7 gap-3 items-end"
      >
        <div>
          <label htmlFor="sc-format" className="block text-xs font-medium text-inkMuted mb-1.5">
            Format
          </label>
          <select
            id="sc-format"
            value={format}
            onChange={(e) => setFormat(e.target.value as MatchFormat)}
            className="w-full px-3 py-2 rounded-control bg-paper border border-hairline text-xs text-ink"
          >
            <option value="T20">T20</option>
            <option value="ODI">ODI</option>
          </select>
        </div>
        <div>
          <label htmlFor="sc-innings" className="block text-xs font-medium text-inkMuted mb-1.5">
            Innings
          </label>
          <select
            id="sc-innings"
            value={inningsNumber}
            onChange={(e) => setInningsNumber(Number(e.target.value))}
            className="w-full px-3 py-2 rounded-control bg-paper border border-hairline text-xs text-ink"
          >
            <option value={1}>1st Innings</option>
            <option value={2}>2nd Innings</option>
          </select>
        </div>
        <div>
          <label htmlFor="sc-overs" className="block text-xs font-medium text-inkMuted mb-1.5">
            Overs Remaining
          </label>
          <input
            id="sc-overs"
            type="number"
            step="0.5"
            min={0}
            max={50}
            value={oversRemaining}
            onChange={(e) => setOversRemaining(Number(e.target.value))}
            className="w-full px-3 py-2 rounded-control bg-paper border border-hairline text-xs text-ink tabular-nums"
          />
        </div>
        <div>
          <label htmlFor="sc-score" className="block text-xs font-medium text-inkMuted mb-1.5">
            Current Score
          </label>
          <input
            id="sc-score"
            type="number"
            min={0}
            value={score}
            onChange={(e) => setScore(Number(e.target.value))}
            className="w-full px-3 py-2 rounded-control bg-paper border border-hairline text-xs text-ink tabular-nums"
          />
        </div>
        <div>
          <label htmlFor="sc-target" className="block text-xs font-medium text-inkMuted mb-1.5">
            Target (Inn 2)
          </label>
          <input
            id="sc-target"
            type="number"
            min={1}
            disabled={inningsNumber !== 2}
            value={target}
            onChange={(e) => setTarget(Number(e.target.value))}
            className="w-full px-3 py-2 rounded-control bg-paper border border-hairline text-xs text-ink tabular-nums disabled:opacity-45"
          />
        </div>
        <div>
          <label htmlFor="sc-wkts" className="block text-xs font-medium text-inkMuted mb-1.5">
            Wickets Left
          </label>
          <input
            id="sc-wkts"
            type="number"
            min={0}
            max={10}
            value={wicketsRemaining}
            onChange={(e) => setWicketsRemaining(Number(e.target.value))}
            className="w-full px-3 py-2 rounded-control bg-paper border border-hairline text-xs text-ink tabular-nums"
          />
        </div>
        <button
          type="submit"
          disabled={loading}
          className="px-4 py-2.5 rounded-control text-xs font-semibold bg-forest text-paper hover:bg-forestMid disabled:opacity-50 transition-colors"
        >
          {loading ? 'Searching...' : 'Search Archive'}
        </button>
      </form>

      {error && <ErrorState title="Scenario search error" message={error} />}

      {results && <SimilarMatchesPanel data={results} />}

      {archivedMatches.length > 0 && (
        <section className="space-y-4 pt-4 border-t border-hairline">
          <div className="flex items-center justify-between">
            <h2 className="font-editorial text-2xl text-forest">
              Matches in Local Archive ({archivedMatches.length})
            </h2>
            <Link to="/replay" className="text-xs font-semibold text-forestMid hover:text-forest">
              Open Replay Console
            </Link>
          </div>
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
            {archivedMatches.map((m) => (
              <Link
                key={m.matchId}
                to={`/matches/${m.matchId}`}
                className="bg-surface border border-hairline rounded-card p-4 hover:border-forestMid hover:shadow-cardHover transition-[border-color,box-shadow] space-y-2"
              >
                <div className="flex items-center justify-between text-[11px] font-mono text-inkMuted">
                  <span>{m.source === 'CRICSHEET_REPLAY' ? 'Cricsheet' : 'Custom'}</span>
                  <span>{m.oversPerInnings} ov</span>
                </div>
                <div className="font-semibold text-sm text-ink">
                  {m.teamA} vs {m.teamB}
                </div>
                <div className="text-xs text-inkMuted tabular-nums">
                  {m.innings1Score}
                  {m.innings2Score ? ` · ${m.innings2Score}` : ''}
                </div>
                {m.resultSummary && (
                  <div className="text-xs font-medium text-forest">{m.resultSummary}</div>
                )}
              </Link>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}
