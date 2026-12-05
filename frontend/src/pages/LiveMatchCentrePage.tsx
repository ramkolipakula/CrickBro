import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ArrowLeft, Pause, Play, Radio, RefreshCw } from 'lucide-react';
import { cricketApi } from '../api/client';
import { AnalystCharacter } from '../components/AnalystCharacter';
import { BeginnerTooltip } from '../components/BeginnerTooltip';
import { IntelligencePanel } from '../components/IntelligencePanel';
import { KohliSpotlight } from '../components/KohliSpotlight';
import { LiquidVessel } from '../components/LiquidVessel';
import { SimilarMatchesPanel } from '../components/SimilarMatchesPanel';
import { ErrorState, LoadingSkeleton } from '../components/StateFeedback';
import type {
  HistoricalScenarioSearchResponse,
  NormalizedBatterLine,
  NormalizedMatchCentre,
  TacticalIntelligenceReport,
} from '../types/cricket';

type TabKey = 'OVERVIEW' | 'SCORECARD' | 'BALL_BY_BALL' | 'INTELLIGENCE' | 'SIMILAR';

function buildPlainLanguageSummary(centre: NormalizedMatchCentre): string {
  const { summary } = centre;
  if (summary.matchEnded) {
    return summary.statusText;
  }
  if (
    centre.target !== null &&
    centre.runsRequired !== null &&
    centre.ballsRemaining !== null &&
    centre.wicketsRemaining !== null
  ) {
    return `${centre.battingTeam} need ${centre.runsRequired} runs from ${centre.ballsRemaining} balls with ${centre.wicketsRemaining} wicket${
      centre.wicketsRemaining === 1 ? '' : 's'
    } remaining.`;
  }
  return `${centre.battingTeam} are ${centre.runs}/${centre.wickets} after ${centre.overs} overs. ${summary.statusText}`;
}

function findKohliLine(centre: NormalizedMatchCentre): NormalizedBatterLine | null {
  const matchesName = (name: string) => {
    const lower = name.toLowerCase();
    return lower.includes('kohli');
  };
  const active = centre.currentBatters.find((b) => matchesName(b.name));
  if (active) return active;
  for (const inn of centre.innings) {
    const found = inn.batting.find((b) => matchesName(b.name));
    if (found) return found;
  }
  return null;
}

