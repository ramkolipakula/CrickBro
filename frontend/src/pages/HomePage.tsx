import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, Compass, Film, Flame, Play, Radio, TrendingUp } from 'lucide-react';
import { cricketApi } from '../api/client';
import { soundEngine } from '../audio/soundEngine';
import { MatchCard } from '../components/MatchCard';
import { LoadingSkeleton } from '../components/StateFeedback';
import { HorizontalRail } from '../components/tunnel/HorizontalRail';
import { MoviePosterMatchCard } from '../components/tunnel/MoviePosterMatchCard';
import { SplitLineText } from '../components/tunnel/SplitLineText';
import { TunnelHeroBackdrop } from '../components/tunnel/TunnelHeroBackdrop';
import {
  fetchWithSimulationFallback,
  MOCK_INTELLIGENCE_REPORT,
  MOCK_LIVE_DASHBOARD,
} from '../data/mockCricketData';
import {
  getTeamTint,
  TUNNEL_HIGHLIGHTS,
  TUNNEL_STORIES,
  TUNNEL_TRENDING_MOMENTS,
} from '../data/tunnelContent';
import { selectIsSimulatedFeed, useCrickBroStore } from '../store/useCrickBroStore';
import type { LiveDashboardResponse, TacticalIntelligenceReport } from '../types/cricket';

