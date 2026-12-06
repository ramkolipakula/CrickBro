import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { Brain, RefreshCw } from 'lucide-react';
import { cricketApi } from '../api/client';
import { IntelligencePanel } from '../components/IntelligencePanel';
import { LoadingSkeleton } from '../components/StateFeedback';
import { BowlersRunUpRefresh } from '../components/warroom/BowlersRunUpRefresh';
import { HeadToHeadFightCard } from '../components/warroom/HeadToHeadFightCard';
import { SAMPLE_INTELLIGENCE_SCENARIO } from '../data/sampleScenario';
import type {
  MatchSummaryResponse,
  NormalizedMatchSummary,
  TacticalIntelligenceReport,
} from '../types/cricket';

type SelectedSource =
  | { type: 'SAMPLE' }
  | { type: 'LIVE'; matchId: string }
  | { type: 'LOCAL'; matchId: string };

export function IntelligencePage() {
  const [liveMatches, setLiveMatches] = useState<NormalizedMatchSummary[]>([]);
  const [localMatches, setLocalMatches] = useState<MatchSummaryResponse[]>([]);
  const [selected, setSelected] = useState<SelectedSource>({ type: 'SAMPLE' });
  const [report, setReport] = useState<TacticalIntelligenceReport>(SAMPLE_INTELLIGENCE_SCENARIO);
  const [loadingList, setLoadingList] = useState(true);
  const [loadingReport, setLoadingReport] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    setLoadingList(true);
    Promise.allSettled([cricketApi.getLiveDashboard(false), cricketApi.listMatches()])
      .then(([dashRes, localRes]) => {
        if (!active) return;
        const live = dashRes.status === 'fulfilled' ? dashRes.value.liveMatches : [];
        const local = localRes.status === 'fulfilled' ? localRes.value : [];
        setLiveMatches(live);
        setLocalMatches(local);

        if (live.length > 0) {
          setSelected({ type: 'LIVE', matchId: live[0].matchId });
        } else {
          const activeLocal = local.find((m) => m.status === 'IN_PROGRESS');
          if (activeLocal) {
            setSelected({ type: 'LOCAL', matchId: activeLocal.matchId });
          } else {
            setSelected({ type: 'SAMPLE' });
          }
        }
      })
      .finally(() => {
        if (active) setLoadingList(false);
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    if (selected.type === 'SAMPLE') {
      setReport(SAMPLE_INTELLIGENCE_SCENARIO);
      setError(null);
      return;
    }

    let active = true;
    setLoadingReport(true);
    setError(null);

    const req =
      selected.type === 'LIVE'
        ? cricketApi.getLiveIntelligence(selected.matchId)
        : cricketApi.getLocalIntelligence(selected.matchId);

    req
      .then((res) => {
        if (active) setReport(res);
      })
      .catch((err) => {
        if (active) {
          setError(err instanceof Error ? err.message : 'Unable to compute intelligence for selected match.');
        }
      })
      .finally(() => {
        if (active) setLoadingReport(false);
      });

    return () => {
      active = false;
    };
  }, [selected]);

  const selectValue =
    selected.type === 'SAMPLE' ? 'SAMPLE' : `${selected.type}:${selected.matchId}`;

  return (
    <div className="space-y-7">
      <div className="flex flex-col lg:flex-row lg:items-end justify-between gap-4 border-b border-hairline pb-6">
        <div className="space-y-1.5">
          <div className="inline-flex items-center gap-1.5 text-xs font-mono text-telemetry">
            <Brain className="h-4 w-4" strokeWidth={1.5} aria-hidden="true" />
            <span>THE WAR ROOM · TACTICAL COMMAND CENTER</span>
          </div>
          <h1 className="font-display text-4xl sm:text-5xl tracking-wide text-floodlight">
            Reading the Over Before It Is Bowled
          </h1>
          <p className="text-sm text-floodlight-muted max-w-2xl">
            Win probability, match pressure, bowling quota allocation, and head-to-head telemetry derived from observed match state.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <label htmlFor="intel-match-select" className="text-xs font-medium text-floodlight-muted">
            Analyze Match
          </label>
          <select
            id="intel-match-select"
            value={selectValue}
            onChange={(e) => {
              const val = e.target.value;
              if (val === 'SAMPLE') {
                setSelected({ type: 'SAMPLE' });
              } else {
                const [kind, id] = val.split(':');
                if (kind === 'LIVE') setSelected({ type: 'LIVE', matchId: id });
                if (kind === 'LOCAL') setSelected({ type: 'LOCAL', matchId: id });
              }
            }}
            className="px-3.5 py-2 rounded-control bg-surface-card border border-hairline text-xs font-medium text-floodlight min-w-[240px]"
          >
            {liveMatches.length > 0 && (
              <optgroup label="Live Provider Matches">
                {liveMatches.map((m) => (
                  <option key={m.matchId} value={`LIVE:${m.matchId}`}>
                    [LIVE] {m.name}
                  </option>
                ))}
              </optgroup>
            )}
            {localMatches.length > 0 && (
              <optgroup label="Simulated & Replayed Matches">
                {localMatches.map((m) => (
                  <option key={m.matchId} value={`LOCAL:${m.matchId}`}>
                    [{m.status}] {m.teamA} vs {m.teamB}
                  </option>
                ))}
              </optgroup>
            )}
            <optgroup label="Demonstration">
              <option value="SAMPLE">Sample Chase Scenario (160/5 chasing 190)</option>
            </optgroup>
          </select>

          <BowlersRunUpRefresh
            onRefresh={() => setSelected((s) => ({ ...s }))}
            label="Run-Up Refresh"
          />

          {selected.type !== 'SAMPLE' && (
            <button
              type="button"
              onClick={() => setSelected({ ...selected })}
              className="inline-flex items-center gap-1.5 px-3 py-2 rounded-control text-xs font-medium bg-surface-card border border-hairline text-floodlight hover:border-floodlight/30"
            >
              <RefreshCw className="h-3.5 w-3.5" strokeWidth={1.5} aria-hidden="true" />
              <span>Recalculate</span>
            </button>
          )}
        </div>
      </div>

      {/* Split-Screen Fight-Card Comparison */}
      <HeadToHeadFightCard />

      {selected.type === 'SAMPLE' && (
        <div className="bg-trophy-soft border border-trophy/35 rounded-card px-4 py-3 text-xs text-floodlight flex flex-wrap items-center justify-between gap-2">
          <span>
            <strong>Sample Demonstration Mode:</strong> Showing an illustrative 160/5 chase scenario because no live or local match is selected.
          </span>
          <Link to="/simulation" className="font-semibold text-telemetry underline underline-offset-2">
            Or score a custom match in Match Lab
          </Link>
        </div>
      )}

      {loadingList || loadingReport ? (
        <LoadingSkeleton rows={2} message="Running bowling allocation and win-probability projections..." />
      ) : error ? (
        <div className="bg-leather-soft border border-leather-bright/45 rounded-panel p-5 text-xs text-floodlight">
          {error}
        </div>
      ) : (
        <IntelligencePanel report={report} isSample={selected.type === 'SAMPLE'} />
      )}
    </div>
  );
}
