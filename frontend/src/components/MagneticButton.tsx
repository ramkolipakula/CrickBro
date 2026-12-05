import { useRef, useState, type ButtonHTMLAttributes, type ReactNode } from 'react';
import { soundEngine } from '../audio/soundEngine';
import { useCrickBroStore } from '../store/useCrickBroStore';

interface MagneticButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  children: ReactNode;
  variant?: 'primary' | 'secondary' | 'ghost';
  soundEffect?: 'batClick' | 'leatherTap';
}

/**
 * Tactile cinematic button:
 * Subtle magnetic cursor drift on desktop hover, compress on press, spring back on release,
 * with Web Audio click feedback when audio is unmuted.
 */
export function MagneticButton({
  children,
  variant = 'primary',
  soundEffect = 'batClick',
  className = '',
  onClick,
  ...rest
}: MagneticButtonProps) {
  const reducedMotion = useCrickBroStore((s) => s.reducedMotion);
  const btnRef = useRef<HTMLButtonElement>(null);
  const [offset, setOffset] = useState({ x: 0, y: 0 });

  const variantClasses =
    variant === 'primary'
      ? 'bg-floodlight text-night-pitch hover:bg-white shadow-rim'
      : variant === 'secondary'
        ? 'bg-surface-raised text-floodlight border border-hairline hover:border-floodlight/25 shadow-rim'
        : 'bg-transparent text-floodlight-muted hover:text-floodlight hover:bg-surface-raised/60';

  return (
    <button
      ref={btnRef}
      data-cursor="action"
      onMouseMove={(e) => {
        if (reducedMotion || !btnRef.current) return;
        const rect = btnRef.current.getBoundingClientRect();
        const x = ((e.clientX - rect.left) / rect.width - 0.5) * 6;
        const y = ((e.clientY - rect.top) / rect.height - 0.5) * 4;
        setOffset({ x, y });
      }}
      onMouseLeave={() => setOffset({ x: 0, y: 0 })}
      onClick={(e) => {
        soundEngine.unlock();
        void soundEngine.play(soundEffect);
        onClick?.(e);
      }}
      style={
        reducedMotion
          ? undefined
          : {
              transform: `translate3d(${offset.x.toFixed(1)}px, ${offset.y.toFixed(1)}px, 0)`,
            }
      }
      className={`inline-flex items-center justify-center gap-2 px-4 py-2.5 rounded-control text-sm font-medium transition-[transform,background-color,border-color,color] duration-200 ease-cinematic active:scale-[0.97] disabled:opacity-50 disabled:pointer-events-none ${variantClasses} ${className}`}
      {...rest}
    >
      {children}
    </button>
  );
}
