import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  ArrowRight,
  Brain,
  CalendarClock,
  Compass,
  History,
  Radio,
  Sparkles,
} from 'lucide-react';
import { cricketApi } from '../api/client';
import { AnalystCharacter } from '../components/AnalystCharacter';
import { BeginnerTooltip } from '../components/BeginnerTooltip';
import { LiquidVessel } from '../components/LiquidVessel';
import { MatchCard } from '../components/MatchCard';
import { OpeningCurtain } from '../components/OpeningCurtain';
import { SimilarMatchesPanel } from '../components/SimilarMatchesPanel';
import { LoadingSkeleton } from '../components/StateFeedback';
import {
  SAMPLE_HISTORICAL_PREVIEW,
  SAMPLE_INTELLIGENCE_SCENARIO,
} from '../data/sampleScenario';
import type {
  HistoricalScenarioSearchResponse,
  LiveDashboardResponse,
  TacticalIntelligenceReport,
} from '../types/cricket';

export function HomePage() {
  const [dashboard, setDashboard] = useState<LiveDashboardResponse | null>(null);
  const [liveIntel, setLiveIntel] = useState<TacticalIntelligenceReport | null>(null);
  const [historicalPreview, setHistoricalPreview] =
    useState<HistoricalScenarioSearchResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [replayIntroTrigger, setReplayIntroTrigger] = useState(false);

  const matchesSectionRef = useRef<HTMLElement>(null);
  const intelligenceSectionRef = useRef<HTMLElement>(null);

  useEffect(() => {
    let active = true;
    setLoading(true);

    Promise.allSettled([
      cricketApi.getLiveDashboard(false),
      cricketApi.searchHistoricalScenarios({
        format: 'T20',
        inningsNumber: 2,
        oversRemaining: 3,
        score: 160,
        target: 190,
        wicketsRemaining: 5,
        requiredRunRate: 10.0,
        limit: 2,
      }),
    ])
      .then(async ([dashRes, histRes]) => {
        if (!active) return;
        if (dashRes.status === 'fulfilled') {
          setDashboard(dashRes.value);
          const firstLive = dashRes.value.liveMatches[0];
          if (firstLive) {
            try {
              const intel = await cricketApi.getLiveIntelligence(firstLive.matchId);
              if (active) setLiveIntel(intel);
            } catch {
              // Keep sample fallback when live match intelligence isn't ready
            }
          }
        }
        if (histRes.status === 'fulfilled') {
          setHistoricalPreview(histRes.value);
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
    };
  }, []);

  const liveMatches = dashboard?.liveMatches ?? [];
  const upcomingMatches = dashboard?.upcomingMatches ?? [];
  const previewIntel = liveIntel ?? SAMPLE_INTELLIGENCE_SCENARIO;
  const usingSampleIntel = !liveIntel;

  const hasRealHistory = (historicalPreview?.matches.length ?? 0) > 0;
  const previewHistory = hasRealHistory ? historicalPreview! : SAMPLE_HISTORICAL_PREVIEW;

  return (
    <div className="space-y-14">
      <OpeningCurtain
        forceOpen={replayIntroTrigger}
        onDismiss={() => setReplayIntroTrigger(false)}
        onExploreMatches={() => {
          matchesSectionRef.current?.scrollIntoView({ behavior: 'smooth' });
        }}
        onSeeHowItWorks={() => {
          intelligenceSectionRef.current?.scrollIntoView({ behavior: 'smooth' });
        }}
      />

      {/* Editorial Hero — Asymmetric Composition */}
      <section className="relative rounded-panel border border-hairline bg-morning-pitch overflow-hidden shadow-editorial">
        <div className="bg-editorial-grid px-6 py-8 sm:px-10 sm:py-12 grid grid-cols-1 lg:grid-cols-12 gap-8 items-center">
          <div className="lg:col-span-7 space-y-5">
            <div className="flex flex-wrap items-center gap-3">
              <span className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-surface border border-hairline text-xs font-medium text-forest">
                <span className="h-2 w-2 rounded-full bg-cricketRed" aria-hidden="true" />
                <span>CrickBro · Matchday Intelligence</span>
              </span>
              <button
                type="button"
                onClick={() => setReplayIntroTrigger(true)}
                className="text-xs font-medium text-inkMuted hover:text-forest underline underline-offset-4 transition-colors"
              >
                View opening scene
              </button>
            </div>

            <h1 className="font-editorial text-4xl sm:text-5xl lg:text-[3.5rem] text-forest leading-[1.08]">
              Cricket is more than the score.
            </h1>

            <p className="text-base text-inkMuted max-w-xl leading-relaxed">
              Live scores, match intelligence and historical situations that reveal what could happen next.
            </p>

            <div className="flex flex-wrap items-center gap-3 pt-1">
              <Link
                to="/matches"
                className="inline-flex items-center gap-2 px-5 py-3 rounded-control text-sm font-semibold bg-forest text-paper hover:bg-forestMid transition-colors shadow-editorial"
              >
                <span>Explore Live Matches</span>
                <ArrowRight className="h-4 w-4" aria-hidden="true" />
              </Link>
              <Link
                to="/intelligence"
                className="inline-flex items-center gap-2 px-5 py-3 rounded-control text-sm font-medium bg-surface border border-hairline text-ink hover:border-forestMid transition-colors"
              >
                <Brain className="h-4 w-4 text-forestMid" aria-hidden="true" />
                <span>Discover Match Intelligence</span>
              </Link>
            </div>
          </div>

          {/* Right Editorial Visual: Morning Pitch Context + Bro + Live/Sample Vessel */}
          <div className="lg:col-span-5">
            <div className="bg-surface/90 backdrop-blur border border-hairline rounded-panel p-5 shadow-editorial space-y-4">
              <div className="flex items-center justify-between gap-3 pb-3 border-b border-hairline">
                <div className="flex items-center gap-3">
                  <AnalystCharacter variant="compact" />
                  <div>
                    <div className="text-xs font-semibold text-forest">
                      Bro · Matchday Briefing
                    </div>
                    <div className="text-[11px] text-inkMuted">
                      {usingSampleIntel
                        ? 'Sample scenario preview'
                        : 'Live match calculation'}
                    </div>
                  </div>
                </div>
                <span className="text-[11px] font-mono px-2.5 py-0.5 rounded-full bg-pitchSoft text-forest border border-forest/15">
                  {usingSampleIntel ? 'Sample' : 'Live'}
                </span>
              </div>

              <div className="flex items-center justify-between gap-4">
                <div className="space-y-1.5">
                  <div className="text-xs font-medium text-inkMuted">
                    {previewIntel.matchTitle}
                  </div>
                  <p className="text-xs text-ink leading-relaxed">
                    {previewIntel.keyOver
                      ? `Key window: Over ${previewIntel.keyOver.overNumber} (${previewIntel.keyOver.projectedBowler} · ~${previewIntel.keyOver.expectedRuns} expected runs).`
                      : previewIntel.tacticalExplanation}
                  </p>
                </div>
                <div className="shrink-0">
                  <LiquidVessel
                    percentage={previewIntel.winProbability.battingWinProbability}
                    label="Batting Win"
                    tone="forest"
                    size="sm"
                  />
                </div>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* Live Matches Section */}
      <section ref={matchesSectionRef} className="space-y-5 scroll-reveal">
        <div className="flex flex-wrap items-end justify-between gap-3">
          <div>
            <div className="inline-flex items-center gap-1.5 text-xs font-semibold text-cricketRed">
              <Radio className="h-3.5 w-3.5" aria-hidden="true" />
              <span>On the field now</span>
            </div>
            <h2 className="font-editorial text-2xl sm:text-3xl text-forest mt-1">
              Live Matches
            </h2>
          </div>
          <Link
            to="/matches"
            className="inline-flex items-center gap-1.5 text-xs font-semibold text-forestMid hover:text-forest"
          >
            <span>All fixtures & filters</span>
            <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
          </Link>
        </div>

        {loading ? (
          <LoadingSkeleton rows={3} message="Checking live fixtures from backend provider..." />
        ) : dashboard && !dashboard.configured ? (
          <div className="bg-surface border border-hairline rounded-panel p-6 flex flex-col md:flex-row md:items-center justify-between gap-4 shadow-editorial">
            <div className="flex items-start gap-4">
              <AnalystCharacter variant="insight" className="shrink-0 hidden sm:inline-flex" />
              <div className="space-y-1">
                <div className="text-sm font-semibold text-forest">
                  Live cricket feed awaits server API key configuration
                </div>
                <p className="text-xs text-inkMuted leading-relaxed max-w-2xl">
                  {dashboard.providerNotice} CrickBro never fabricates live scores. You can still inspect archived matches, run historical Cricsheet replays, or test custom chases in Match Lab.
                </p>
              </div>
            </div>
            <div className="flex flex-wrap gap-2 shrink-0">
              <Link
                to="/scenarios"
                className="px-3.5 py-2 rounded-control text-xs font-semibold bg-forest text-paper hover:bg-forestMid transition-colors"
              >
                Explore Archive
              </Link>
              <Link
                to="/simulation"
                className="px-3.5 py-2 rounded-control text-xs font-medium bg-paper border border-hairline text-ink hover:border-forestMid transition-colors"
              >
                Open Match Lab
              </Link>
            </div>
          </div>
        ) : liveMatches.length === 0 ? (
          <div className="bg-surface border border-hairline rounded-panel p-6 text-sm text-inkMuted shadow-editorial">
            No live fixtures are currently in progress from the provider. Check upcoming fixtures below or explore Historical Matches.
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
            {liveMatches.slice(0, 6).map((m, idx) => (
              <MatchCard key={m.matchId} match={m} featured={idx === 0 && liveMatches.length > 1} />
            ))}
          </div>
        )}
      </section>

      {/* Upcoming Matches Section */}
      {dashboard?.configured && (
        <section className="space-y-5 scroll-reveal">
          <div className="flex flex-wrap items-end justify-between gap-3">
            <div>
              <div className="inline-flex items-center gap-1.5 text-xs font-semibold text-forestMid">
                <CalendarClock className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Next on the calendar (your local timezone)</span>
              </div>
              <h2 className="font-editorial text-2xl sm:text-3xl text-forest mt-1">
                Upcoming Fixtures
              </h2>
            </div>
            <Link
              to="/matches"
              className="inline-flex items-center gap-1.5 text-xs font-semibold text-forestMid hover:text-forest"
            >
              <span>Browse full schedule</span>
              <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
            </Link>
          </div>

          {upcomingMatches.length === 0 ? (
            <div className="bg-surface border border-hairline rounded-panel p-6 text-sm text-inkMuted shadow-editorial">
              No upcoming fixtures returned by the provider right now.
            </div>
          ) : (
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
              {upcomingMatches.slice(0, 3).map((m) => (
                <MatchCard key={m.matchId} match={m} />
              ))}
            </div>
          )}
        </section>
      )}

      {/* CrickBro Intelligence Preview */}
      <section ref={intelligenceSectionRef} className="space-y-5 scroll-reveal">
        <div className="flex flex-wrap items-end justify-between gap-3">
          <div>
            <div className="inline-flex items-center gap-1.5 text-xs font-semibold text-forestMid">
              <Sparkles className="h-3.5 w-3.5" aria-hidden="true" />
              <span>
                {usingSampleIntel
                  ? 'Sample Scenario Illustration'
                  : `Live Match Analysis · ${previewIntel.matchTitle}`}
              </span>
            </div>
            <h2 className="font-editorial text-2xl sm:text-3xl text-forest mt-1">
              How CrickBro Reads the Chase
            </h2>
          </div>
          <Link
            to="/intelligence"
            className="inline-flex items-center gap-1.5 text-xs font-semibold text-forestMid hover:text-forest"
          >
            <span>Open Intelligence Desk</span>
            <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
          </Link>
        </div>

        <div className="bg-surface border border-hairline rounded-panel p-6 sm:p-8 shadow-editorial grid grid-cols-1 lg:grid-cols-12 gap-8 items-center">
          <div className="lg:col-span-5 flex flex-col sm:flex-row items-center gap-6">
            <LiquidVessel
              percentage={previewIntel.winProbability.battingWinProbability}
              label="Batting Win Est."
              sublabel="Water-fill meter"
              tone="forest"
              size="lg"
            />
            <div className="space-y-2.5 text-center sm:text-left">
              <div className="inline-flex items-center gap-1.5 text-xs font-semibold px-2.5 py-0.5 rounded-full bg-pitchSoft text-forest">
                <span>
                  {usingSampleIntel ? 'Sample Demonstration' : 'Live Telemetry'}
                </span>
              </div>
              <h3 className="font-editorial text-xl text-forest">
                {usingSampleIntel
                  ? '30 runs needed from 18 balls.'
                  : previewIntel.matchTitle}
              </h3>
              <p className="text-xs text-inkMuted leading-relaxed">
                {previewIntel.tacticalExplanation}
              </p>
            </div>
          </div>

          <div className="lg:col-span-7 space-y-4">
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 tabular-nums">
              <div className="bg-paper border border-hairline rounded-card p-4">
                <div className="flex items-center gap-1 text-xs text-inkMuted">
                  <span>Key Over</span>
                  <BeginnerTooltip
                    term="Key Over"
                    explanation="The upcoming over with the highest projected impact on win probability."
                  />
                </div>
                <div className="text-2xl font-bold text-forest mt-1">
                  {previewIntel.keyOver ? `Over ${previewIntel.keyOver.overNumber}` : '—'}
                </div>
                <div className="text-xs text-inkMuted mt-0.5">
                  {previewIntel.keyOver?.projectedBowler ?? 'Analyzing'}
                </div>
              </div>

              <div className="bg-paper border border-hairline rounded-card p-4">
                <div className="flex items-center gap-1 text-xs text-inkMuted">
                  <span>Match Pressure</span>
                  <BeginnerTooltip term="Match Pressure" />
                </div>
                <div className="text-2xl font-bold text-cricketRed mt-1">
                  {previewIntel.winProbability.pressureIndex} / 100
                </div>
                <div className="text-xs text-inkMuted mt-0.5">
                  {previewIntel.winProbability.pressureIndex >= 60 ? 'High leverage' : 'Steady chase'}
                </div>
              </div>

              <div className="bg-paper border border-hairline rounded-card p-4">
                <div className="flex items-center gap-1 text-xs text-inkMuted">
                  <span>Bowling Quota</span>
                  <BeginnerTooltip term="Bowling Quota" />
                </div>
                <div className="text-2xl font-bold text-ink mt-1">
                  {previewIntel.predictedAllocations[0]?.probability ?? '—'}%
                </div>
                <div className="text-xs text-inkMuted mt-0.5">Top sequence likelihood</div>
              </div>
            </div>

            {previewIntel.predictedAllocations[0] && (
              <div className="bg-pitchSoft/50 border border-forest/15 rounded-card p-4 space-y-2">
                <div className="text-xs font-semibold text-forest">
                  Predicted Bowling Allocation
                </div>
                <div className="flex flex-wrap gap-2">
                  {previewIntel.predictedAllocations[0].assignments.map((a) => (
                    <span
                      key={a.overNumber}
                      className="text-xs px-3 py-1 rounded-control bg-surface border border-hairline text-ink tabular-nums"
                    >
                      Over {a.overNumber}: <strong className="text-forest">{a.bowler}</strong>
                    </span>
                  ))}
                </div>
                <p className="text-xs text-inkMuted">
                  {previewIntel.predictedAllocations[0].rationale}
                </p>
              </div>
            )}
          </div>
        </div>
      </section>

      {/* Historical Match Comparison Preview */}
      <section className="space-y-5 scroll-reveal">
        <div className="flex flex-wrap items-end justify-between gap-3">
          <div>
            <div className="inline-flex items-center gap-1.5 text-xs font-semibold text-amberClay">
              <History className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Archive Memory</span>
            </div>
            <h2 className="font-editorial text-2xl sm:text-3xl text-forest mt-1">
              Have teams chased a similar target before?
            </h2>
          </div>
          <Link
            to="/scenarios"
            className="inline-flex items-center gap-1.5 text-xs font-semibold text-forestMid hover:text-forest"
          >
            <Compass className="h-3.5 w-3.5" aria-hidden="true" />
            <span>Search Historical Situations</span>
          </Link>
        </div>

        <SimilarMatchesPanel data={previewHistory} isSample={!hasRealHistory} />
      </section>
    </div>
  );
}
