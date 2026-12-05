import type { ReactNode } from 'react';
import { RefreshCw } from 'lucide-react';
import { CricketBallIcon, GroundsmanIcon, UmpireSignalIcon } from './icons/CricketIcons';

export function LoadingSkeleton({
  rows = 3,
  message = 'Scanning floodlights and telemetry...',
}: {
  rows?: number;
  message?: string;
}) {
  return (
    <div
      className="cb-glass-card rounded-panel p-6 space-y-5"
      aria-live="polite"
    >
      <div className="flex items-center gap-3 text-sm text-floodlight-muted">
        <span className="inline-flex items-center justify-center w-6 h-6 rounded-full bg-leather/20 text-leather-bright">
          <CricketBallIcon className="w-4 h-4 cb-seam-spin" aria-hidden="true" />
        </span>
        <span className="font-mono text-xs">{message}</span>
      </div>
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
        {Array.from({ length: rows }).map((_, idx) => (
          <div
            key={idx}
            className="rounded-card border border-hairline bg-surface-raised/60 p-5 space-y-3"
          >
            <div className="h-3 w-24 rounded bg-floodlight/10" />
            <div className="h-4 w-3/4 rounded bg-floodlight/10" />
            <div className="h-4 w-2/3 rounded bg-floodlight/10" />
            <div className="h-3 w-1/2 rounded bg-floodlight/10" />
          </div>
        ))}
      </div>
    </div>
  );
}

export function EmptyState({
  title,
  description,
  action,
}: {
  title: string;
  description: string;
  action?: ReactNode;
}) {
  return (
    <div className="cb-glass-card rounded-panel p-8 sm:p-10 text-center flex flex-col items-center gap-3">
      <div className="w-16 h-16 rounded-full bg-surface-raised border border-hairline flex items-center justify-center text-floodlight-muted">
        <GroundsmanIcon className="w-11 h-11" aria-hidden="true" />
      </div>
      <h3 className="font-display text-2xl tracking-wide text-floodlight">{title}</h3>
      <p className="text-sm text-floodlight-muted max-w-md leading-relaxed">{description}</p>
      {action && <div className="pt-2">{action}</div>}
    </div>
  );
}

export function ErrorState({
  title = "DRS Review: Umpire's Call",
  message,
  onRetry,
  action,
}: {
  title?: string;
  message: string;
  onRetry?: () => void;
  action?: ReactNode;
}) {
  return (
    <div
      className="cb-glass-card rounded-panel border-leather/45 bg-leather-soft/45 p-6 flex flex-col sm:flex-row sm:items-center justify-between gap-4"
      role="alert"
    >
      <div className="flex items-start gap-3.5">
        <div className="w-10 h-10 rounded-control bg-leather/20 border border-leather/40 flex items-center justify-center text-leather-bright shrink-0">
          <UmpireSignalIcon className="w-6 h-6" aria-hidden="true" />
        </div>
        <div>
          <h2 className="font-display text-xl tracking-wide text-floodlight">{title}</h2>
          <p className="text-xs text-floodlight-muted mt-1 leading-relaxed">{message}</p>
        </div>
      </div>
      <div className="flex flex-wrap items-center gap-2 shrink-0">
        {onRetry && (
          <button
            type="button"
            onClick={onRetry}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-control text-xs font-semibold bg-leather text-floodlight hover:bg-leather-bright transition-colors"
          >
            <RefreshCw className="h-3.5 w-3.5" strokeWidth={1.5} aria-hidden="true" />
            <span>Retry</span>
          </button>
        )}
        {action}
      </div>
    </div>
  );
}