export function LiveMatchCentrePage() {
  const { matchId } = useParams<{ matchId: string }>();
  const [activeTab, setActiveTab] = useState<TabKey>('OVERVIEW');
  const [centre, setCentre] = useState<NormalizedMatchCentre | null>(null);
  const [intelligence, setIntelligence] = useState<TacticalIntelligenceReport | null>(null);
  const [similar, setSimilar] = useState<HistoricalScenarioSearchResponse | null>(null);
  const [autoRefresh, setAutoRefresh] = useState(true);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const loadAll = useCallback(
    async (forceRefresh = false) => {
      if (!matchId) return;
      if (!centre) setLoading(true);
      setError(null);
      try {
        const centreData = await cricketApi.getLiveMatchCentre(matchId, forceRefresh);
        setCentre(centreData);

        const [intelResult, similarResult] = await Promise.allSettled([
          cricketApi.getLiveIntelligence(matchId),
          cricketApi.getLiveSimilarMatches(matchId),
        ]);
        if (intelResult.status === 'fulfilled') setIntelligence(intelResult.value);
        if (similarResult.status === 'fulfilled') setSimilar(similarResult.value);
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Failed to load live match centre');
      } finally {
        setLoading(false);
      }
    },
    [matchId, centre]
  );

  useEffect(() => {
    void loadAll(false);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [matchId]);

  useEffect(() => {
    if (!autoRefresh || !centre || centre.summary.matchEnded) {
      return;
    }
    const timer = window.setInterval(() => {
      void loadAll(true);
    }, 20000);
    return () => window.clearInterval(timer);
  }, [autoRefresh, centre, loadAll]);

  if (loading) {
    return <LoadingSkeleton rows={3} message="Loading Live Match Centre..." />;
  }

  if (error || !centre) {
    return (
      <ErrorState
        title="Unable to load Match Centre"
        message={error ?? 'Match unavailable'}
        onRetry={() => void loadAll(true)}
        action={
          <Link
            to="/matches"
            className="px-3.5 py-2 rounded-control text-xs font-medium bg-surface border border-hairline text-ink"
          >
            Back to Matches
          </Link>
        }
      />
    );
  }

  const { summary } = centre;
  const plainSummary = buildPlainLanguageSummary(centre);
  const kohliLine = findKohliLine(centre);

  return (
    <div className="space-y-6">
      {/* Breadcrumb & Actions */}
      <div className="flex flex-col md:flex-row md:items-end justify-between gap-4">
        <div className="space-y-2">
          <Link
            to="/matches"
            className="inline-flex items-center gap-1.5 text-xs font-medium text-inkMuted hover:text-forest"
          >
            <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" />
            <span>All Matches</span>
          </Link>
          <div className="flex flex-wrap items-center gap-2 text-xs">
            {!summary.matchEnded && (
              <span className="inline-flex items-center gap-1 font-semibold px-2.5 py-0.5 rounded-full bg-cricketRedSoft text-cricketRed border border-cricketRed/25">
                <Radio className="h-3 w-3" aria-hidden="true" />
                <span>LIVE</span>
              </span>
            )}
            <span className="font-mono font-medium px-2 py-0.5 rounded bg-surface border border-hairline text-ink">
              {summary.format}
            </span>
            <span className="text-inkMuted">{summary.seriesName}</span>
            {summary.venue && <span className="text-inkMuted">· {summary.venue}</span>}
          </div>
          <h1 className="font-editorial text-3xl sm:text-4xl text-forest">{summary.name}</h1>
        </div>

        <div className="flex items-center gap-2 shrink-0">
          {!summary.matchEnded && (
            <button
              type="button"
              onClick={() => setAutoRefresh((v) => !v)}
              className="inline-flex items-center gap-1.5 px-3 py-2 rounded-control text-xs font-medium bg-surface border border-hairline text-ink hover:border-forestMid"
            >
              {autoRefresh ? (
                <Pause className="h-3.5 w-3.5 text-amberClay" aria-hidden="true" />
              ) : (
                <Play className="h-3.5 w-3.5 text-forestMid" aria-hidden="true" />
              )}
              <span>{autoRefresh ? 'Auto-Poll On' : 'Auto-Poll Paused'}</span>
            </button>
          )}
          <button
            type="button"
            onClick={() => void loadAll(true)}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-control text-xs font-semibold bg-forest text-paper hover:bg-forestMid transition-colors"
          >
            <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
            <span>Refresh</span>
          </button>
        </div>
      </div>

      {/* Plain-Language Match Summary */}
      <div className="bg-pitchSoft/70 border border-forest/20 rounded-panel px-5 py-4 flex items-center gap-4">
        <AnalystCharacter variant="insight" className="hidden sm:inline-flex shrink-0" />
        <div>
          <div className="text-xs font-semibold text-forest">Match Situation in Plain Language</div>
          <p className="text-sm sm:text-base font-medium text-ink mt-0.5">{plainSummary}</p>
        </div>
      </div>

      {centre.providerNotice && (
        <div className="bg-amberClaySoft/70 border border-amberClay/35 rounded-card px-4 py-2.5 text-xs text-ink">
          {centre.providerNotice}
        </div>
      )}

      {/* Scoreboard Hero */}
      <section className="bg-surface border border-hairline rounded-panel p-6 shadow-editorial space-y-5">
        <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-6">
          <div>
            <div className="text-xs font-semibold text-forestMid">
              Innings {centre.currentInningsNumber ?? 1} · {centre.battingTeam} Batting
            </div>
            <div className="flex flex-wrap items-baseline gap-3 mt-1 tabular-nums">
              <span
                className="font-editorial text-4xl sm:text-5xl text-forest"
                data-testid="live-centre-score"
              >
                {centre.runs}/{centre.wickets}
              </span>
              <span className="text-lg font-medium text-ink">{centre.overs} overs</span>
              {centre.currentRunRate !== null && (
                <span className="inline-flex items-center gap-1 text-xs text-inkMuted">
                  <span>CRR {centre.currentRunRate}</span>
                  <BeginnerTooltip term="Current Run Rate" />
                </span>
              )}
            </div>
            <div className="text-xs font-medium text-forestMid mt-1.5">{summary.statusText}</div>
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 tabular-nums">
            <div className="bg-paper border border-hairline rounded-card px-4 py-3">
              <div className="text-[11px] text-inkMuted">Target</div>
              <div className="text-lg font-bold text-amberClay mt-0.5">{centre.target ?? '—'}</div>
            </div>
            <div className="bg-paper border border-hairline rounded-card px-4 py-3">
              <div className="text-[11px] text-inkMuted">Runs Required</div>
              <div className="text-lg font-bold text-ink mt-0.5">{centre.runsRequired ?? '—'}</div>
            </div>
            <div className="bg-paper border border-hairline rounded-card px-4 py-3">
              <div className="flex items-center gap-1 text-[11px] text-inkMuted">
                <span>Balls / RRR</span>
                <BeginnerTooltip term="Required Run Rate" />
              </div>
              <div className="text-lg font-bold text-ink mt-0.5">
                {centre.ballsRemaining ?? '—'}
                {centre.requiredRunRate !== null ? ` (${centre.requiredRunRate})` : ''}
              </div>
            </div>
            <div className="bg-paper border border-hairline rounded-card px-4 py-3">
              <div className="flex items-center gap-1 text-[11px] text-inkMuted">
                <span>Wickets Left</span>
                <BeginnerTooltip term="Wickets Remaining" />
              </div>
              <div className="text-lg font-bold text-forest mt-0.5">
                {centre.wicketsRemaining ?? '—'}
              </div>
            </div>
          </div>
        </div>

        {/* Crease summary */}
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4 pt-4 border-t border-hairline text-xs">
          <div className="bg-paper border border-hairline rounded-card p-4 space-y-2">
            <div className="text-inkMuted font-semibold">Current Batters</div>
            {centre.currentBatters.length === 0 ? (
              <div className="text-inkMuted">No active batter lines returned.</div>
            ) : (
              centre.currentBatters.map((b) => (
                <div key={b.name} className="flex justify-between tabular-nums">
                  <span className="font-semibold text-ink">{b.name}</span>
                  <span className="text-inkMuted">
                    <strong className="text-ink">{b.runs}</strong> ({b.balls}) · SR {b.strikeRate}
                  </span>
                </div>
              ))
            )}
          </div>
          <div className="bg-paper border border-hairline rounded-card p-4 space-y-2">
            <div className="text-inkMuted font-semibold">Current Bowler</div>
            {centre.currentBowler ? (
              <div className="flex justify-between tabular-nums">
                <span className="font-semibold text-ink">{centre.currentBowler.name}</span>
                <span className="text-inkMuted">
                  {centre.currentBowler.overs}-{centre.currentBowler.maidens}-
                  {centre.currentBowler.runsConceded}-{centre.currentBowler.wickets} (Eco{' '}
                  {centre.currentBowler.economy})
                </span>
              </div>
            ) : (
              <div className="text-inkMuted">No active bowler returned.</div>
            )}
          </div>
        </div>
      </section>

      {kohliLine && (
        <KohliSpotlight
          batter={kohliLine}
          matchContext={`${summary.name} · ${summary.seriesName}`}
        />
      )}

      {/* Match Centre Tabs (5 functional tabs) */}
      <nav
        className="flex overflow-x-auto gap-1 border-b border-hairline pb-px"
        aria-label="Match Centre sections"
      >
        {(
          [
            { key: 'OVERVIEW', label: 'Overview' },
            { key: 'SCORECARD', label: 'Scorecard' },
            { key: 'BALL_BY_BALL', label: 'Ball-by-ball' },
            { key: 'INTELLIGENCE', label: 'CrickBro Intelligence' },
            { key: 'SIMILAR', label: 'Similar Historical Matches' },
          ] as const
        ).map((tab) => {
          const isSelected = activeTab === tab.key;
          return (
            <button
              key={tab.key}
              type="button"
              aria-pressed={isSelected}
              onClick={() => setActiveTab(tab.key)}
              className={`relative px-4 py-2.5 text-xs font-semibold whitespace-nowrap transition-colors rounded-t-control ${
                isSelected
                  ? 'text-forest bg-surface border border-b-0 border-hairline'
                  : 'text-inkMuted hover:text-ink'
              }`}
            >
              {tab.label}
              {isSelected && (
                <span
                  className="absolute inset-x-0 bottom-0 h-[2px] bg-forest"
                  aria-hidden="true"
                />
              )}
            </button>
          );
        })}
      </nav>

      {/* Overview Tab */}
      {activeTab === 'OVERVIEW' && (
        <div className="space-y-6">
          {intelligence ? (
            <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
              <div className="lg:col-span-5 bg-surface border border-hairline rounded-panel p-6 shadow-editorial flex items-center justify-between gap-5">
                <LiquidVessel
                  percentage={intelligence.winProbability.battingWinProbability}
                  label={centre.battingTeam}
                  sublabel="Win Est."
                  tone="forest"
                  size="md"
                  testId="batting-win-prob"
                />
                <div className="space-y-2 flex-1">
                  <div className="flex items-center gap-1 text-xs font-semibold text-forestMid">
                    <span>Win Probability</span>
                    <BeginnerTooltip term="Win Probability" />
                  </div>
                  <div className="text-xs text-inkMuted tabular-nums">
                    {centre.bowlingTeam}:{' '}
                    <strong className="text-ink" data-testid="bowling-win-prob">
                      {intelligence.winProbability.bowlingWinProbability}%
                    </strong>
                  </div>
                  <p className="text-xs text-inkMuted leading-relaxed">
                    {intelligence.tacticalExplanation}
                  </p>
                  <button
                    type="button"
                    onClick={() => setActiveTab('INTELLIGENCE')}
                    className="text-xs font-semibold text-forest underline underline-offset-2"
                  >
                    Open full intelligence breakdown
                  </button>
                </div>
              </div>

              {intelligence.keyOver && (
                <div
                  className="lg:col-span-7 bg-surface border border-hairline rounded-panel p-6 shadow-editorial space-y-3"
                  data-testid="key-over-card"
                >
                  <div className="flex items-center justify-between gap-2">
                    <h2 className="font-editorial text-lg text-forest">Key Over Highlight</h2>
                    <span className="text-xs font-semibold px-2.5 py-0.5 rounded-full bg-pitchSoft text-forest">
                      Over {intelligence.keyOver.overNumber}
                    </span>
                  </div>
                  <div className="grid grid-cols-3 gap-3 tabular-nums">
                    <div className="bg-paper border border-hairline rounded-card p-3">
                      <div className="text-[11px] text-inkMuted">Projected Bowler</div>
                      <div className="text-sm font-bold text-ink mt-0.5">
                        {intelligence.keyOver.projectedBowler}
                      </div>
                    </div>
                    <div className="bg-paper border border-hairline rounded-card p-3">
                      <div className="text-[11px] text-inkMuted">Expected Runs</div>
                      <div className="text-base font-bold text-forest mt-0.5">
                        {intelligence.keyOver.expectedRuns}
                      </div>
                    </div>
                    <div className="bg-paper border border-hairline rounded-card p-3">
                      <div className="text-[11px] text-inkMuted">Win Swing</div>
                      <div className="text-base font-bold text-cricketRed mt-0.5">
                        {intelligence.keyOver.winProbabilitySwing}%
                      </div>
                    </div>
                  </div>
                  <p className="text-xs text-inkMuted leading-relaxed">
                    {intelligence.keyOver.rationale}
                  </p>
                </div>
              )}
            </div>
          ) : (
            <div className="bg-surface border border-hairline rounded-panel p-5 text-xs text-inkMuted">
              Live tactical intelligence will populate once innings scoring figures are active.
            </div>
          )}

          {/* Playing XI / Squads if available */}
          {(centre.playingXiTeamA.length > 0 || centre.playingXiTeamB.length > 0) && (
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              <div className="bg-surface border border-hairline rounded-panel p-5 space-y-2 shadow-editorial">
                <h3 className="font-editorial text-base text-forest">
                  {summary.teams[0]?.name ?? 'Team A'} XI
                </h3>
                <div className="flex flex-wrap gap-1.5">
                  {centre.playingXiTeamA.map((p) => (
                    <span
                      key={p}
                      className="text-xs px-2.5 py-1 rounded-control bg-paper border border-hairline text-ink"
                    >
                      {p}
                    </span>
                  ))}
                </div>
              </div>
              <div className="bg-surface border border-hairline rounded-panel p-5 space-y-2 shadow-editorial">
                <h3 className="font-editorial text-base text-forest">
                  {summary.teams[1]?.name ?? 'Team B'} XI
                </h3>
                <div className="flex flex-wrap gap-1.5">
                  {centre.playingXiTeamB.map((p) => (
                    <span
                      key={p}
                      className="text-xs px-2.5 py-1 rounded-control bg-paper border border-hairline text-ink"
                    >
                      {p}
                    </span>
                  ))}
                </div>
              </div>
            </div>
          )}
        </div>
      )}

      {/* Scorecard Tab */}
      {activeTab === 'SCORECARD' && (
        <div className="space-y-6">
          <div className="bg-surface border border-hairline rounded-panel p-5 shadow-editorial space-y-3">
            <div className="flex items-center gap-1.5">
              <h2 className="font-editorial text-lg text-forest">
                Bowling Figures & Remaining Quota
              </h2>
              <BeginnerTooltip term="Bowling Quota" />
            </div>
            {centre.bowlingQuota.length === 0 ? (
              <p className="text-xs text-inkMuted">No bowling quota figures returned yet.</p>
            ) : (
              <div className="table-scroll-region">
                <table className="w-full text-xs">
                  <thead>
                    <tr className="text-inkMuted border-b border-hairline">
                      <th className="text-left py-2">Bowler</th>
                      <th className="text-right py-2">Overs</th>
                      <th className="text-right py-2">Runs</th>
                      <th className="text-right py-2">Wkts</th>
                      <th className="text-right py-2">
                        <span className="inline-flex items-center gap-1 justify-end">
                          Eco <BeginnerTooltip term="Economy Rate" />
                        </span>
                      </th>
                      <th className="text-right py-2">Remaining</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-hairline/70 tabular-nums">
                    {centre.bowlingQuota.map((bw) => (
                      <tr key={bw.name}>
                        <td className="py-2.5 font-semibold text-ink">{bw.name}</td>
                        <td className="text-right py-2.5">{bw.overs}</td>
                        <td className="text-right py-2.5">{bw.runsConceded}</td>
                        <td className="text-right py-2.5 font-bold text-cricketRed">
                          {bw.wickets}
                        </td>
                        <td className="text-right py-2.5 text-inkMuted">{bw.economy}</td>
                        <td className="text-right py-2.5 font-semibold text-forest">
                          {bw.oversRemaining ?? 'Unlimited'}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>

          {centre.innings.map((inn) => (
            <div
              key={inn.inningsNumber}
              className="bg-surface border border-hairline rounded-panel p-5 shadow-editorial space-y-4"
            >
              <div className="flex justify-between items-center border-b border-hairline pb-3">
                <h3 className="font-editorial text-lg text-forest">{inn.inningLabel}</h3>
                <span className="text-base font-bold text-ink tabular-nums">
                  {inn.runs}/{inn.wickets} ({inn.overs} ov)
                </span>
              </div>
              <div className="table-scroll-region">
                <table className="w-full text-xs">
                  <thead>
                    <tr className="text-inkMuted border-b border-hairline">
                      <th className="text-left py-2">Batter</th>
                      <th className="text-left py-2">Dismissal</th>
                      <th className="text-right py-2">R</th>
                      <th className="text-right py-2">B</th>
                      <th className="text-right py-2">4s</th>
                      <th className="text-right py-2">6s</th>
                      <th className="text-right py-2">SR</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-hairline/70 tabular-nums">
                    {inn.batting.map((b) => (
                      <tr key={b.name}>
                        <td className="py-2.5 font-semibold text-ink">{b.name}</td>
                        <td className="py-2.5 text-inkMuted">{b.dismissalText}</td>
                        <td className="text-right py-2.5 font-bold text-ink">{b.runs}</td>
                        <td className="text-right py-2.5 text-inkMuted">{b.balls}</td>
                        <td className="text-right py-2.5 text-inkMuted">{b.fours}</td>
                        <td className="text-right py-2.5 text-inkMuted">{b.sixes}</td>
                        <td className="text-right py-2.5 text-inkMuted">{b.strikeRate}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>

              {inn.fallOfWickets.length > 0 && (
                <div className="pt-3 border-t border-hairline text-xs text-inkMuted">
                  <span className="text-ink font-semibold mr-2">Fall of Wickets:</span>
                  {inn.fallOfWickets
                    .map((f) => `${f.score}-${f.wicketNumber} (${f.batter}, ${f.overs})`)
                    .join(' · ')}
                </div>
              )}
            </div>
          ))}
        </div>
      )}

      {/* Ball-by-ball Tab */}
      {activeTab === 'BALL_BY_BALL' && (
        <div className="bg-surface border border-hairline rounded-panel p-6 shadow-editorial space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="font-editorial text-lg text-forest">Recent Deliveries & Commentary</h2>
            <span className="text-xs text-inkMuted font-mono">
              {centre.ballByBallAvailable ? `${centre.recentDeliveries.length} entries` : 'Unavailable'}
            </span>
          </div>
          {centre.recentDeliveries.length === 0 ? (
            <p className="text-xs text-inkMuted">
              {centre.providerNotice ??
                'Provider did not supply ball-by-ball commentary for this fixture.'}
            </p>
          ) : (
            <div className="space-y-2.5">
              {centre.recentDeliveries.map((d, idx) => (
                <div
                  key={`${d.inningsNumber}-${d.over}-${d.ball}-${idx}`}
                  className={`rounded-card px-4 py-3 flex items-start justify-between gap-3 text-xs border ${
                    d.wicket
                      ? 'bg-cricketRedSoft/55 border-cricketRed/35'
                      : 'bg-paper border-hairline'
                  }`}
                >
                  <div>
                    <div className="font-semibold text-ink tabular-nums">
                      {d.over}.{d.ball} · {d.bowler} to {d.batter}
                    </div>
                    <div className="text-inkMuted mt-1">{d.commentary}</div>
                  </div>
                  <span
                    className={`px-2.5 py-1 rounded-control font-bold tabular-nums shrink-0 border ${
                      d.wicket
                        ? 'bg-cricketRed text-paper border-cricketRed'
                        : d.runs >= 4
                        ? 'bg-forest text-paper border-forest'
                        : 'bg-surface text-ink border-hairline'
                    }`}
                  >
                    {d.outcomeLabel}
                  </span>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {/* CrickBro Intelligence Tab */}
      {activeTab === 'INTELLIGENCE' &&
        (intelligence ? (
          <IntelligencePanel report={intelligence} />
        ) : (
          <div className="bg-surface border border-hairline rounded-panel p-6 text-xs text-inkMuted">
            Tactical intelligence unavailable for this fixture state.
          </div>
        ))}

      {/* Similar Historical Matches Tab */}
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
