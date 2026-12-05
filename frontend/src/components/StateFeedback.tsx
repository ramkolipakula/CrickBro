import type { ReactNode } from 'react';
import { AlertCircle, RefreshCw } from 'lucide-react';
import { AnalystCharacter } from './AnalystCharacter';

export function LoadingSkeleton({
  rows = 3,
  message = 'Loading match data from CrickBro...',
}: {
  rows?: number;
  message?: string;
}) {
  return (
    <div
      className="bg-surface border border-hairline rounded-panel p-6 space-y-4 shadow-editorial"
      aria-live="polite"
    >
      <div className="flex items-center gap-3 text-sm text-inkMuted">
        <div className="h-2.5 w-2.5 rounded-full bg-forestMid" aria-hidden="true" />
        <span>{message}</span>
      </div>
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
        {Array.from({ length: rows }).map((_, idx) => (
          <div
            key={idx}
            className="rounded-card border border-hairline bg-paper/70 p-5 space-y-3"
          >
            <div className="h-3 w-24 rounded bg-hairline" />
            <div className="h-4 w-3/4 rounded bg-hairline" />
            <div className="h-4 w-2/3 rounded bg-hairline" />
            <div className="h-3 w-1/2 rounded bg-hairline" />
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
    <div className="bg-surface border border-hairline rounded-panel p-8 sm:p-10 text-center flex flex-col items-center gap-3 shadow-editorial">
      <AnalystCharacter variant="empty" />
      <h3 className="font-editorial text-xl text-forest">{title}</h3>
      <p className="text-sm text-inkMuted max-w-md leading-relaxed">{description}</p>
      {action && <div className="pt-2">{action}</div>}
    </div>
  );
}

export function ErrorState({
  title = 'Unable to load match data',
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
      className="bg-cricketRedSoft/60 border border-cricketRed/35 rounded-panel p-6 flex flex-col sm:flex-row sm:items-center justify-between gap-4"
      role="alert"
    >
      <div className="flex items-start gap-3">
        <AlertCircle className="h-5 w-5 text-cricketRed shrink-0 mt-0.5" aria-hidden="true" />
        <div>
          <h2 className="text-base font-semibold text-ink">{title}</h2>
          <p className="text-xs text-inkMuted mt-1 leading-relaxed">{message}</p>
        </div>
      </div>
      <div className="flex flex-wrap items-center gap-2 shrink-0">
        {onRetry && (
          <button
            type="button"
            onClick={onRetry}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-control text-xs font-semibold bg-cricketRed text-paper hover:opacity-90 transition-opacity"
          >
            <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
            Retry
          </button>
        )}
        {action}
      </div>
    </div>
  );
}
