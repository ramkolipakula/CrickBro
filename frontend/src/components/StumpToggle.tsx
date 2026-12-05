import { soundEngine } from '../audio/soundEngine';

interface StumpToggleProps {
  checked: boolean;
  onToggle: () => void;
  label: string;
  activeLabel?: string;
  inactiveLabel?: string;
}

/**
 * Cricket-native Stump Toggle:
 * Three miniature stumps that stand upright in active/illuminated state and tilt subtly when off.
 */
export function StumpToggle({
  checked,
  onToggle,
  label,
  activeLabel = 'On',
  inactiveLabel = 'Off',
}: StumpToggleProps) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={label}
      onClick={() => {
        soundEngine.unlock();
        void soundEngine.play('stumpRattle');
        onToggle();
      }}
      className={`inline-flex items-center gap-2 px-2.5 py-1.5 rounded-control border text-xs font-medium transition-colors duration-200 ease-cinematic ${
        checked
          ? 'bg-turf/60 border-turf-live/50 text-floodlight shadow-rim'
          : 'bg-surface-card border-hairline text-floodlight-muted hover:text-floodlight'
      }`}
    >
      <svg viewBox="0 0 20 18" className="w-4 h-3.5 shrink-0" aria-hidden="true">
        <line
          x1="5"
          y1="4"
          x2={checked ? '5' : '3.5'}
          y2="16"
          stroke={checked ? '#3DF0FF' : '#727D76'}
          strokeWidth="1.6"
          strokeLinecap="round"
        />
        <line
          x1="10"
          y1="4"
          x2="10"
          y2="16"
          stroke={checked ? '#F5F3EA' : '#727D76'}
          strokeWidth="1.6"
          strokeLinecap="round"
        />
        <line
          x1="15"
          y1="4"
          x2={checked ? '15' : '16.5'}
          y2="16"
          stroke={checked ? '#3DF0FF' : '#727D76'}
          strokeWidth="1.6"
          strokeLinecap="round"
        />
        <line
          x1="4.5"
          y1="3.5"
          x2="9"
          y2={checked ? '3.5' : '2.2'}
          stroke={checked ? '#E8B84A' : '#727D76'}
          strokeWidth="1.4"
          strokeLinecap="round"
        />
        <line
          x1="11"
          y1="3.5"
          x2="15.5"
          y2={checked ? '3.5' : '2.2'}
          stroke={checked ? '#E8B84A' : '#727D76'}
          strokeWidth="1.4"
          strokeLinecap="round"
        />
      </svg>
      <span>{checked ? activeLabel : inactiveLabel}</span>
    </button>
  );
}
