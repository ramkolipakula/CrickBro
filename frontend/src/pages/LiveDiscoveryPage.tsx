import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  AlertTriangle,
  CalendarClock,
  Compass,
  Radio,
  RefreshCw,
  SlidersHorizontal,
  Trophy,
} from 'lucide-react';
import { cricketApi } from '../api/client';
import { formatLocalTime, MatchCard } from '../components/MatchCard';
import { EmptyState, ErrorState, LoadingSkeleton } from '../components/StateFeedback';
import { MOCK_LIVE_DASHBOARD } from '../data/mockCricketData';
import { selectIsSimulatedFeed, useCrickBroStore } from '../store/useCrickBroStore';
import type {
  DiscoveryCategory,
  LiveDashboardResponse,
  MatchFormat,
  NormalizedMatchSummary,
} from '../types/cricket';

export function LiveDiscoveryPage() {
  const [dashboard, setDashboard] = useState<LiveDashboardResponse | null>(null);
  const [categoryFilter, setCategoryFilter] = useState<'ALL' | DiscoveryCategory>('ALL');
  const [formatFilter, setFormatFilter] = useState<'ALL' | MatchFormat>('ALL');
  const [seriesFilter, setSeriesFilter] = useState<string>('ALL');
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const feedMode = useCrickBroStore((s) => s.feedMode);
  const isSimulated = useCrickBroStore(selectIsSimulatedFeed);
  const reportBackendStatus = useCrickBroStore((s) => s.reportBackendStatus);

  const loadDashboard = useCallback(async (forceRefresh = false) => {
    if (forceRefresh) setRefreshing(true);
    else setLoading(true);
    setError(null);

    if (feedMode === 'SIMULATED') {
      setDashboard(MOCK_LIVE_DASHBOARD);
      setLoading(false);
      setRefreshing(false);
      return;
    }

    try {
      const data = await cricketApi.getLiveDashboard(forceRefresh);
      reportBackendStatus(true);
      setDashboard(data);
    } catch {
      reportBackendStatus(false);
      setDashboard(MOCK_LIVE_DASHBOARD);
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, [feedMode, reportBackendStatus]);

  useEffect(() => {
    void loadDashboard(false);
  }, [loadDashboard]);

  const competitions = useMemo(() => {
    if (!dashboard) return [];
    const all = [
      ...dashboard.liveMatches,
      ...dashboard.upcomingMatches,
      ...dashboard.recentMatches,
    ];
    return Array.from(new Set(all.map((m) => m.seriesName).filter(Boolean))).sort();
  }, [dashboard]);

  const applyFilters = (list: NormalizedMatchSummary[]) =>
    list.filter((m) => {
      if (formatFilter !== 'ALL' && m.format !== formatFilter) return false;
      if (seriesFilter !== 'ALL' && m.seriesName !== seriesFilter) return false;
      return true;
    });

  const liveMatches = dashboard ? applyFilters(dashboard.liveMatches) : [];
  const upcomingMatches = dashboard ? applyFilters(dashboard.upcomingMatches) : [];
  const recentMatches = dashboard ? applyFilters(dashboard.recentMatches) : [];

  const showLive = categoryFilter === 'ALL' || categoryFilter === 'LIVE';
  const showUpcoming = categoryFilter === 'ALL' || categoryFilter === 'UPCOMING';
  const showCompleted = categoryFilter === 'ALL' || categoryFilter === 'COMPLETED';

  return (
    <div className="space-y-7">
      {/* Header */}
      <div className="flex flex-col md:flex-row md:items-end justify-between gap-4 border-b border-hairline pb-6">
        <div>
          <div className="text-xs font-semibold text-forestMid">Live Match Discovery</div>
          <h1 className="font-editorial text-3xl sm:text-4xl text-forest mt-1">
            Matches Across the Cricketing Calendar
          </h1>
          <p className="text-sm text-inkMuted mt-1 max-w-2xl">
            Real-time match discovery, upcoming fixtures in your local timezone, and completed scorecards connected to CrickBro Intelligence.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            disabled={refreshing}
            onClick={() => void loadDashboard(true)}
            className="inline-flex items-center gap-2 px-3.5 py-2 rounded-control text-xs font-semibold bg-forest text-paper hover:bg-forestMid disabled:opacity-50 transition-colors"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${refreshing ? 'animate-spin' : ''}`} aria-hidden="true" />
            <span>Refresh Feed</span>
          </button>
          <Link
            to="/scenarios"
            className="inline-flex items-center gap-2 px-3.5 py-2 rounded-control text-xs font-medium bg-surface border border-hairline text-ink hover:border-forestMid"
          >
            <Compass className="h-3.5 w-3.5 text-forestMid" aria-hidden="true" />
            <span>Scenario Search</span>
          </Link>
          <Link
            to="/simulation"
            className="inline-flex items-center gap-2 px-3.5 py-2 rounded-control text-xs font-medium bg-surface border border-hairline text-ink hover:border-forestMid"
          >
            <SlidersHorizontal className="h-3.5 w-3.5 text-amberClay" aria-hidden="true" />
            <span>Match Lab</span>
          </Link>
        </div>
      </div>

      {/* Freshness & Provider Telemetry */}
      {dashboard && (
        <div className="bg-surface border border-hairline rounded-card px-4 py-3 flex flex-wrap items-center justify-between gap-3 text-xs shadow-editorial">
          <div className="flex flex-wrap items-center gap-3">
            <span className="text-inkMuted">
              Provider: <strong className="text-ink">{dashboard.providerName}</strong>
            </span>
            <span
              className={`font-semibold px-2.5 py-0.5 rounded-full border ${
                dashboard.freshnessStatus === 'FRESH'
                  ? 'bg-pitchSoft text-forest border-forest/25'
                  : dashboard.freshnessStatus === 'UNCONFIGURED'
                  ? 'bg-amberClaySoft text-amberClay border-amberClay/30'
                  : 'bg-cricketRedSoft text-cricketRed border-cricketRed/30'
              }`}
              data-testid="freshness-badge"
            >
              {dashboard.freshnessStatus}
            </span>
            {dashboard.lastUpdatedAt && (
              <span className="text-inkMuted tabular-nums">
                Updated: {formatLocalTime(dashboard.lastUpdatedAt)}
              </span>
            )}
          </div>
          {dashboard.hitsToday !== null && dashboard.hitsLimit !== null && (
            <span className="text-inkMuted font-mono tabular-nums">
              Provider Quota: {dashboard.hitsToday} / {dashboard.hitsLimit} hits
            </span>
          )}
        </div>
      )}

      {/* Unconfigured or Warning Banner */}
      {dashboard && !dashboard.configured && (
        <div
          className="bg-amberClaySoft/70 border border-amberClay/35 rounded-panel p-5 space-y-2"
          data-testid="unconfigured-banner"
        >
          <div className="flex items-center gap-2 text-ink font-semibold text-sm">
            <AlertTriangle className="h-4 w-4 text-amberClay shrink-0" aria-hidden="true" />
            <span>Live Cricket Data Provider Not Configured</span>
          </div>
          <p className="text-xs text-inkMuted leading-relaxed">{dashboard.providerNotice}</p>
          <p className="text-xs text-ink pt-1">
            You can still inspect{' '}
            <Link to="/scenarios" className="text-forest font-semibold underline underline-offset-2">
              Historical Scenario Search
            </Link>
            , run{' '}
            <Link to="/replay" className="text-forest font-semibold underline underline-offset-2">
              Historical Cricsheet Replay
            </Link>
            , or test custom situations in{' '}
            <Link to="/simulation" className="text-forest font-semibold underline underline-offset-2">
              Match Lab
            </Link>
            .
          </p>
        </div>
      )}

      {dashboard?.configured && dashboard.providerNotice && (
        <div className="bg-amberClaySoft/70 border border-amberClay/35 rounded-card px-4 py-3 text-xs text-ink flex items-center justify-between gap-2">
          <span>{dashboard.providerNotice}</span>
          {isSimulated && (
            <span className="font-mono text-[11px] text-trophy shrink-0">Simulated feed</span>
          )}
        </div>
      )}

      {/* Category, Format & Competition Filters */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-2" role="tablist" aria-label="Match status filter">
          {(
            [
              { key: 'ALL', label: 'All Fixtures' },
              { key: 'LIVE', label: `Live (${liveMatches.length})` },
              { key: 'UPCOMING', label: `Upcoming (${upcomingMatches.length})` },
              { key: 'COMPLETED', label: `Completed (${recentMatches.length})` },
            ] as const
          ).map((cat) => (
            <button
              key={cat.key}
              type="button"
              role="tab"
              aria-selected={categoryFilter === cat.key}
              onClick={() => setCategoryFilter(cat.key)}
              className={`px-3.5 py-1.5 rounded-full text-xs font-semibold border transition-colors ${
                categoryFilter === cat.key
                  ? 'bg-forest text-paper border-forest'
                  : 'bg-surface text-inkMuted border-hairline hover:text-ink'
              }`}
            >
              {cat.label}
            </button>
          ))}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {(['ALL', 'T20', 'ODI', 'TEST'] as const).map((fmt) => (
            <button
              key={fmt}
              type="button"
              onClick={() => setFormatFilter(fmt)}
              className={`px-3 py-1.5 rounded-control text-xs font-semibold border transition-colors ${
                formatFilter === fmt
                  ? 'bg-pitchSoft text-forest border-forest/30'
                  : 'bg-surface text-inkMuted border-hairline hover:text-ink'
              }`}
            >
              {fmt}
            </button>
          ))}

          {competitions.length > 0 && (
            <select
              aria-label="Filter by competition"
              value={seriesFilter}
              onChange={(e) => setSeriesFilter(e.target.value)}
              className="px-3 py-1.5 rounded-control bg-surface border border-hairline text-xs text-ink max-w-[200px]"
            >
              <option value="ALL">All Competitions</option>
              {competitions.map((series) => (
                <option key={series} value={series}>
                  {series}
                </option>
              ))}
            </select>
          )}
        </div>
      </div>

      {/* Match Lists */}
      {loading ? (
        <LoadingSkeleton rows={6} message="Loading live and upcoming fixtures from CrickBro backend..." />
      ) : error ? (
        <ErrorState
          title="Unable to load live fixtures"
          message={error}
          onRetry={() => void loadDashboard(true)}
        />
      ) : dashboard?.configured ? (
        <div className="space-y-10">
          {showLive && (
            <section className="space-y-4">
              <div className="flex items-center gap-2">
                <Radio className="h-4 w-4 text-cricketRed" aria-hidden="true" />
                <h2 className="font-editorial text-2xl text-forest">
                  Live Matches ({liveMatches.length})
                </h2>
              </div>
              {liveMatches.length === 0 ? (
                <EmptyState
                  title="No live matches match this filter"
                  description="Switch formats or check Upcoming and Completed tabs to inspect scheduled fixtures."
                />
              ) : (
                <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
                  {liveMatches.map((m) => (
                    <MatchCard key={m.matchId} match={m} />
                  ))}
                </div>
              )}
            </section>
          )}

          {showUpcoming && (
            <section className="space-y-4">
              <div className="flex items-center gap-2">
                <CalendarClock className="h-4 w-4 text-forestMid" aria-hidden="true" />
                <h2 className="font-editorial text-2xl text-forest">
                  Upcoming Matches ({upcomingMatches.length})
                </h2>
              </div>
              {upcomingMatches.length === 0 ? (
                <div className="bg-surface border border-hairline rounded-panel p-6 text-xs text-inkMuted">
                  No upcoming fixtures returned by the provider for this filter.
                </div>
              ) : (
                <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
                  {upcomingMatches.map((m) => (
                    <MatchCard key={m.matchId} match={m} />
                  ))}
                </div>
              )}
            </section>
          )}

          {showCompleted && (
            <section className="space-y-4">
              <div className="flex items-center gap-2">
                <Trophy className="h-4 w-4 text-amberClay" aria-hidden="true" />
                <h2 className="font-editorial text-2xl text-forest">
                  Recently Completed ({recentMatches.length})
                </h2>
              </div>
              {recentMatches.length === 0 ? (
                <div className="bg-surface border border-hairline rounded-panel p-6 text-xs text-inkMuted">
                  No recently completed matches returned for this filter.
                </div>
              ) : (
                <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
                  {recentMatches.map((m) => (
                    <MatchCard key={m.matchId} match={m} />
                  ))}
                </div>
              )}
            </section>
          )}
        </div>
      ) : null}
    </div>
  );
}
