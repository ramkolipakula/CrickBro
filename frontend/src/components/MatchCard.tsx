import { Link } from 'react-router-dom';
import { CalendarClock, CheckCircle2, MapPin, Radio } from 'lucide-react';
import type { NormalizedMatchSummary } from '../types/cricket';

export function formatLocalTime(isoUtc: string | null): string {
  if (!isoUtc) return 'Time TBD';
  const date = new Date(isoUtc);
  if (Number.isNaN(date.getTime())) return 'Time TBD';
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(date);
}

export function formatCountdown(isoUtc: string | null): string | null {
  if (!isoUtc) return null;
  const target = new Date(isoUtc).getTime();
  if (Number.isNaN(target)) return null;
  const diffMs = target - Date.now();
  if (diffMs <= 0) return 'Starting soon';
  const totalMins = Math.floor(diffMs / 60000);
  const days = Math.floor(totalMins / 1440);
  const hours = Math.floor((totalMins % 1440) / 60);
  const mins = totalMins % 60;
  if (days > 0) return `Starts in ${days}d ${hours}h`;
  if (hours > 0) return `Starts in ${hours}h ${mins}m`;
  return `Starts in ${mins}m`;
}

export function MatchCard({
  match,
  featured = false,
}: {
  match: NormalizedMatchSummary;
  featured?: boolean;
}) {
  const countdown = match.category === 'UPCOMING' ? formatCountdown(match.startTimeUtc) : null;

  return (
    <Link
      to={`/live/${match.matchId}`}
      className={`group block bg-surface border border-hairline rounded-card transition-[border-color,box-shadow,transform] duration-200 hover:border-forestMid hover:shadow-cardHover ${
        featured ? 'p-6 sm:p-7' : 'p-5'
      }`}
    >
      {/* Top editorial metadata strip */}
      <div className="flex items-start justify-between gap-3 pb-3 border-b border-hairline/80">
        <div className="min-w-0">
          <div className="flex flex-wrap items-center gap-2">
            {match.category === 'LIVE' && (
              <span className="inline-flex items-center gap-1.5 text-[11px] font-semibold px-2.5 py-0.5 rounded-full bg-cricketRedSoft text-cricketRed border border-cricketRed/25">
                <Radio className="h-3 w-3" aria-hidden="true" />
                <span>LIVE</span>
              </span>
            )}
            {match.category === 'UPCOMING' && (
              <span className="inline-flex items-center gap-1.5 text-[11px] font-semibold px-2.5 py-0.5 rounded-full bg-pitchSoft text-forest border border-forest/20">
                <CalendarClock className="h-3 w-3" aria-hidden="true" />
                <span>Upcoming</span>
              </span>
            )}
            {match.category === 'COMPLETED' && (
              <span className="inline-flex items-center gap-1.5 text-[11px] font-medium px-2.5 py-0.5 rounded-full bg-oat text-inkMuted border border-hairline">
                <CheckCircle2 className="h-3 w-3" aria-hidden="true" />
                <span>Completed</span>
              </span>
            )}
            <span className="text-[11px] font-mono font-medium px-2 py-0.5 rounded bg-paper border border-hairline text-ink">
              {match.format}
            </span>
          </div>
          <div className="text-xs text-inkMuted mt-2 truncate">{match.seriesName}</div>
        </div>

        {countdown && (
          <span className="inline-flex items-center gap-1 text-[11px] font-medium text-amberClay bg-amberClaySoft border border-amberClay/25 rounded-full px-2.5 py-1 shrink-0 tabular-nums">
            {countdown}
          </span>
        )}
      </div>

      {/* Teams & Scores */}
      <div className="py-4 space-y-3">
        {match.teams.map((t, idx) => {
          const teamScore =
            match.scores.find((s) => s.battingTeam.toLowerCase() === t.name.toLowerCase()) ??
            match.scores[idx];

          return (
            <div key={t.name} className="flex items-center justify-between gap-3">
              <div className="flex items-center gap-3 min-w-0">
                {t.logoUrl ? (
                  <img
                    src={t.logoUrl}
                    alt={`${t.name} logo`}
                    className="h-7 w-7 rounded-full object-cover bg-paper border border-hairline shrink-0"
                  />
                ) : (
                  <div className="h-7 w-7 rounded-full bg-pitchSoft border border-hairline flex items-center justify-center text-[11px] font-semibold text-forest shrink-0">
                    {t.shortName}
                  </div>
                )}
                <span
                  className={`font-semibold text-ink truncate group-hover:text-forest transition-colors ${
                    featured ? 'text-base' : 'text-sm'
                  }`}
                >
                  {t.name}
                </span>
              </div>
              {teamScore ? (
                <span
                  className={`font-bold text-ink tabular-nums shrink-0 ${
                    featured ? 'text-lg' : 'text-sm'
                  }`}
                >
                  {teamScore.runs}/{teamScore.wickets}{' '}
                  <span className="text-xs font-normal text-inkMuted">({teamScore.overs})</span>
                </span>
              ) : (
                <span className="text-xs text-inkMuted tabular-nums shrink-0">Yet to bat</span>
              )}
            </div>
          );
        })}
      </div>

      {/* Status & Venue footer */}
      <div className="pt-3 border-t border-hairline/80 space-y-1.5">
        <div
          className={`text-xs font-semibold ${
            match.category === 'LIVE' ? 'text-forest' : 'text-forestMid'
          }`}
        >
          {match.statusText}
        </div>
        <div className="flex flex-wrap items-center justify-between gap-2 text-[11px] text-inkMuted">
          <span className="inline-flex items-center gap-1 truncate">
            <MapPin className="h-3 w-3 shrink-0" aria-hidden="true" />
            <span className="truncate">{match.venue ?? 'Venue TBD'}</span>
          </span>
          <span className="tabular-nums shrink-0">{formatLocalTime(match.startTimeUtc)}</span>
        </div>
      </div>
    </Link>
  );
}
