import { useEffect, useState } from 'react';
import { Link, NavLink, useNavigate } from 'react-router-dom';
import { Menu, Play, Search, SlidersHorizontal, Volume2, VolumeX, X } from 'lucide-react';
import { cricketApi } from '../api/client';
import { soundEngine } from '../audio/soundEngine';
import {
  fetchWithSimulationFallback,
  MOCK_LIVE_DASHBOARD,
  MOCK_LOCAL_MATCHES,
} from '../data/mockCricketData';
import { selectIsSimulatedFeed, useCrickBroStore } from '../store/useCrickBroStore';
import type { MatchSummaryResponse, NormalizedMatchSummary } from '../types/cricket';
import { CricketBallIcon } from './icons/CricketIcons';
import { StumpToggle } from './StumpToggle';

const primaryNav = [
  { to: '/', label: 'The Tunnel', end: true },
  { to: '/matches', label: 'Matches', end: false },
  { to: '/intelligence', label: 'War Room', end: false },
  { to: '/reels', label: 'Reels', end: false },
  { to: '/bro-zone', label: 'Bro Zone', end: false },
];

export function Navbar() {
  const navigate = useNavigate();
  const [mobileOpen, setMobileOpen] = useState(false);
  const [searchOpen, setSearchOpen] = useState(false);
  const [query, setQuery] = useState('');
  const [liveResults, setLiveResults] = useState<NormalizedMatchSummary[]>([]);
  const [archiveResults, setArchiveResults] = useState<MatchSummaryResponse[]>([]);
  const [searching, setSearching] = useState(false);

  const isMuted = useCrickBroStore((s) => s.isMuted);
  const toggleMute = useCrickBroStore((s) => s.toggleMute);
  const isSimulated = useCrickBroStore(selectIsSimulatedFeed);
  const feedMode = useCrickBroStore((s) => s.feedMode);
  const toggleSimulatedFeed = useCrickBroStore((s) => s.toggleSimulatedFeed);
  const requestIntroReplay = useCrickBroStore((s) => s.requestIntroReplay);

  useEffect(() => {
    if (!searchOpen) return;
    let active = true;
    setSearching(true);
    Promise.all([
      fetchWithSimulationFallback(() => cricketApi.getLiveDashboard(false), () => MOCK_LIVE_DASHBOARD),
      fetchWithSimulationFallback(() => cricketApi.listMatches(), () => MOCK_LOCAL_MATCHES),
    ])
      .then(([dashRes, localRes]) => {
        if (!active) return;
        setLiveResults([
          ...dashRes.data.liveMatches,
          ...dashRes.data.upcomingMatches,
          ...dashRes.data.recentMatches,
        ]);
        setArchiveResults(localRes.data);
      })
      .finally(() => {
        if (active) setSearching(false);
      });
    return () => {
      active = false;
    };
  }, [searchOpen]);

  useEffect(() => {
    if (!searchOpen) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setSearchOpen(false);
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [searchOpen]);

  const trimmed = query.trim().toLowerCase();
  const filteredLive = liveResults
    .filter(
      (m) =>
        !trimmed ||
        m.name.toLowerCase().includes(trimmed) ||
        m.seriesName.toLowerCase().includes(trimmed) ||
        (m.venue ?? '').toLowerCase().includes(trimmed)
    )
    .slice(0, 6);

  const filteredArchive = archiveResults
    .filter(
      (m) =>
        !trimmed ||
        `${m.teamA} vs ${m.teamB}`.toLowerCase().includes(trimmed) ||
        (m.venue ?? '').toLowerCase().includes(trimmed)
    )
    .slice(0, 5);

  return (
    <>
      <header className="sticky top-0 z-30 bg-night-pitch/85 backdrop-blur-md border-b border-hairline">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 h-16 flex items-center justify-between gap-3">
          {/* Brand Logo */}
          <Link
            to="/"
            onClick={() => void soundEngine.play('leatherTap')}
            className="flex items-center gap-2.5 shrink-0 group"
          >
            <span
              className="h-8 w-8 rounded-full bg-leather/95 border border-floodlight/20 flex items-center justify-center text-floodlight shadow-rim"
              aria-hidden="true"
            >
              <CricketBallIcon className="w-4 h-4" />
            </span>
            <div className="flex items-baseline gap-2">
              <span className="font-display text-2xl tracking-wider text-floodlight leading-none">
                CRICKBRO
              </span>
              <span className="hidden lg:inline text-[11px] font-medium text-floodlight-muted">
                Feel Every Ball.
              </span>
            </div>
          </Link>

          {/* Desktop Navigation */}
          <nav className="hidden md:flex items-center gap-1" aria-label="Primary">
            {primaryNav.map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                end={item.end}
                onClick={() => void soundEngine.play('leatherTap')}
                className={({ isActive }) =>
                  `relative px-3.5 py-2 text-sm font-medium transition-colors duration-200 ease-cinematic rounded-control ${
                    isActive
                      ? 'text-floodlight bg-surface-raised shadow-rim'
                      : 'text-floodlight-muted hover:text-floodlight hover:bg-surface-card'
                  }`
                }
              >
                {({ isActive }) => (
                  <>
                    <span>{item.label}</span>
                    {isActive && (
                      <span
                        className="absolute inset-x-3.5 -bottom-[13px] h-[2px] bg-leather-bright rounded-full"
                        aria-hidden="true"
                      />
                    )}
                  </>
                )}
              </NavLink>
            ))}
          </nav>

          {/* Right Broadcast Controls */}
          <div className="flex items-center gap-2 shrink-0">
            {/* Simulated Feed Status & Toggle */}
            <div className="hidden sm:flex items-center gap-2">
              {isSimulated && (
                <span
                  data-testid="simulated-feed-badge"
                  className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-control text-[11px] font-mono bg-trophy-soft border border-trophy/35 text-trophy"
                  title="Showing typed simulated cricket telemetry"
                >
                  <span className="h-1.5 w-1.5 rounded-full bg-trophy" aria-hidden="true" />
                  <span>Simulated feed</span>
                </span>
              )}
              <StumpToggle
                checked={feedMode === 'SIMULATED'}
                onToggle={toggleSimulatedFeed}
                label="Toggle simulated match feed"
                activeLabel="Sim"
                inactiveLabel="Auto"
              />
            </div>

            {/* Always-Visible Sound Toggle */}
            <button
              type="button"
              onClick={() => {
                soundEngine.unlock();
                toggleMute();
                if (isMuted) {
                  setTimeout(() => void soundEngine.play('batClick'), 10);
                }
              }}
              aria-label={isMuted ? 'Unmute stadium sound' : 'Mute stadium sound'}
              aria-pressed={!isMuted}
              className={`inline-flex items-center justify-center w-9 h-9 rounded-control border transition-colors duration-200 ${
                isMuted
                  ? 'bg-surface-card border-hairline text-floodlight-muted hover:text-floodlight'
                  : 'bg-turf/60 border-telemetry/40 text-telemetry shadow-rim'
              }`}
            >
              {isMuted ? (
                <VolumeX className="h-4 w-4" strokeWidth={1.5} aria-hidden="true" />
              ) : (
                <Volume2 className="h-4 w-4" strokeWidth={1.5} aria-hidden="true" />
              )}
            </button>

            {/* Replay Intro Hook (wired to Phase 2 Opening Scene) */}
            <button
              type="button"
              onClick={() => {
                void soundEngine.play('batClick');
                requestIntroReplay();
                navigate('/');
              }}
              title="Replay opening tunnel scene"
              aria-label="Replay opening scene"
              className="hidden lg:inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-control text-xs font-medium bg-surface-card border border-hairline text-floodlight-muted hover:text-floodlight hover:border-floodlight/25 transition-colors"
            >
              <Play className="h-3.5 w-3.5" strokeWidth={1.5} aria-hidden="true" />
              <span>Intro</span>
            </button>

            <button
              type="button"
              onClick={() => {
                void soundEngine.play('leatherTap');
                setSearchOpen(true);
              }}
              aria-label="Search matches"
              className="inline-flex items-center gap-2 px-3 py-1.5 rounded-control text-xs font-medium bg-surface-card border border-hairline text-floodlight-muted hover:text-floodlight hover:border-floodlight/25 transition-colors"
            >
              <Search className="h-4 w-4" strokeWidth={1.5} aria-hidden="true" />
              <span className="hidden sm:inline">Search</span>
            </button>

            <NavLink
              to="/simulation"
              onClick={() => void soundEngine.play('leatherTap')}
              className={({ isActive }) =>
                `hidden sm:inline-flex items-center gap-1.5 px-3 py-1.5 rounded-control text-xs font-medium border transition-colors ${
                  isActive
                    ? 'bg-floodlight text-night-pitch border-floodlight'
                    : 'bg-surface-card border-hairline text-floodlight hover:border-floodlight/25'
                }`
              }
            >
              <SlidersHorizontal className="h-3.5 w-3.5" strokeWidth={1.5} aria-hidden="true" />
              <span>Match Lab</span>
            </NavLink>

            <button
              type="button"
              onClick={() => setMobileOpen((v) => !v)}
              aria-label={mobileOpen ? 'Close navigation menu' : 'Open navigation menu'}
              aria-expanded={mobileOpen}
              className="md:hidden inline-flex items-center justify-center w-10 h-10 rounded-control bg-surface-card border border-hairline text-floodlight"
            >
              {mobileOpen ? (
                <X className="h-4 w-4" strokeWidth={1.5} aria-hidden="true" />
              ) : (
                <Menu className="h-4 w-4" strokeWidth={1.5} aria-hidden="true" />
              )}
            </button>
          </div>
        </div>

        {/* Mobile Drawer */}
        {mobileOpen && (
          <nav
            className="md:hidden border-t border-hairline bg-surface-card px-4 py-3 space-y-1.5 shadow-editorial"
            aria-label="Mobile navigation"
          >
            <div className="flex items-center justify-between pb-2 mb-1 border-b border-hairline">
              {isSimulated ? (
                <span className="text-[11px] font-mono text-trophy">Simulated feed</span>
              ) : (
                <span className="text-[11px] font-mono text-turf-live">Live API feed</span>
              )}
              <StumpToggle
                checked={feedMode === 'SIMULATED'}
                onToggle={toggleSimulatedFeed}
                label="Toggle simulated match feed"
                activeLabel="Simulated"
                inactiveLabel="Auto"
              />
            </div>
            {[...primaryNav, { to: '/simulation', label: 'Match Lab & Replay', end: false }].map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                end={item.end}
                onClick={() => {
                  void soundEngine.play('leatherTap');
                  setMobileOpen(false);
                }}
                className={({ isActive }) =>
                  `block px-3 py-2.5 rounded-control text-sm font-medium ${
                    isActive
                      ? 'bg-surface-raised text-floodlight border border-hairline'
                      : 'text-floodlight-muted hover:text-floodlight hover:bg-surface-raised/50'
                  }`
                }
              >
                {item.label}
              </NavLink>
            ))}
          </nav>
        )}
      </header>

      {/* Match Search Modal */}
      {searchOpen && (
        <div
          className="fixed inset-0 z-50 bg-night-pitch/75 backdrop-blur-sm flex items-start justify-center pt-16 px-4"
          role="dialog"
          aria-modal="true"
          aria-label="Search live and archived matches"
          onClick={() => setSearchOpen(false)}
        >
          <div
            className="w-full max-w-xl cb-glass-card rounded-panel shadow-cardHover overflow-hidden"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center gap-3 px-4 py-3 border-b border-hairline">
              <Search className="h-4 w-4 text-floodlight-muted shrink-0" strokeWidth={1.5} aria-hidden="true" />
              <input
                type="search"
                autoFocus
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="Search teams, series, or stadiums"
                className="w-full bg-transparent text-sm text-floodlight placeholder:text-floodlight-dim focus:outline-none"
              />
              <button
                type="button"
                onClick={() => setSearchOpen(false)}
                aria-label="Close search"
                className="p-1.5 text-floodlight-muted hover:text-floodlight rounded-control"
              >
                <X className="h-4 w-4" strokeWidth={1.5} aria-hidden="true" />
              </button>
            </div>

            <div className="max-h-96 overflow-y-auto p-4 space-y-4">
              {searching ? (
                <p className="text-xs font-mono text-floodlight-muted">Scanning fixtures and local archive...</p>
              ) : (
                <>
                  <div>
                    <div className="text-xs font-medium text-floodlight-muted mb-2">
                      Live & scheduled fixtures ({filteredLive.length})
                    </div>
                    {filteredLive.length === 0 ? (
                      <p className="text-xs text-floodlight-dim">No live or scheduled fixtures matched.</p>
                    ) : (
                      <div className="space-y-1.5">
                        {filteredLive.map((m) => (
                          <button
                            key={m.matchId}
                            type="button"
                            onClick={() => {
                              void soundEngine.play('batClick');
                              setSearchOpen(false);
                              navigate(`/live/${m.matchId}`);
                            }}
                            className="w-full text-left px-3 py-2 rounded-control hover:bg-surface-raised flex items-center justify-between gap-3 transition-colors"
                          >
                            <div className="min-w-0">
                              <div className="text-sm font-medium text-floodlight truncate">{m.name}</div>
                              <div className="text-xs text-floodlight-muted truncate">{m.seriesName}</div>
                            </div>
                            <span className="text-[11px] font-mono px-2 py-0.5 rounded bg-night-pitch border border-hairline text-telemetry shrink-0">
                              {m.category}
                            </span>
                          </button>
                        ))}
                      </div>
                    )}
                  </div>

                  <div>
                    <div className="text-xs font-medium text-floodlight-muted mb-2">
                      Archived & simulated matches ({filteredArchive.length})
                    </div>
                    {filteredArchive.length === 0 ? (
                      <p className="text-xs text-floodlight-dim">No archived matches matched.</p>
                    ) : (
                      <div className="space-y-1.5">
                        {filteredArchive.map((m) => (
                          <button
                            key={m.matchId}
                            type="button"
                            onClick={() => {
                              void soundEngine.play('batClick');
                              setSearchOpen(false);
                              navigate(`/matches/${m.matchId}`);
                            }}
                            className="w-full text-left px-3 py-2 rounded-control hover:bg-surface-raised flex items-center justify-between gap-3 transition-colors"
                          >
                            <div className="min-w-0">
                              <div className="text-sm font-medium text-floodlight truncate">
                                {m.teamA} vs {m.teamB}
                              </div>
                              <div className="text-xs text-floodlight-muted truncate">
                                {m.venue ?? 'Venue TBD'} {m.matchDate ? `· ${m.matchDate}` : ''}
                              </div>
                            </div>
                            <span className="text-[11px] font-mono px-2 py-0.5 rounded bg-night-pitch border border-hairline text-floodlight-muted shrink-0">
                              {m.status}
                            </span>
                          </button>
                        ))}
                      </div>
                    )}
                  </div>
                </>
              )}
            </div>
          </div>
        </div>
      )}
    </>
  );
}
