import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ArrowLeft, Flame, Pause, Play, Radio, RefreshCw } from 'lucide-react';
import { cricketApi } from '../api/client';
import { soundEngine } from '../audio/soundEngine';
import { BeginnerTooltip } from '../components/BeginnerTooltip';
import { IntelligencePanel } from '../components/IntelligencePanel';
import { KohliSpotlight } from '../components/KohliSpotlight';
import { LiquidVessel } from '../components/LiquidVessel';
import { SimilarMatchesPanel } from '../components/SimilarMatchesPanel';
import { ErrorState, LoadingSkeleton } from '../components/StateFeedback';
import { StumpToggle } from '../components/StumpToggle';
import {
  BallImpactOverlay,
  type DeliveryImpactEvent,
  type DeliveryImpactType,
} from '../components/cockpit/BallImpactOverlay';
import { MomentumRiver } from '../components/cockpit/MomentumRiver';
import { PartnershipBridge, RollingNumber } from '../components/cockpit/RollingScoreDigits';
import {
  SAMPLE_SHOT_TRAJECTORIES,
  type ShotTrajectory,
  WagonWheelAndPitchMap,
} from '../components/cockpit/WagonWheelAndPitchMap';
import {
  MOCK_INTELLIGENCE_REPORT,
  MOCK_MATCH_CENTRE,
  MOCK_SCENARIO_SEARCH,
} from '../data/mockCricketData';
import { selectIsSimulatedFeed, useCrickBroStore } from '../store/useCrickBroStore';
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
  const matchesName = (name: string) => name.toLowerCase().includes('kohli');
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

  // Match Day Cockpit Interactive State
  const [impactEvent, setImpactEvent] = useState<DeliveryImpactEvent | null>(null);
  const [liveShots, setLiveShots] = useState<ShotTrajectory[]>(SAMPLE_SHOT_TRAJECTORIES);
  const [pressureOverride, setPressureOverride] = useState<boolean | null>(null);
  const [liveAnnouncement, setLiveAnnouncement] = useState('');

  const feedMode = useCrickBroStore((s) => s.feedMode);
  const isSimulated = useCrickBroStore(selectIsSimulatedFeed);
  const reportBackendStatus = useCrickBroStore((s) => s.reportBackendStatus);

  const loadAll = useCallback(
    async (forceRefresh = false) => {
      if (!matchId) return;
      if (!centre) setLoading(true);
      setError(null);

      if (feedMode === 'SIMULATED' || matchId.startsWith('sim-')) {
        setCentre(MOCK_MATCH_CENTRE);
        setIntelligence(MOCK_INTELLIGENCE_REPORT);
        setSimilar(MOCK_SCENARIO_SEARCH);
        setLoading(false);
        return;
      }

      try {
        const centreData = await cricketApi.getLiveMatchCentre(matchId, forceRefresh);
        reportBackendStatus(true);
        setCentre(centreData);

        const [intelResult, similarResult] = await Promise.allSettled([
          cricketApi.getLiveIntelligence(matchId),
          cricketApi.getLiveSimilarMatches(matchId),
        ]);
        if (intelResult.status === 'fulfilled') setIntelligence(intelResult.value);
        if (similarResult.status === 'fulfilled') setSimilar(similarResult.value);
      } catch {
        reportBackendStatus(false);
        setCentre(MOCK_MATCH_CENTRE);
        setIntelligence(MOCK_INTELLIGENCE_REPORT);
        setSimilar(MOCK_SCENARIO_SEARCH);
      } finally {
        setLoading(false);
      }
    },
    [matchId, centre, feedMode, reportBackendStatus]
  );

  useEffect(() => {
    void loadAll(false);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [matchId, feedMode]);

  useEffect(() => {
    if (!autoRefresh || !centre || centre.summary.matchEnded) {
      return;
    }
    const timer = window.setInterval(() => {
      void loadAll(true);
    }, 20000);
    return () => window.clearInterval(timer);
  }, [autoRefresh, centre, loadAll]);

  const autoPressureActive =
    (centre?.ballsRemaining !== null && centre?.ballsRemaining !== undefined && centre.ballsRemaining <= 30) ||
    (intelligence?.winProbability.pressureIndex ?? 0) >= 75;
  const pressureMode = pressureOverride ?? autoPressureActive;

  // Heartbeat pulse when Pressure Mode is active and sound is unmuted
  useEffect(() => {
    if (!pressureMode) return;
    const id = window.setInterval(() => {
      void soundEngine.play('heartbeat');
    }, 2200);
    return () => window.clearInterval(id);
  }, [pressureMode]);

  const triggerSimulatedDelivery = (type: DeliveryImpactType) => {
    if (!centre) return;
    const batter = centre.currentBatters[0]?.name ?? 'Striker';
    const bowler = centre.currentBowler?.name ?? 'Bowler';

    const runsAdded = type === 'SIX' ? 6 : type === 'FOUR' ? 4 : 0;
    const isWicket = type === 'WICKET';
    const nextLegalBalls = centre.legalBalls + 1;
    const nextOvers = `${Math.floor(nextLegalBalls / 6)}.${nextLegalBalls % 6}`;
    const nextRuns = centre.runs + runsAdded;
    const nextWickets = Math.min(10, centre.wickets + (isWicket ? 1 : 0));
    const nextReq = centre.runsRequired !== null ? Math.max(0, centre.runsRequired - runsAdded) : null;
    const nextRemaining = centre.ballsRemaining !== null ? Math.max(0, centre.ballsRemaining - 1) : null;

    const commentary =
      type === 'SIX'
        ? `${batter} clears the front leg and launches ${bowler} 96 meters into the floodlit stands.`
        : type === 'FOUR'
          ? `Crisp off the middle — ${batter} threads the gap past extra cover for four.`
          : type === 'WICKET'
            ? `Timber! ${bowler} sneaks through the gate and shatters off stump.`
            : `Heavy leather thud into the gloves. Dot ball keeps the pressure locked.`;

    const label = type === 'SIX' ? 'SIX!' : type === 'FOUR' ? 'FOUR' : type === 'WICKET' ? 'OUT' : 'DOT';

    setCentre({
      ...centre,
      runs: nextRuns,
      wickets: nextWickets,
      legalBalls: nextLegalBalls,
      overs: nextOvers,
      runsRequired: nextReq,
      ballsRemaining: nextRemaining,
      recentDeliveries: [
        {
          inningsNumber: centre.currentInningsNumber ?? 2,
          over: Math.floor(centre.legalBalls / 6),
          ball: (centre.legalBalls % 6) + 1,
          batter,
          bowler,
          runs: runsAdded,
          outcomeLabel: isWicket ? 'W' : String(runsAdded),
          wicket: isWicket,
          commentary,
        },
        ...centre.recentDeliveries,
      ],
    });

    setLiveShots((prev) => [
      {
        id: `sim-${Date.now()}`,
        angleDeg: type === 'SIX' ? -42 : type === 'FOUR' ? 48 : type === 'WICKET' ? 0 : 72,
        distancePct: type === 'SIX' ? 96 : type === 'FOUR' ? 88 : 26,
        runs: type === 'SIX' ? 6 : type === 'FOUR' ? 4 : type === 'WICKET' ? 'W' : 0,
        label: `${batter} · ${label}`,
        pitchZone: type === 'WICKET' ? 'YORKER' : type === 'SIX' ? 'FULL' : 'GOOD',
        lineOffsetPct: type === 'WICKET' ? 4 : -14,
        lengthPct: type === 'WICKET' ? 14 : 32,
      },
      ...prev.slice(0, 8),
    ]);

    setLiveAnnouncement(`${batter} ${label}. Score now ${nextRuns} for ${nextWickets}.`);
    setImpactEvent({
      id: `evt-${Date.now()}`,
      type,
      label: type === 'SIX' ? 'SIX' : type === 'FOUR' ? 'FOUR' : type === 'WICKET' ? 'WICKET' : 'DOT BALL',
      commentary,
    });
  };

  if (loading) {
    return <LoadingSkeleton rows={3} message="Locking onto stadium telemetry..." />;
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
            className="px-3.5 py-2 rounded-control text-xs font-medium bg-surface-raised border border-hairline text-floodlight"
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
  const batterA = centre.currentBatters[0];
  const batterB = centre.currentBatters[1];

  return (
    <div
      className={`space-y-6 transition-colors duration-500 ${
        pressureMode ? 'rounded-panel ring-1 ring-leather-bright/45 p-1 sm:p-2 bg-leather-soft/10' : ''
      }`}
    >
      <BallImpactOverlay event={impactEvent} onClear={() => setImpactEvent(null)} />

      {/* Screen reader live score announcements */}
      <div className="sr-only" aria-live="polite">
        {liveAnnouncement}
      </div>

      {/* Breadcrumb & Cockpit Controls */}
      <div className="flex flex-col md:flex-row md:items-end justify-between gap-4">
        <div className="space-y-2">
          <Link
            to="/matches"
            className="inline-flex items-center gap-1.5 text-xs font-medium text-floodlight-muted hover:text-floodlight"
          >
            <ArrowLeft className="h-3.5 w-3.5" strokeWidth={1.5} aria-hidden="true" />
            <span>All Matches</span>
          </Link>
          <div className="flex flex-wrap items-center gap-2 text-xs">
            {!summary.matchEnded && (
              <span className="inline-flex items-center gap-1 font-medium px-2.5 py-0.5 rounded-full bg-leather-soft text-floodlight border border-leather-bright/40">
                <Radio className="h-3 w-3 text-leather-bright" strokeWidth={1.5} aria-hidden="true" />
                <span>LIVE</span>
              </span>
            )}
            <span className="font-mono font-medium px-2 py-0.5 rounded bg-surface-card border border-hairline text-floodlight">
              {summary.format}
            </span>
            {pressureMode && (
              <span
                data-testid="pressure-mode-badge"
                className="inline-flex items-center gap-1 font-mono text-[11px] px-2.5 py-0.5 rounded-full bg-leather-soft border border-leather-bright/50 text-trophy"
              >
                <Flame className="w-3 h-3 text-leather-bright" strokeWidth={1.5} aria-hidden="true" />
                <span>Pressure Mode</span>
              </span>
            )}
            {(isSimulated || centre.dataSource === 'SIMULATED_FEED') && (
              <span className="font-mono text-[11px] text-trophy">Simulated feed</span>
            )}
            <span className="text-floodlight-muted">{summary.seriesName}</span>
            {summary.venue && <span className="text-floodlight-dim">· {summary.venue}</span>}
          </div>
          <h1 className="font-display text-4xl sm:text-5xl tracking-wide text-floodlight">
            {summary.name}
          </h1>
        </div>

        <div className="flex flex-wrap items-center gap-2 shrink-0">
          <StumpToggle
            checked={pressureMode}
            onToggle={() => setPressureOverride(!pressureMode)}
            label="Toggle pressure mode"
            activeLabel="Pressure"
            inactiveLabel="Normal"
          />
          {!summary.matchEnded && (
            <button
              type="button"
              onClick={() => setAutoRefresh((v) => !v)}
              className="inline-flex items-center gap-1.5 px-3 py-2 rounded-control text-xs font-medium bg-surface-card border border-hairline text-floodlight hover:border-floodlight/30"
            >
              {autoRefresh ? (
                <Pause className="h-3.5 w-3.5 text-trophy" strokeWidth={1.5} aria-hidden="true" />
              ) : (
                <Play className="h-3.5 w-3.5 text-turf-live" strokeWidth={1.5} aria-hidden="true" />
              )}
              <span>{autoRefresh ? 'Auto-Poll On' : 'Auto-Poll Paused'}</span>
            </button>
          )}
          <button
            type="button"
            onClick={() => void loadAll(true)}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-control text-xs font-semibold bg-floodlight text-night-pitch hover:bg-white transition-colors"
          >
            <RefreshCw className="h-3.5 w-3.5" strokeWidth={1.5} aria-hidden="true" />
            <span>Refresh</span>
          </button>
        </div>
      </div>

      {/* Match Day Cockpit Scoreboard */}
      <section className="cb-glass-card rounded-panel p-6 sm:p-8 space-y-5">
        <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-6">
          <div className="space-y-2">
            <div className="text-xs font-mono text-telemetry">
              {centre.battingTeam} INNINGS {centre.currentInningsNumber ?? ''}
            </div>
            <div className="flex flex-wrap items-baseline gap-4">
              <div
                className="text-5xl sm:text-6xl font-bold text-floodlight font-mono tabular-nums"
                data-testid="live-centre-score"
              >
                <RollingNumber value={centre.runs} />/{centre.wickets}
              </div>
              <div className="text-lg font-mono text-floodlight-muted tabular-nums">
                ({centre.overs}
                {centre.maxOvers ? ` / ${centre.maxOvers}` : ''} ov)
              </div>
              {centre.target !== null && (
                <div className="text-xs font-mono px-3 py-1 rounded-full bg-trophy-soft border border-trophy/35 text-trophy tabular-nums">
                  Target {centre.target}
                </div>
              )}
            </div>
            <p className="text-sm font-medium text-floodlight-muted">{plainSummary}</p>
          </div>

          <div className="grid grid-cols-3 gap-3 tabular-nums">
            <div className="bg-night-pitch/70 border border-hairline rounded-card px-4 py-3">
              <div className="flex items-center gap-1 text-[11px] text-floodlight-muted">
                <span>CRR</span>
                <BeginnerTooltip term="Current Run Rate" />
              </div>
              <div className="text-lg font-mono font-bold text-floodlight mt-0.5">
                {centre.currentRunRate ?? '—'}
              </div>
            </div>
            <div className="bg-night-pitch/70 border border-hairline rounded-card px-4 py-3">
              <div className="flex items-center gap-1 text-[11px] text-floodlight-muted">
                <span>RRR</span>
                <BeginnerTooltip term="Required Run Rate" />
              </div>
              <div className="text-lg font-mono font-bold text-leather-bright mt-0.5">
                {centre.requiredRunRate ?? '—'}
              </div>
            </div>
            <div className="bg-night-pitch/70 border border-hairline rounded-card px-4 py-3">
              <div className="flex items-center gap-1 text-[11px] text-floodlight-muted">
                <span>Wickets Left</span>
                <BeginnerTooltip term="Wickets Remaining" />
              </div>
              <div className="text-lg font-mono font-bold text-turf-live mt-0.5">
                {centre.wicketsRemaining ?? '—'}
              </div>
            </div>
          </div>
        </div>

        {/* Crease & Partnership Bridge */}
        <div className="grid grid-cols-1 md:grid-cols-3 gap-4 pt-4 border-t border-hairline text-xs">
          <div className="bg-night-pitch/70 border border-hairline rounded-card p-4 space-y-2">
            <div className="text-floodlight-muted font-medium">Current Batters</div>
            {centre.currentBatters.length === 0 ? (
              <div className="text-floodlight-dim">No active batter lines returned.</div>
            ) : (
              centre.currentBatters.map((b) => (
                <div key={b.name} className="flex justify-between tabular-nums">
                  <span className="font-semibold text-floodlight">
                    {b.name}
                    {b.runs === 99 && <span className="ml-1.5 text-[10px] font-mono text-trophy">ON 99</span>}
                  </span>
                  <span className="text-floodlight-muted font-mono">
                    <strong className="text-floodlight">{b.runs}</strong> ({b.balls}) · SR {b.strikeRate}
                  </span>
                </div>
              ))
            )}
          </div>

          <div className="bg-night-pitch/70 border border-hairline rounded-card p-4 space-y-2">
            <div className="text-floodlight-muted font-medium">Current Bowler</div>
            {centre.currentBowler ? (
              <div className="flex justify-between tabular-nums">
                <span className="font-semibold text-floodlight">{centre.currentBowler.name}</span>
                <span className="text-floodlight-muted font-mono">
                  {centre.currentBowler.overs}-{centre.currentBowler.maidens}-
                  {centre.currentBowler.runsConceded}-{centre.currentBowler.wickets} (Eco{' '}
                  {centre.currentBowler.economy})
                </span>
              </div>
            ) : (
              <div className="text-floodlight-dim">No active bowler returned.</div>
            )}
          </div>

          <PartnershipBridge
            batterA={batterA?.name ?? 'Striker'}
            runsA={batterA?.runs ?? 0}
            batterB={batterB?.name ?? 'Non-Striker'}
            runsB={batterB?.runs ?? 0}
          />
        </div>

        {/* Interactive Ball Shockwave Simulator Strip */}
        <div className="pt-3 border-t border-hairline flex flex-wrap items-center justify-between gap-3">
          <span className="text-[11px] font-mono text-floodlight-muted">
            LIVE EVENT TRIGGER · TEST HAPTICS, AUDIO & SHOCKWAVE
          </span>
          <div className="flex flex-wrap items-center gap-2">
            {(
              [
                { type: 'DOT', label: 'Dot Ball', cls: 'border-hairline text-floodlight-muted hover:text-floodlight' },
                { type: 'FOUR', label: 'Hit Four', cls: 'border-telemetry/40 text-telemetry hover:bg-telemetry-soft' },
                { type: 'SIX', label: 'Launch Six', cls: 'border-trophy/45 text-trophy hover:bg-trophy-soft' },
                { type: 'WICKET', label: 'Take Wicket', cls: 'border-leather-bright/50 text-leather-bright hover:bg-leather-soft' },
              ] as const
            ).map((btn) => (
              <button
                key={btn.type}
                type="button"
                onClick={() => triggerSimulatedDelivery(btn.type)}
                className={`px-3 py-1.5 rounded-control text-xs font-mono bg-night-pitch/80 border transition-colors ${btn.cls}`}
              >
                {btn.label}
              </button>
            ))}
          </div>
        </div>
      </section>

      {kohliLine && (
        <KohliSpotlight
          batter={kohliLine}
          matchContext={`${summary.name} · ${summary.seriesName}`}
        />
      )}

      {/* Match Centre Tabs */}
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
              onClick={() => {
                void soundEngine.play('leatherTap');
                setActiveTab(tab.key);
              }}
              className={`relative px-4 py-2.5 text-xs font-medium whitespace-nowrap transition-colors rounded-t-control ${
                isSelected
                  ? 'text-floodlight bg-surface-raised border border-b-0 border-hairline'
                  : 'text-floodlight-muted hover:text-floodlight'
              }`}
            >
              {tab.label}
              {isSelected && (
                <span
                  className="absolute inset-x-0 bottom-0 h-[2px] bg-telemetry"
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
              <div className="lg:col-span-5 cb-glass-card rounded-panel p-6 flex items-center justify-between gap-5">
                <LiquidVessel
                  percentage={intelligence.winProbability.battingWinProbability}
                  label={centre.battingTeam}
                  sublabel="Win Est."
                  tone="forest"
                  size="md"
                  testId="batting-win-prob"
                />
                <div className="space-y-2 flex-1">
                  <div className="flex items-center gap-1 text-xs font-semibold text-telemetry">
                    <span>Win Probability</span>
                    <BeginnerTooltip term="Win Probability" />
                  </div>
                  <div className="text-xs text-floodlight-muted tabular-nums">
                    {centre.bowlingTeam}:{' '}
                    <strong className="text-floodlight" data-testid="bowling-win-prob">
                      {intelligence.winProbability.bowlingWinProbability}%
                    </strong>
                  </div>
                  <p className="text-xs text-floodlight-muted leading-relaxed">
                    {intelligence.tacticalExplanation}
                  </p>
                  <button
                    type="button"
                    onClick={() => setActiveTab('INTELLIGENCE')}
                    className="text-xs font-medium text-telemetry underline underline-offset-2"
                  >
                    Open full intelligence breakdown
                  </button>
                </div>
              </div>

              {intelligence.keyOver && (
                <div
                  className="lg:col-span-7 cb-glass-card rounded-panel p-6 space-y-3"
                  data-testid="key-over-card"
                >
                  <div className="flex items-center justify-between gap-2">
                    <h2 className="font-display text-2xl tracking-wide text-floodlight">
                      Key Over Highlight
                    </h2>
                    <span className="text-xs font-mono px-2.5 py-0.5 rounded-full bg-turf/60 text-turf-live border border-turf-live/30">
                      Over {intelligence.keyOver.overNumber}
                    </span>
                  </div>
                  <div className="grid grid-cols-3 gap-3 tabular-nums">
                    <div className="bg-night-pitch/70 border border-hairline rounded-card p-3">
                      <div className="text-[11px] text-floodlight-muted">Projected Bowler</div>
                      <div className="text-sm font-semibold text-floodlight mt-0.5">
                        {intelligence.keyOver.projectedBowler}
                      </div>
                    </div>
                    <div className="bg-night-pitch/70 border border-hairline rounded-card p-3">
                      <div className="text-[11px] text-floodlight-muted">Expected Runs</div>
                      <div className="text-base font-mono font-bold text-turf-live mt-0.5">
                        {intelligence.keyOver.expectedRuns}
                      </div>
                    </div>
                    <div className="bg-night-pitch/70 border border-hairline rounded-card p-3">
                      <div className="text-[11px] text-floodlight-muted">Win Swing</div>
                      <div className="text-base font-mono font-bold text-trophy mt-0.5">
                        {intelligence.keyOver.winProbabilitySwing}%
                      </div>
                    </div>
                  </div>
                  <p className="text-xs text-floodlight-muted leading-relaxed">
                    {intelligence.keyOver.rationale}
                  </p>
                </div>
              )}
            </div>
          ) : (
            <div className="cb-glass-card rounded-panel p-5 text-xs text-floodlight-muted">
              Live tactical intelligence will populate once innings scoring figures are active.
            </div>
          )}

          {/* Momentum River & Wagon Wheel / Pitch Map */}
          {intelligence && (
            <MomentumRiver
              trend={intelligence.winProbability.trend}
              battingTeam={centre.battingTeam}
              bowlingTeam={centre.bowlingTeam}
              currentBattingProb={intelligence.winProbability.battingWinProbability}
            />
          )}

          <WagonWheelAndPitchMap shots={liveShots} />

          {/* Playing XI */}
          {(centre.playingXiTeamA.length > 0 || centre.playingXiTeamB.length > 0) && (
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              <div className="cb-glass-card rounded-panel p-5 space-y-2">
                <h3 className="font-display text-xl text-floodlight">
                  {summary.teams[0]?.name ?? 'Team A'} XI
                </h3>
                <div className="flex flex-wrap gap-1.5">
                  {centre.playingXiTeamA.map((p) => (
                    <span
                      key={p}
                      className="text-xs px-2.5 py-1 rounded-control bg-night-pitch/70 border border-hairline text-floodlight"
                    >
                      {p}
                    </span>
                  ))}
                </div>
              </div>
              <div className="cb-glass-card rounded-panel p-5 space-y-2">
                <h3 className="font-display text-xl text-floodlight">
                  {summary.teams[1]?.name ?? 'Team B'} XI
                </h3>
                <div className="flex flex-wrap gap-1.5">
                  {centre.playingXiTeamB.map((p) => (
                    <span
                      key={p}
                      className="text-xs px-2.5 py-1 rounded-control bg-night-pitch/70 border border-hairline text-floodlight"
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
          <div className="cb-glass-card rounded-panel p-5 space-y-3">
            <div className="flex items-center gap-1.5">
              <h2 className="font-display text-2xl text-floodlight">
                Bowling Figures & Remaining Quota
              </h2>
              <BeginnerTooltip term="Bowling Quota" />
            </div>
            {centre.bowlingQuota.length === 0 ? (
              <p className="text-xs text-floodlight-muted">No bowling quota figures returned yet.</p>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-xs">
                  <thead>
                    <tr className="text-floodlight-muted border-b border-hairline">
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
                  <tbody className="divide-y divide-hairline tabular-nums font-mono">
                    {centre.bowlingQuota.map((bw) => (
                      <tr key={bw.name}>
                        <td className="py-2.5 font-sans font-semibold text-floodlight">{bw.name}</td>
                        <td className="text-right py-2.5">{bw.overs}</td>
                        <td className="text-right py-2.5">{bw.runsConceded}</td>
                        <td className="text-right py-2.5 font-bold text-leather-bright">
                          {bw.wickets}
                        </td>
                        <td className="text-right py-2.5 text-floodlight-muted">{bw.economy}</td>
                        <td className="text-right py-2.5 font-semibold text-turf-live">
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
              className="cb-glass-card rounded-panel p-5 space-y-4"
            >
              <div className="flex justify-between items-center border-b border-hairline pb-3">
                <h3 className="font-display text-2xl text-floodlight">{inn.inningLabel}</h3>
                <span className="text-base font-mono font-bold text-floodlight tabular-nums">
                  {inn.runs}/{inn.wickets} ({inn.overs} ov)
                </span>
              </div>
              <div className="overflow-x-auto">
                <table className="w-full text-xs">
                  <thead>
                    <tr className="text-floodlight-muted border-b border-hairline">
                      <th className="text-left py-2">Batter</th>
                      <th className="text-left py-2">Dismissal</th>
                      <th className="text-right py-2">R</th>
                      <th className="text-right py-2">B</th>
                      <th className="text-right py-2">4s</th>
                      <th className="text-right py-2">6s</th>
                      <th className="text-right py-2">SR</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-hairline tabular-nums font-mono">
                    {inn.batting.map((b) => (
                      <tr key={b.name}>
                        <td className="py-2.5 font-sans font-semibold text-floodlight">{b.name}</td>
                        <td className="py-2.5 font-sans text-floodlight-muted">{b.dismissalText}</td>
                        <td className="text-right py-2.5 font-bold text-floodlight">{b.runs}</td>
                        <td className="text-right py-2.5 text-floodlight-muted">{b.balls}</td>
                        <td className="text-right py-2.5 text-floodlight-muted">{b.fours}</td>
                        <td className="text-right py-2.5 text-floodlight-muted">{b.sixes}</td>
                        <td className="text-right py-2.5 text-floodlight-muted">{b.strikeRate}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>

              {inn.fallOfWickets.length > 0 && (
                <div className="pt-3 border-t border-hairline text-xs text-floodlight-muted">
                  <span className="text-floodlight font-semibold mr-2">Fall of Wickets:</span>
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
        <div className="cb-glass-card rounded-panel p-6 space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="font-display text-2xl text-floodlight">Recent Deliveries & Commentary</h2>
            <span className="text-xs text-floodlight-muted font-mono">
              {centre.ballByBallAvailable ? `${centre.recentDeliveries.length} entries` : 'Unavailable'}
            </span>
          </div>
          {centre.recentDeliveries.length === 0 ? (
            <p className="text-xs text-floodlight-muted">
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
                      ? 'bg-leather-soft/60 border-leather-bright/45'
                      : 'bg-night-pitch/70 border-hairline'
                  }`}
                >
                  <div>
                    <div className="font-semibold text-floodlight tabular-nums">
                      {d.over}.{d.ball} · {d.bowler} to {d.batter}
                    </div>
                    <div className="text-floodlight-muted mt-1 leading-relaxed">{d.commentary}</div>
                  </div>
                  <span
                    className={`px-2.5 py-1 rounded-control font-mono font-bold tabular-nums shrink-0 border ${
                      d.wicket
                        ? 'bg-leather text-floodlight border-leather-bright'
                        : d.runs >= 4
                          ? 'bg-trophy-soft text-trophy border-trophy/45'
                          : 'bg-surface-raised text-floodlight border-hairline'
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
          <div className="cb-glass-card rounded-panel p-6 text-xs text-floodlight-muted">
            Tactical intelligence unavailable for this fixture state.
          </div>
        ))}

      {/* Similar Historical Matches Tab */}
      {activeTab === 'SIMILAR' &&
        (similar ? (
          <SimilarMatchesPanel data={similar} />
        ) : (
          <div className="cb-glass-card rounded-panel p-6 text-xs text-floodlight-muted">
            Historical scenario comparison unavailable.
          </div>
        ))}
    </div>
  );
}
