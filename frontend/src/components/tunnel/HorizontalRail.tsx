import { useRef, type ReactNode } from 'react';
import { ChevronLeft, ChevronRight } from 'lucide-react';
import { soundEngine } from '../../audio/soundEngine';

interface HorizontalRailProps {
  title: string;
  subtitle: string;
  ariaLabel: string;
  action?: ReactNode;
  children: ReactNode;
}

/**
 * Accessible horizontal snap-scroll rail following Modern Web Guidance:
 * Native overflow-x scrolling, snap alignment, keyboard-focusable region, and explicit prev/next triggers.
 */
export function HorizontalRail({
  title,
  subtitle,
  ariaLabel,
  action,
  children,
}: HorizontalRailProps) {
  const trackRef = useRef<HTMLDivElement>(null);

  const scrollByAmount = (dir: -1 | 1) => {
    void soundEngine.play('leatherTap');
    const el = trackRef.current;
    if (!el) return;
    const step = Math.max(280, el.clientWidth * 0.72);
    el.scrollBy({ left: dir * step, behavior: 'smooth' });
  };

  return (
    <section className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h2 className="font-display text-2xl sm:text-3xl tracking-wide text-floodlight">
            {title}
          </h2>
          <p className="text-xs sm:text-sm text-floodlight-muted mt-0.5">{subtitle}</p>
        </div>

        <div className="flex items-center gap-2">
          {action}
          <div className="hidden sm:flex items-center gap-1.5">
            <button
              type="button"
              onClick={() => scrollByAmount(-1)}
              aria-label={`Scroll ${title} left`}
              className="w-8 h-8 rounded-control bg-surface-card border border-hairline text-floodlight-muted hover:text-floodlight hover:border-floodlight/25 inline-flex items-center justify-center transition-colors"
            >
              <ChevronLeft className="w-4 h-4" strokeWidth={1.5} aria-hidden="true" />
            </button>
            <button
              type="button"
              onClick={() => scrollByAmount(1)}
              aria-label={`Scroll ${title} right`}
              className="w-8 h-8 rounded-control bg-surface-card border border-hairline text-floodlight-muted hover:text-floodlight hover:border-floodlight/25 inline-flex items-center justify-center transition-colors"
            >
              <ChevronRight className="w-4 h-4" strokeWidth={1.5} aria-hidden="true" />
            </button>
          </div>
        </div>
      </div>

      <div
        ref={trackRef}
        role="region"
        aria-label={ariaLabel}
        tabIndex={0}
        className="flex gap-4 overflow-x-auto pb-3 snap-x snap-mandatory scroll-smooth focus-visible:outline-2"
      >
        {children}
      </div>
    </section>
  );
}
