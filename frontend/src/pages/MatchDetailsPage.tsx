import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
import { RefreshCw, Trophy } from 'lucide-react';
import { cricketApi } from '../api/client';
import { DeliveryBadge } from '../components/DeliveryBadge';
import { IntelligencePanel } from '../components/IntelligencePanel';
import { KohliSpotlight } from '../components/KohliSpotlight';
import { ScorecardTable } from '../components/ScorecardTable';
import { SimilarMatchesPanel } from '../components/SimilarMatchesPanel';
import { ErrorState, LoadingSkeleton } from '../components/StateFeedback';
import type {
  DismissalType,
  ExtraType,
  HistoricalScenarioSearchResponse,
  MatchDetailResponse,
  MatchScoreResponse,
  TacticalIntelligenceReport,
} from '../types/cricket';

const DISMISSAL_OPTIONS: DismissalType[] = [
  'BOWLED',
  'CAUGHT',
  'LBW',
  'RUN_OUT',
  'STUMPED',
  'HIT_WICKET',
];

export function MatchDetailsPage() {
  const { matchId } = useParams<{ matchId: string }>();
  const [match, setMatch] = useState<MatchDetailResponse | null>(null);
  const [score, setScore] = useState<MatchScoreResponse | null>(null);
  const [intelligence, setIntelligence] = useState<TacticalIntelligenceReport | null>(null);
  const [similar, setSimilar] = useState<HistoricalScenarioSearchResponse | null>(null);
  const [activeTab, setActiveTab] = useState<'SCORECARD' | 'INTELLIGENCE' | 'SIMILAR'>('SCORECARD');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [batter, setBatter] = useState('');
  const [nonStriker, setNonStriker] = useState('');
  const [bowler, setBowler] = useState('');
  const [batterRuns, setBatterRuns] = useState(0);
  const [extras, setExtras] = useState(0);
  const [extraType, setExtraType] = useState<ExtraType>('NONE');
  const [wicket, setWicket] = useState(false);
  const [dismissalType, setDismissalType] = useState<DismissalType>('BOWLED');
  const [dismissedRole, setDismissedRole] = useState<'STRIKER' | 'NON_STRIKER'>('STRIKER');
  const [nextBatter, setNextBatter] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [submitFeedback, setSubmitFeedback] = useState<string | null>(null);
  const [submitError, setSubmitError] = useState<string | null>(null);

  const loadData = useCallback(async () => {
    if (!matchId) return;
    setLoading(true);
    setError(null);
    try {
      const [detailData, scoreData] = await Promise.all([
        cricketApi.getMatch(matchId),
        cricketApi.getScore(matchId),
      ]);
      setMatch(detailData);
      setScore(scoreData);
      if (scoreData.striker) setBatter(scoreData.striker);
      if (scoreData.nonStriker) setNonStriker(scoreData.nonStriker);
      if (scoreData.currentBowler) setBowler(scoreData.currentBowler);

      const [intelRes, simRes] = await Promise.allSettled([
        cricketApi.getLocalIntelligence(matchId),
        cricketApi.getLocalSimilarMatches(matchId),
      ]);
      if (intelRes.status === 'fulfilled') setIntelligence(intelRes.value);
      if (simRes.status === 'fulfilled') setSimilar(simRes.value);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load match details');
    } finally {
      setLoading(false);
    }
  }, [matchId]);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const handleExtraChange = (nextExtra: ExtraType) => {
    setExtraType(nextExtra);
    if (nextExtra === 'NONE') {
      setExtras(0);
    } else if (extras < 1) {
      setExtras(1);
    }
    if (nextExtra === 'WIDE' || nextExtra === 'BYE' || nextExtra === 'LEG_BYE') {
      setBatterRuns(0);
    }
  };

  const handleBallSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!matchId) return;
    setSubmitError(null);
    setSubmitFeedback(null);
    setSubmitting(true);

    try {
      const dismissedBatter = wicket
        ? dismissedRole === 'STRIKER'
          ? batter.trim()
          : nonStriker.trim()
        : null;

      const response = await cricketApi.submitBallEvent(matchId, {
        idempotencyKey: crypto.randomUUID(),
        batter: batter.trim(),
        nonStriker: nonStriker.trim(),
        bowler: bowler.trim(),
        batterRuns,
        extras,
        extraType,
        wicket,
        dismissalType: wicket ? dismissalType : null,
        dismissedBatter,
        nextBatter: wicket && nextBatter.trim() ? nextBatter.trim() : null,
      });

      setScore(response.score);
      const refreshedDetail = await cricketApi.getMatch(matchId);
      setMatch(refreshedDetail);
      if (response.score.striker) setBatter(response.score.striker);
      else setBatter('');
      if (response.score.nonStriker) setNonStriker(response.score.nonStriker);
      else setNonStriker('');
      if (response.score.currentBowler) setBowler(response.score.currentBowler);
      setWicket(false);
      setNextBatter('');
      setBatterRuns(0);
      setExtraType('NONE');
      setExtras(0);
      setSubmitFeedback(
        response.duplicate ? 'Duplicate delivery ignored (idempotent).' : 'Delivery recorded.'
      );
      void loadData();
    } catch (err) {
      setSubmitError(err instanceof Error ? err.message : 'Failed to submit delivery');
    } finally {
      setSubmitting(false);
    }
  };

  if (loading) {
    return <LoadingSkeleton rows={2} message="Loading match details..." />;
  }

  if (error || !match || !score) {
    return (
      <ErrorState
        title="Unable to load match"
        message={error ?? 'Match data missing'}
        onRetry={() => void loadData()}
        action={
          <Link
            to="/simulation"
            className="px-3.5 py-2 rounded-control text-xs font-medium bg-surface border border-hairline text-ink"
          >
            Back to Match Lab
          </Link>
        }
      />
    );
  }

  const kohli = [...score.innings1.batters, ...score.innings2.batters].find((b) =>
    b.name.toLowerCase().includes('kohli')
  );

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-end sm:justify-between gap-4">
        <div>
          <div className="flex items-center gap-2 text-xs text-inkMuted">
            <span>{match.oversPerInnings}-Over Match</span>
            {match.venue && <span>· {match.venue}</span>}
            {match.matchDate && <span>· {match.matchDate}</span>}
          </div>
          <h1 className="font-editorial text-3xl sm:text-4xl text-forest mt-1">
            {match.teamA} vs {match.teamB}
          </h1>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => void loadData()}
            className="inline-flex items-center gap-2 px-3.5 py-2 rounded-control text-xs font-medium bg-surface border border-hairline text-ink hover:border-forestMid"
          >
            <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
            <span>Refresh</span>
          </button>
          {match.source === 'CRICSHEET_REPLAY' && (
            <Link
              to={`/replay/${match.matchId}`}
              className="px-3.5 py-2 rounded-control text-xs font-semibold bg-forest text-paper hover:bg-forestMid"
            >
              Open Replay Console
            </Link>
          )}
        </div>
      </div>

      {/* Live Score Banner */}
      <div className="bg-surface border border-hairline rounded-panel p-6 shadow-editorial space-y-4">
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
          <div>
            <div className="text-xs font-semibold text-forestMid">
              Innings {score.currentInningsNumber} · {score.battingTeam} Batting
            </div>
            <div className="flex items-baseline gap-3 mt-1 tabular-nums">
              <span
                className="font-editorial text-4xl sm:text-5xl text-forest"
                data-testid="current-score"
              >
                {score.runs}/{score.wickets}
              </span>
              <span className="text-lg font-medium text-ink" data-testid="current-overs">
                {score.overs} overs
              </span>
              <span className="text-xs text-inkMuted">({score.legalBalls} legal balls)</span>
            </div>
          </div>

          <div className="flex flex-wrap gap-3">
            {score.target !== null && (
              <div className="bg-paper border border-hairline rounded-card px-4 py-3 tabular-nums">
                <div className="text-[11px] text-inkMuted">Target</div>
                <div className="text-lg font-bold text-amberClay" data-testid="target-score">
                  {score.target}
                </div>
                {score.status !== 'COMPLETED' && score.requiredRuns !== null && (
                  <div className="text-[11px] text-inkMuted">
                    Need {score.requiredRuns} off {score.ballsRemaining} balls
                  </div>
                )}
              </div>
            )}
            <div className="bg-paper border border-hairline rounded-card px-4 py-3">
              <div className="text-[11px] text-inkMuted">Status</div>
              <div className="text-sm font-semibold text-ink mt-0.5">{score.status}</div>
            </div>
          </div>
        </div>

        {score.resultSummary && (
          <div
            className="flex items-center gap-2 bg-pitchSoft border border-forest/20 text-forest rounded-control px-4 py-3 text-sm font-semibold"
            data-testid="match-result"
          >
            <Trophy className="h-4 w-4 text-amberClay shrink-0" aria-hidden="true" />
            <span>{score.resultSummary}</span>
          </div>
        )}

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 pt-3 border-t border-hairline text-xs">
          <div className="bg-paper border border-hairline rounded-control px-3.5 py-2.5">
            <span className="text-inkMuted">Striker: </span>
            <span className="font-semibold text-ink">{score.striker ?? '—'}</span>
          </div>
          <div className="bg-paper border border-hairline rounded-control px-3.5 py-2.5">
            <span className="text-inkMuted">Non-Striker: </span>
            <span className="font-semibold text-ink">{score.nonStriker ?? '—'}</span>
          </div>
          <div className="bg-paper border border-hairline rounded-control px-3.5 py-2.5">
            <span className="text-inkMuted">Bowler: </span>
            <span className="font-semibold text-ink">{score.currentBowler ?? '—'}</span>
          </div>
        </div>

        <div className="pt-2">
          <div className="text-xs font-medium text-inkMuted mb-2">Recent Deliveries</div>
          {score.recentDeliveries.length === 0 ? (
            <p className="text-xs text-inkMuted">No deliveries bowled yet.</p>
          ) : (
            <div className="flex flex-wrap gap-2">
              {score.recentDeliveries.map((del) => (
                <DeliveryBadge key={del.eventId} event={del} />
              ))}
            </div>
          )}
        </div>
      </div>

      {kohli && (
        <KohliSpotlight
          batter={{
            name: kohli.name,
            dismissalText: kohli.out ? kohli.dismissalType ?? 'Out' : 'Not out',
            runs: kohli.runs,
            balls: kohli.ballsFaced,
            fours: kohli.fours,
            sixes: kohli.sixes,
            strikeRate:
              kohli.ballsFaced > 0 ? Math.round((kohli.runs * 1000) / kohli.ballsFaced) / 10 : 0,
            out: kohli.out,
          }}
          matchContext={`${match.teamA} vs ${match.teamB}${match.venue ? ` · ${match.venue}` : ''}`}
        />
      )}

      {/* Live Scoring Input Panel */}
      {score.status !== 'COMPLETED' && match.source !== 'CRICSHEET_REPLAY' && (
        <form
          onSubmit={(e) => void handleBallSubmit(e)}
          className="bg-surface border border-hairline rounded-panel p-6 shadow-editorial space-y-4"
        >
          <div className="flex items-center justify-between">
            <h2 className="font-editorial text-lg text-forest">Record Delivery</h2>
            <span className="text-xs text-inkMuted">Innings {score.currentInningsNumber}</span>
          </div>

          {submitError && (
            <div className="bg-cricketRedSoft/65 border border-cricketRed/35 rounded-control px-3.5 py-2 text-xs text-ink">
              {submitError}
            </div>
          )}
          {submitFeedback && (
            <div className="bg-pitchSoft border border-forest/25 rounded-control px-3.5 py-2 text-xs text-forest font-medium">
              {submitFeedback}
            </div>
          )}

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div>
              <label className="block text-xs font-medium text-inkMuted mb-1">Striker</label>
              <input
                type="text"
                required
                value={batter}
                onChange={(e) => setBatter(e.target.value)}
                placeholder="Batter on strike"
                className="w-full px-3 py-2 rounded-control bg-paper border border-hairline text-sm text-ink"
              />
            </div>
            <div>
              <label className="block text-xs font-medium text-inkMuted mb-1">Non-Striker</label>
              <input
                type="text"
                required
                value={nonStriker}
                onChange={(e) => setNonStriker(e.target.value)}
                placeholder="Non-striker"
                className="w-full px-3 py-2 rounded-control bg-paper border border-hairline text-sm text-ink"
              />
            </div>
            <div>
              <label className="block text-xs font-medium text-inkMuted mb-1">Bowler</label>
              <input
                type="text"
                required
                value={bowler}
                onChange={(e) => setBowler(e.target.value)}
                placeholder="Current bowler"
                className="w-full px-3 py-2 rounded-control bg-paper border border-hairline text-sm text-ink"
              />
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div>
              <label className="block text-xs font-medium text-inkMuted mb-1">Extra Type</label>
              <select
                value={extraType}
                onChange={(e) => handleExtraChange(e.target.value as ExtraType)}
                className="w-full px-3 py-2 rounded-control bg-paper border border-hairline text-sm text-ink"
              >
                <option value="NONE">Legal (None)</option>
                <option value="WIDE">Wide</option>
                <option value="NO_BALL">No-Ball</option>
                <option value="BYE">Bye</option>
                <option value="LEG_BYE">Leg-Bye</option>
              </select>
            </div>
            <div>
              <label className="block text-xs font-medium text-inkMuted mb-1">
                Batter Runs (0–6)
              </label>
              <input
                type="number"
                min={0}
                max={6}
                disabled={extraType === 'WIDE' || extraType === 'BYE' || extraType === 'LEG_BYE'}
                value={batterRuns}
                onChange={(e) => setBatterRuns(Number(e.target.value))}
                className="w-full px-3 py-2 rounded-control bg-paper border border-hairline text-sm text-ink tabular-nums disabled:opacity-45"
              />
            </div>
            <div>
              <label className="block text-xs font-medium text-inkMuted mb-1">Extras</label>
              <input
                type="number"
                min={extraType === 'NONE' ? 0 : 1}
                disabled={extraType === 'NONE'}
                value={extras}
                onChange={(e) => setExtras(Number(e.target.value))}
                className="w-full px-3 py-2 rounded-control bg-paper border border-hairline text-sm text-ink tabular-nums disabled:opacity-45"
              />
            </div>
          </div>

          <div className="space-y-3 pt-1">
            <label className="inline-flex items-center gap-2 text-xs font-medium text-ink cursor-pointer">
              <input
                type="checkbox"
                checked={wicket}
                onChange={(e) => setWicket(e.target.checked)}
                className="rounded border-hairline text-forest focus:ring-forest"
              />
              <span>Wicket fell on this delivery</span>
            </label>

            {wicket && (
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 p-3.5 rounded-card bg-paper border border-hairline">
                <div>
                  <label className="block text-xs font-medium text-inkMuted mb-1">
                    Dismissal Type
                  </label>
                  <select
                    value={dismissalType}
                    onChange={(e) => setDismissalType(e.target.value as DismissalType)}
                    className="w-full px-3 py-2 rounded-control bg-surface border border-hairline text-sm text-ink"
                  >
                    {DISMISSAL_OPTIONS.map((opt) => (
                      <option key={opt} value={opt}>
                        {opt}
                      </option>
                    ))}
                  </select>
                </div>
                <div>
                  <label className="block text-xs font-medium text-inkMuted mb-1">
                    Dismissed Batter
                  </label>
                  <select
                    value={dismissedRole}
                    onChange={(e) => setDismissedRole(e.target.value as 'STRIKER' | 'NON_STRIKER')}
                    className="w-full px-3 py-2 rounded-control bg-surface border border-hairline text-sm text-ink"
                  >
                    <option value="STRIKER">Striker ({batter || 'Batter'})</option>
                    <option value="NON_STRIKER">Non-Striker ({nonStriker || 'Non-Striker'})</option>
                  </select>
                </div>
                <div>
                  <label className="block text-xs font-medium text-inkMuted mb-1">
                    Next Batter (optional)
                  </label>
                  <input
                    type="text"
                    value={nextBatter}
                    onChange={(e) => setNextBatter(e.target.value)}
                    placeholder="Incoming batter"
                    className="w-full px-3 py-2 rounded-control bg-surface border border-hairline text-sm text-ink"
                  />
                </div>
              </div>
            )}
          </div>

          <div className="flex justify-end">
            <button
              type="submit"
              disabled={submitting}
              className="px-5 py-2.5 rounded-control text-sm font-semibold bg-forest text-paper hover:bg-forestMid disabled:opacity-50 transition-colors"
            >
              {submitting ? 'Submitting...' : 'Submit Delivery'}
            </button>
          </div>
        </form>
      )}

      <div className="flex flex-wrap gap-2 border-b border-hairline pb-3">
        {(
          [
            { key: 'SCORECARD', label: 'Scorecard' },
            { key: 'INTELLIGENCE', label: 'CrickBro Intelligence' },
            { key: 'SIMILAR', label: 'Historical Similar Matches' },
          ] as const
        ).map((tab) => (
          <button
            key={tab.key}
            type="button"
            onClick={() => setActiveTab(tab.key)}
            className={`px-4 py-2 rounded-control text-xs font-semibold border transition-colors ${
              activeTab === tab.key
                ? 'bg-forest text-paper border-forest'
                : 'bg-surface text-inkMuted border-hairline hover:text-ink'
            }`}
          >
            {tab.label}
          </button>
        ))}
      </div>

      {activeTab === 'SCORECARD' && (
        <div className="space-y-4">
          <ScorecardTable innings={score.innings1} />
          {(score.currentInningsNumber === 2 ||
            score.innings2.legalBalls > 0 ||
            score.innings2.totalRuns > 0) && <ScorecardTable innings={score.innings2} />}
        </div>
      )}

      {activeTab === 'INTELLIGENCE' &&
        (intelligence ? (
          <IntelligencePanel report={intelligence} />
        ) : (
          <div className="bg-surface border border-hairline rounded-panel p-6 text-xs text-inkMuted">
            Intelligence analysis unavailable for this match.
          </div>
        ))}

      {activeTab === 'SIMILAR' &&
        (similar ? (
          <SimilarMatchesPanel data={similar} />
        ) : (
          <div className="bg-surface border border-hairline rounded-panel p-6 text-xs text-inkMuted">
            Historical scenario comparison unavailable.
          </div>
        ))}
    </div>
  );
}
