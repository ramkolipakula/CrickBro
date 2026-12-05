import { useEffect, useState } from 'react';
import { useCrickBroStore } from '../../store/useCrickBroStore';

/**
 * Smooth rolling-digit numeric counter in tabular JetBrains Mono so scores never jitter.
 */
export function RollingNumber({
  value,
  decimals = 0,
  className = '',
}: {
  value: number;
  decimals?: number;
  className?: string;
}) {
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const [display, setDisplay] = useState(value);

  useEffect(() => {
    if (reducedMotion || typeof window.requestAnimationFrame !== 'function') {
      setDisplay(value);
      return;
    }

    const start = display;
    const diff = value - start;
    if (Math.abs(diff) < 0.01) {
      setDisplay(value);
      return;
    }

    const duration = 420;
    const t0 = performance.now();
    let raf = 0;

    const step = (now: number) => {
      const p = Math.min(1, (now - t0) / duration);
      const eased = 1 - Math.pow(1 - p, 3);
      setDisplay(start + diff * eased);
      if (p < 1) {
        raf = window.requestAnimationFrame(step);
      } else {
        setDisplay(value);
      }
    };
    raf = window.requestAnimationFrame(step);
    return () => window.cancelAnimationFrame(raf);
  }, [value, reducedMotion]);

  return (
    <span className={`font-mono tabular-nums ${className}`}>
      {decimals > 0 ? display.toFixed(decimals) : Math.round(display)}
    </span>
  );
}

/**
 * Partnership Bridge graphic showing contribution split between striker & non-striker.
 */
export function PartnershipBridge({
  batterA,
  runsA,
  batterB,
  runsB,
}: {
  batterA: string;
  runsA: number;
  batterB: string;
  runsB: number;
}) {
  const total = Math.max(1, runsA + runsB);
  const pctA = Math.round((runsA / total) * 100);

  return (
    <div className="rounded-card bg-night-pitch/70 border border-hairline p-4 space-y-2.5">
      <div className="flex items-center justify-between text-xs font-mono text-floodlight-muted">
        <span>PARTNERSHIP BRIDGE</span>
        <span className="text-floodlight tabular-nums font-semibold">
          {runsA + runsB} runs combined
        </span>
      </div>

      <div className="flex items-center justify-between text-xs">
        <span className="font-medium text-floodlight truncate">
          {batterA} <strong className="font-mono text-trophy ml-1">{runsA}</strong>
        </span>
        <span className="font-medium text-floodlight truncate text-right">
          <strong className="font-mono text-telemetry mr-1">{runsB}</strong> {batterB}
        </span>
      </div>

      <div className="relative h-2 rounded-full bg-surface-raised overflow-hidden flex">
        <div
          className="h-full bg-trophy transition-[width] duration-500 ease-cinematic"
          style={{ width: `${Math.max(10, Math.min(90, pctA))}%` }}
        />
        <div className="h-full bg-telemetry/80 flex-1" />
      </div>
    </div>
  );
}
