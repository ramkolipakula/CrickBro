import { useEffect, useState } from 'react';
import { Link, NavLink, useNavigate } from 'react-router-dom';
import { Menu, Search, SlidersHorizontal, X } from 'lucide-react';
import { cricketApi } from '../api/client';
import type { MatchSummaryResponse, NormalizedMatchSummary } from '../types/cricket';

const primaryNav = [
  { to: '/', label: 'Home', end: true },
  { to: '/matches', label: 'Matches', end: false },
  { to: '/intelligence', label: 'Intelligence', end: false },
  { to: '/scenarios', label: 'Historical Matches', end: false },
];

export function Navbar() {
  const navigate = useNavigate();
  const [mobileOpen, setMobileOpen] = useState(false);
  const [searchOpen, setSearchOpen] = useState(false);
  const [query, setQuery] = useState('');
  const [liveResults, setLiveResults] = useState<NormalizedMatchSummary[]>([]);
  const [archiveResults, setArchiveResults] = useState<MatchSummaryResponse[]>([]);
  const [searching, setSearching] = useState(false);

  useEffect(() => {
    if (!searchOpen) return;
    let active = true;
    setSearching(true);
    Promise.allSettled([cricketApi.getLiveDashboard(false), cricketApi.listMatches()])
      .then(([dashRes, localRes]) => {
        if (!active) return;
        if (dashRes.status === 'fulfilled') {
          setLiveResults([
            ...dashRes.value.liveMatches,
            ...dashRes.value.upcomingMatches,
            ...dashRes.value.recentMatches,
          ]);
        }
        if (localRes.status === 'fulfilled') {
          setArchiveResults(localRes.value);
        }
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
      <header className="sticky top-0 z-30 bg-paper/85 backdrop-blur-md border-b border-hairline">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 h-16 flex items-center justify-between gap-4">
          {/* Brand Logo */}
          <Link to="/" className="flex items-center gap-2.5 shrink-0 group">
            <span
              className="h-8 w-8 rounded-full bg-forest flex items-center justify-center shadow-sm"
              aria-hidden="true"
            >
              <svg viewBox="0 0 24 24" className="h-4.5 w-4.5 w-5 h-5">
                <circle cx="12" cy="12" r="8" fill="#B64035" />
                <path
                  d="M7.5 7.5 Q12 12 7.5 16.5 M16.5 7.5 Q12 12 16.5 16.5"
                  stroke="#F7F5EE"
                  strokeWidth="1.4"
                  strokeDasharray="2 1.5"
                  fill="none"
                />
              </svg>
            </span>
            <div className="flex items-baseline gap-2">
              <span className="font-editorial text-xl text-forest tracking-tight">CrickBro</span>
              <span className="hidden sm:inline text-[11px] font-medium text-inkMuted">
                The Art of the Match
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
                className={({ isActive }) =>
                  `relative px-3.5 py-2 text-sm font-medium transition-colors rounded-control ${
                    isActive
                      ? 'text-forest bg-pitchSoft/70'
                      : 'text-inkMuted hover:text-ink hover:bg-oat/70'
                  }`
                }
              >
                {({ isActive }) => (
                  <>
                    <span>{item.label}</span>
                    {isActive && (
                      <span
                        className="absolute inset-x-3.5 -bottom-[13px] h-[2px] bg-forest rounded-full"
                        aria-hidden="true"
                      />
                    )}
                  </>
                )}
              </NavLink>
            ))}
          </nav>

          {/* Right Controls: Search + Simulation Lab */}
          <div className="flex items-center gap-2 shrink-0">
            <button
              type="button"
              onClick={() => setSearchOpen(true)}
              aria-label="Search matches"
              className="inline-flex items-center gap-2 px-3 py-1.5 rounded-control text-xs font-medium bg-surface border border-hairline text-inkMuted hover:text-ink hover:border-forestMid transition-colors"
            >
              <Search className="h-3.5 w-3.5" aria-hidden="true" />
              <span className="hidden sm:inline">Search</span>
            </button>

            <NavLink
              to="/simulation"
              className={({ isActive }) =>
                `hidden sm:inline-flex items-center gap-1.5 px-3 py-1.5 rounded-control text-xs font-medium border transition-colors ${
                  isActive
                    ? 'bg-forest text-paper border-forest'
                    : 'bg-surface border-hairline text-ink hover:border-forestMid'
                }`
              }
            >
              <SlidersHorizontal className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Match Lab</span>
            </NavLink>

            <button
              type="button"
              onClick={() => setMobileOpen((v) => !v)}
              aria-label={mobileOpen ? 'Close navigation menu' : 'Open navigation menu'}
              aria-expanded={mobileOpen}
              className="md:hidden inline-flex items-center justify-center w-10 h-10 rounded-control bg-surface border border-hairline text-ink"
            >
              {mobileOpen ? <X className="h-4 w-4" aria-hidden="true" /> : <Menu className="h-4 w-4" aria-hidden="true" />}
            </button>
          </div>
        </div>

        {/* Mobile Drawer */}
        {mobileOpen && (
          <nav
            className="md:hidden border-t border-hairline bg-surface px-4 py-3 space-y-1 shadow-editorial"
            aria-label="Mobile navigation"
          >
            {[...primaryNav, { to: '/simulation', label: 'Match Lab & Replay', end: false }].map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                end={item.end}
                onClick={() => setMobileOpen(false)}
                className={({ isActive }) =>
                  `block px-3 py-2.5 rounded-control text-sm font-medium ${
                    isActive ? 'bg-pitchSoft text-forest' : 'text-ink hover:bg-paper'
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
          className="fixed inset-0 z-50 bg-ink/30 backdrop-blur-xs flex items-start justify-center pt-16 px-4"
          role="dialog"
          aria-modal="true"
          aria-label="Search live and archived matches"
          onClick={() => setSearchOpen(false)}
        >
          <div
            className="w-full max-w-xl bg-surface border border-hairline rounded-panel shadow-cardHover overflow-hidden"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center gap-3 px-4 py-3 border-b border-hairline">
              <Search className="h-4 w-4 text-inkMuted shrink-0" aria-hidden="true" />
              <input
                type="search"
                autoFocus
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="Search teams, tournaments, or venues"
                className="w-full bg-transparent text-sm text-ink placeholder:text-inkMuted focus:outline-none"
              />
              <button
                type="button"
                onClick={() => setSearchOpen(false)}
                aria-label="Close search"
                className="p-1 text-inkMuted hover:text-ink rounded"
              >
                <X className="h-4 w-4" aria-hidden="true" />
              </button>
            </div>

            <div className="max-h-96 overflow-y-auto p-4 space-y-4">
              {searching ? (
                <p className="text-xs text-inkMuted">Scanning fixtures and local archive...</p>
              ) : (
                <>
                  <div>
                    <div className="text-xs font-semibold text-inkMuted mb-2">
                      Live & Scheduled Fixtures ({filteredLive.length})
                    </div>
                    {filteredLive.length === 0 ? (
                      <p className="text-xs text-inkMuted">No live or scheduled fixtures matched.</p>
                    ) : (
                      <div className="space-y-1.5">
                        {filteredLive.map((m) => (
                          <button
                            key={m.matchId}
                            type="button"
                            onClick={() => {
                              setSearchOpen(false);
                              navigate(`/live/${m.matchId}`);
                            }}
                            className="w-full text-left px-3 py-2 rounded-control hover:bg-pitchSoft/60 flex items-center justify-between gap-3 transition-colors"
                          >
                            <div className="min-w-0">
                              <div className="text-sm font-medium text-ink truncate">{m.name}</div>
                              <div className="text-xs text-inkMuted truncate">{m.seriesName}</div>
                            </div>
                            <span className="text-[11px] font-mono px-2 py-0.5 rounded bg-paper border border-hairline text-forest shrink-0">
                              {m.category}
                            </span>
                          </button>
                        ))}
                      </div>
                    )}
                  </div>

                  <div>
                    <div className="text-xs font-semibold text-inkMuted mb-2">
                      Archived & Simulated Matches ({filteredArchive.length})
                    </div>
                    {filteredArchive.length === 0 ? (
                      <p className="text-xs text-inkMuted">No archived matches matched.</p>
                    ) : (
                      <div className="space-y-1.5">
                        {filteredArchive.map((m) => (
                          <button
                            key={m.matchId}
                            type="button"
                            onClick={() => {
                              setSearchOpen(false);
                              navigate(`/matches/${m.matchId}`);
                            }}
                            className="w-full text-left px-3 py-2 rounded-control hover:bg-pitchSoft/60 flex items-center justify-between gap-3 transition-colors"
                          >
                            <div className="min-w-0">
                              <div className="text-sm font-medium text-ink truncate">
                                {m.teamA} vs {m.teamB}
                              </div>
                              <div className="text-xs text-inkMuted truncate">
                                {m.venue ?? 'Venue TBD'} {m.matchDate ? `· ${m.matchDate}` : ''}
                              </div>
                            </div>
                            <span className="text-[11px] font-mono px-2 py-0.5 rounded bg-paper border border-hairline text-inkMuted shrink-0">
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
