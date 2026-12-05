import { useCallback, useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { Trophy } from 'lucide-react';
import { cricketApi } from '../api/client';
import { DeliveryBadge } from '../components/DeliveryBadge';
import { ScorecardTable } from '../components/ScorecardTable';
import { EmptyState, ErrorState, LoadingSkeleton } from '../components/StateFeedback';
import type { BallEventDto, MatchDetailResponse, MatchSummaryResponse } from '../types/cricket';

export function ReplayResultsPage() {
  const { matchId: routeMatchId } = useParams<{ matchId?: string }>();
  const navigate = useNavigate();

  const [replayMatches, setReplayMatches] = useState<MatchSummaryResponse[]>([]);
  const [selectedMatchId, setSelectedMatchId] = useState<string>(routeMatchId ?? '');
  const [detail, setDetail] = useState<MatchDetailResponse | null>(null);
  const [events, setEvents] = useState<BallEventDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const loadList = useCallback(async () => {
    try {
      const all = await cricketApi.listMatches();
      const replays = all.filter((m) => m.source === 'CRICSHEET_REPLAY');
      setReplayMatches(replays);
      if (!routeMatchId && replays.length > 0) {
        setSelectedMatchId((prev) => prev || replays[0].matchId);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load replay matches');
    }
  }, [routeMatchId]);

  useEffect(() => {
    void loadList().finally(() => {
      if (!routeMatchId) setLoading(false);
    });
  }, [loadList, routeMatchId]);

  useEffect(() => {
    if (routeMatchId) {
      setSelectedMatchId(routeMatchId);
    }
  }, [routeMatchId]);

  useEffect(() => {
    if (!selectedMatchId) {
      setDetail(null);
      setEvents([]);
      return;
    }
    setLoading(true);
    setError(null);
    Promise.all([cricketApi.getMatch(selectedMatchId), cricketApi.getEvents(selectedMatchId)])
      .then(([matchData, eventData]) => {
        setDetail(matchData);
        setEvents(eventData);
      })
      .catch((err) => {
        setError(err instanceof Error ? err.message : 'Failed to load replay results');
      })
      .finally(() => setLoading(false));
  }, [selectedMatchId]);

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-end sm:justify-between gap-4 border-b border-hairline pb-6">
        <div>
          <div className="text-xs font-semibold text-forestMid">Archive Scorecard</div>
          <h1 className="font-editorial text-3xl sm:text-4xl text-forest mt-1">Replay Results</h1>
          <p className="text-sm text-inkMuted mt-1">
            Reconstructed innings scorecards and persisted ball-by-ball event audit log.
          </p>
        </div>

        <select
          aria-label="Select replayed match"
          value={selectedMatchId}
          onChange={(e) => {
            const next = e.target.value;
            setSelectedMatchId(next);
            if (next) navigate(`/replay/${next}/results`);
          }}
          className="px-3.5 py-2 rounded-control bg-surface border border-hairline text-sm text-ink"
        >
          <option value="">-- Select replayed match --</option>
          {replayMatches.map((m) => (
            <option key={m.matchId} value={m.matchId}>
              {m.teamA} vs {m.teamB} ({m.status})
            </option>
          ))}
        </select>
      </div>

      {loading ? (
        <LoadingSkeleton rows={2} message="Loading replay results..." />
      ) : error ? (
        <ErrorState title="Unable to load replay results" message={error} />
      ) : !detail ? (
        <EmptyState
          title="No historical replays available yet"
          description="Import a Cricsheet JSON match in Historical Replay to generate a reconstructed scorecard."
          action={
            <Link
              to="/replay"
              className="inline-block px-4 py-2 rounded-control text-xs font-semibold bg-forest text-paper hover:bg-forestMid"
            >
              Go to Historical Replay
            </Link>
          }
        />
      ) : (
        <div className="space-y-6">
          <div className="bg-surface border border-hairline rounded-panel p-6 shadow-editorial flex flex-col sm:flex-row sm:items-center justify-between gap-4">
            <div>
              <div className="text-xs text-inkMuted">
                {detail.externalMatchId ?? 'Cricsheet Import'}
                {detail.venue ? ` · ${detail.venue}` : ''}
                {detail.matchDate ? ` · ${detail.matchDate}` : ''}
              </div>
              <h2 className="font-editorial text-2xl text-forest mt-1">
                {detail.teamA} vs {detail.teamB}
              </h2>
            </div>

            {detail.resultSummary ? (
              <div className="inline-flex items-center gap-2 px-4 py-2 rounded-control bg-pitchSoft border border-forest/20 text-sm font-semibold text-forest">
                <Trophy className="h-4 w-4 text-amberClay" aria-hidden="true" />
                <span>{detail.resultSummary}</span>
              </div>
            ) : (
              <Link
                to={`/replay/${detail.matchId}`}
                className="px-3.5 py-2 rounded-control text-xs font-semibold bg-forest text-paper hover:bg-forestMid"
              >
                Continue Replay ({detail.status})
              </Link>
            )}
          </div>

          <ScorecardTable innings={detail.innings1} />
          <ScorecardTable innings={detail.innings2} />

          <div className="bg-surface border border-hairline rounded-panel p-6 shadow-editorial space-y-3">
            <div className="flex items-center justify-between">
              <h3 className="font-editorial text-lg text-forest">Persisted Ball Event Log</h3>
              <span className="text-xs font-mono text-inkMuted tabular-nums">
                {events.length} events
              </span>
            </div>
            {events.length === 0 ? (
              <p className="text-xs text-inkMuted">No events replayed yet for this match.</p>
            ) : (
              <div className="flex flex-wrap gap-2">
                {events.map((ev) => (
                  <DeliveryBadge key={ev.eventId} event={ev} />
                ))}
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
