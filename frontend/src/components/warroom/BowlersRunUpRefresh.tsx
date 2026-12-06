import { useState } from 'react';
import { RefreshCw } from 'lucide-react';
import { soundEngine } from '../../audio/soundEngine';
import { useCrickBroStore } from '../../store/useCrickBroStore';

/**
 * Bowler's Run-Up Refresh Control:
 * Triggers a brisk 22-yard run-up progress sweep before releasing updated telemetry.
 */
export function BowlersRunUpRefresh({
  onRefresh,
  label = 'Run-Up Refresh',
}: {
  onRefresh: () => void;
  label?: string;
}) {
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const [running, setRunning] = useState(false);

  const triggerRunUp = () => {
    void soundEngine.play('ballWhip');
    if (reducedMotion) {
      onRefresh();
      return;
    }
    setRunning(true);
    window.setTimeout(() => {
      setRunning(false);
      onRefresh();
    }, 520);
  };

  return (
    <button
      type="button"
      onClick={triggerRunUp}
      className="relative overflow-hidden inline-flex items-center gap-2 px-3.5 py-2 rounded-control bg-surface-raised border border-hairline text-xs font-medium text-floodlight hover:border-telemetry/50 transition-colors"
    >
      <span
        aria-hidden="true"
        className={`absolute inset-y-0 left-0 bg-telemetry/15 transition-[width] duration-500 ease-cinematic ${
          running ? 'w-full' : 'w-0'
        }`}
      />
      <RefreshCw
        className={`relative z-10 h-3.5 w-3.5 text-telemetry ${running ? 'animate-spin' : ''}`}
        strokeWidth={1.5}
        aria-hidden="true"
      />
      <span className="relative z-10">{running ? 'Releasing...' : label}</span>
    </button>
  );
}