export function HomePage() {
  const [dashboard, setDashboard] = useState<LiveDashboardResponse | null>(null);
  const [liveIntel, setLiveIntel] = useState<TacticalIntelligenceReport | null>(null);
  const [loading, setLoading] = useState(true);

  const feedMode = useCrickBroStore((s) => s.feedMode);
  const isSimulated = useCrickBroStore(selectIsSimulatedFeed);
  const requestIntroReplay = useCrickBroStore((s) => s.requestIntroReplay);

  useEffect(() => {
    let active = true;
    setLoading(true);

    fetchWithSimulationFallback(
      () => cricketApi.getLiveDashboard(false),
      () => MOCK_LIVE_DASHBOARD
    )
      .then(async (dashRes) => {
        if (!active) return;
        const resolvedDash =
          dashRes.data.liveMatches.length > 0 ||
          dashRes.data.upcomingMatches.length > 0 ||
          dashRes.data.recentMatches.length > 0
            ? dashRes.data
            : MOCK_LIVE_DASHBOARD;

        setDashboard(resolvedDash);

        const targetMatch = resolvedDash.liveMatches[0] ?? resolvedDash.upcomingMatches[0];
        if (targetMatch) {
          const intelRes = await fetchWithSimulationFallback(
            () => cricketApi.getLiveIntelligence(targetMatch.matchId),
            () => MOCK_INTELLIGENCE_REPORT
          );
          if (active) setLiveIntel(intelRes.data);
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
    };
  }, [feedMode]);

  const liveMatches = dashboard?.liveMatches ?? [];
  const upcomingMatches = dashboard?.upcomingMatches ?? [];
  const recentMatches = dashboard?.recentMatches ?? [];
  const railMatches = [...liveMatches, ...upcomingMatches, ...recentMatches];

  const featuredMatch =
    liveMatches[0] ??
    upcomingMatches[0] ??
    recentMatches[0] ??
    MOCK_LIVE_DASHBOARD.liveMatches[0];

  const teamATint = getTeamTint(featuredMatch.teams[0]?.name ?? 'India');
  const teamBTint = getTeamTint(featuredMatch.teams[1]?.name ?? 'Australia');
  const battingWinProb = liveIntel?.winProbability.battingWinProbability ?? 58.4;

  return (
    <div className="space-y-14">
      {/* HERO — "The Tunnel" */}
      <section className="relative rounded-panel border border-hairline bg-night-pitch overflow-hidden shadow-editorial">
        <TunnelHeroBackdrop leftTint={teamATint} rightTint={teamBTint} />

        <div className="relative z-10 px-6 py-10 sm:px-10 sm:py-14 grid grid-cols-1 lg:grid-cols-12 gap-8 lg:gap-10 items-center">
          {/* Left Cinema Title Column */}
          <div className="lg:col-span-7 space-y-6">
            <div className="flex flex-wrap items-center gap-3">
              <span className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-surface-raised border border-hairline text-xs font-mono text-floodlight-muted">
                <span className="h-1.5 w-1.5 rounded-full bg-leather-bright" aria-hidden="true" />
                <span>Scene 01 · The Tunnel</span>
              </span>

              <button
                type="button"
                onClick={() => {
                  void soundEngine.play('batClick');
                  requestIntroReplay();
                }}
                className="inline-flex items-center gap-1.5 text-xs font-medium text-floodlight-muted hover:text-floodlight underline underline-offset-4 transition-colors"
              >
                <Play className="w-3 h-3" strokeWidth={1.5} aria-hidden="true" />
                <span>Replay opening scene</span>
              </button>
            </div>

            <SplitLineText
              lines={['Under the lights,', 'legends are made.']}
              className="font-display text-5xl sm:text-7xl lg:text-[5.25rem] tracking-wide text-floodlight leading-[0.96]"
            />

            <p className="text-base sm:text-lg text-floodlight-muted max-w-xl leading-relaxed">
              The hush before the first delivery, the crack off the sweet spot, the pressure of 99 under four banks of floodlights. Feel every ball with live telemetry.
            </p>

            <div className="flex flex-wrap items-center gap-3 pt-1">
              <Link
                to={`/live/${featuredMatch.matchId}`}
                onClick={() => void soundEngine.play('batClick')}
                data-cursor="action"
                className="inline-flex items-center gap-2 px-5 py-3 rounded-control text-sm font-semibold bg-floodlight text-night-pitch hover:bg-white transition-colors shadow-rim"
              >
                <span>Enter Match Cockpit</span>
                <ArrowRight className="w-4 h-4" strokeWidth={1.5} aria-hidden="true" />
              </Link>
              <Link
                to="/matches"
                onClick={() => void soundEngine.play('leatherTap')}
                className="inline-flex items-center gap-2 px-5 py-3 rounded-control text-sm font-medium bg-surface-raised border border-hairline text-floodlight hover:border-floodlight/30 transition-colors"
              >
                <Compass className="w-4 h-4 text-telemetry" strokeWidth={1.5} aria-hidden="true" />
                <span>All Fixtures</span>
              </Link>
            </div>

            {/* Quiet Broadcast Telemetry Strip */}
            <div className="pt-2 flex flex-wrap items-center gap-6 text-xs font-mono text-floodlight-dim border-t border-hairline/70">
              <span className="tabular-nums">
                LIVE NOW <strong className="text-floodlight ml-1">{liveMatches.length}</strong>
              </span>
              <span className="tabular-nums">
                UPCOMING <strong className="text-floodlight ml-1">{upcomingMatches.length}</strong>
              </span>
              <span className="tabular-nums">
                PRESSURE INDEX{' '}
                <strong className="text-trophy ml-1">
                  {(liveIntel?.winProbability.pressureIndex ?? 82).toFixed(0)}/100
                </strong>
              </span>
            </div>
          </div>

          {/* Right Movie-Poster Match Card */}
          <div className="lg:col-span-5">
            {loading && !dashboard ? (
              <LoadingSkeleton rows={1} message="Preparing floodlights and match poster..." />
            ) : (
              <MoviePosterMatchCard
                match={featuredMatch}
                winProbBatting={battingWinProb}
                isSimulated={isSimulated || featuredMatch.dataSource === 'SIMULATED_FEED'}
              />
            )}
          </div>
        </div>
      </section>

      {/* RAIL 1: Live Now */}
      <HorizontalRail
        title="Live Now & Next Under Lights"
        subtitle="Real-time provider fixtures paired with automatic simulated match telemetry."
        ariaLabel="Live and upcoming cricket matches"
        action={
          <Link
            to="/matches"
            className="text-xs font-medium text-telemetry hover:text-floodlight inline-flex items-center gap-1 transition-colors"
          >
            <span>Full calendar</span>
            <ArrowRight className="w-3.5 h-3.5" strokeWidth={1.5} aria-hidden="true" />
          </Link>
        }
      >
        {railMatches.map((match) => (
          <div key={match.matchId} className="w-[300px] sm:w-[340px] shrink-0 snap-start">
            <MatchCard match={match} />
          </div>
        ))}
      </HorizontalRail>

      {/* RAIL 2: Highlights */}
      <HorizontalRail
        title="Highlights"
        subtitle="Key deliveries, clean strikes, and yorkers cut from tonight's action."
        ariaLabel="Match highlights"
        action={
          <span className="inline-flex items-center gap-1.5 text-xs font-mono text-floodlight-muted">
            <Film className="w-3.5 h-3.5 text-trophy" strokeWidth={1.5} aria-hidden="true" />
            <span>Reels preview</span>
          </span>
        }
      >
        {TUNNEL_HIGHLIGHTS.map((item) => {
          const accentClass =
            item.tone === 'gold'
              ? 'text-trophy border-trophy/30 bg-trophy-soft'
              : item.tone === 'crimson'
                ? 'text-leather-bright border-leather/40 bg-leather-soft'
                : item.tone === 'cyan'
                  ? 'text-telemetry border-telemetry/30 bg-telemetry-soft'
                  : 'text-turf-live border-turf-live/30 bg-turf/40';

          return (
            <Link
              key={item.id}
              to={item.to}
              onClick={() => void soundEngine.play('leatherTap')}
              className="cb-glass-card w-[275px] sm:w-[305px] shrink-0 snap-start rounded-card p-5 flex flex-col justify-between gap-4"
            >
              <div className="flex items-center justify-between gap-2">
                <span className={`font-mono text-[11px] px-2 py-0.5 rounded border ${accentClass}`}>
                  {item.overTag}
                </span>
                <span className="font-mono text-[11px] text-floodlight-dim">{item.matchLabel}</span>
              </div>
              <h3 className="font-display text-2xl tracking-wide text-floodlight leading-tight">
                {item.title}
              </h3>
              <div className="pt-3 border-t border-hairline flex items-center justify-between text-xs text-floodlight-muted">
                <span>{item.metric}</span>
                <Radio className="w-3.5 h-3.5 text-floodlight-dim" strokeWidth={1.5} aria-hidden="true" />
              </div>
            </Link>
          );
        })}
      </HorizontalRail>

      {/* RAIL 3: Trending Moments */}
      <HorizontalRail
        title="Trending Moments"
        subtitle="Pressure surges, projected key overs, and historical match ghosts."
        ariaLabel="Trending tactical moments"
        action={
          <Link
            to="/intelligence"
            className="text-xs font-medium text-telemetry hover:text-floodlight inline-flex items-center gap-1 transition-colors"
          >
            <span>Open War Room</span>
            <ArrowRight className="w-3.5 h-3.5" strokeWidth={1.5} aria-hidden="true" />
          </Link>
        }
      >
        {TUNNEL_TRENDING_MOMENTS.map((moment) => (
          <Link
            key={moment.id}
            to={moment.to}
            onClick={() => void soundEngine.play('leatherTap')}
            className="cb-glass-card w-[290px] sm:w-[330px] shrink-0 snap-start rounded-card p-5 flex flex-col justify-between gap-4"
          >
            <div className="flex items-center justify-between gap-2">
              <span className="inline-flex items-center gap-1.5 text-[11px] font-mono text-telemetry">
                <TrendingUp className="w-3.5 h-3.5" strokeWidth={1.5} aria-hidden="true" />
                <span>{moment.swingLabel}</span>
              </span>
              <Flame className="w-3.5 h-3.5 text-trophy" strokeWidth={1.5} aria-hidden="true" />
            </div>
            <div className="space-y-1.5">
              <h3 className="font-sans text-base font-semibold text-floodlight leading-snug">
                {moment.headline}
              </h3>
              <p className="text-xs text-floodlight-muted leading-relaxed">{moment.context}</p>
            </div>
            <div className="text-xs font-medium text-floodlight-muted inline-flex items-center gap-1">
              <span>Inspect scenario</span>
              <ArrowRight className="w-3.5 h-3.5" strokeWidth={1.5} aria-hidden="true" />
            </div>
          </Link>
        ))}
      </HorizontalRail>

      {/* RAIL 4: Stories */}
      <HorizontalRail
        title="Stories"
        subtitle="Film chapters from the crease — tension, tactical chess, and archive ghosts."
        ariaLabel="Cricket cinema stories"
      >
        {TUNNEL_STORIES.map((story) => (
          <Link
            key={story.id}
            to={story.to}
            onClick={() => void soundEngine.play('leatherTap')}
            className="cb-glass-card w-[300px] sm:w-[360px] shrink-0 snap-start rounded-card p-6 flex flex-col justify-between gap-4"
          >
            <div className="flex items-center justify-between text-[11px] font-mono text-floodlight-dim">
              <span className="text-trophy">{story.chapter}</span>
              <span>{story.readTime}</span>
            </div>
            <div className="space-y-2">
              <h3 className="font-display text-2xl tracking-wide text-floodlight leading-tight">
                {story.title}
              </h3>
              <p className="text-xs text-floodlight-muted leading-relaxed">{story.excerpt}</p>
            </div>
            <div className="pt-2 border-t border-hairline flex items-center justify-between text-xs text-floodlight">
              <span>Read chapter</span>
              <ArrowRight className="w-3.5 h-3.5 text-floodlight-muted" strokeWidth={1.5} aria-hidden="true" />
            </div>
          </Link>
        ))}
      </HorizontalRail>
    </div>
  );
}
