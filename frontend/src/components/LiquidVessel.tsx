interface LiquidVesselProps {
  percentage: number;
  label: string;
  sublabel?: string;
  tone?: 'forest' | 'red' | 'amber';
  size?: 'sm' | 'md' | 'lg';
  testId?: string;
}

/**
 * Translucent editorial glass vessel whose liquid fill strictly reflects
 * the bound numeric percentage (0–100).
 */
export function LiquidVessel({
  percentage,
  label,
  sublabel,
  tone = 'forest',
  size = 'md',
  testId,
}: LiquidVesselProps) {
  const clamped = Math.max(0, Math.min(100, Number.isFinite(percentage) ? percentage : 0));

  const fillPalette =
    tone === 'red'
      ? { primary: '#B64035', secondary: '#CD5D52', text: 'text-cricketRed', bg: 'bg-cricketRedSoft/40' }
      : tone === 'amber'
      ? { primary: '#9A6B2F', secondary: '#B68443', text: 'text-amberClay', bg: 'bg-amberClaySoft/50' }
      : { primary: '#123F32', secondary: '#2F6B50', text: 'text-forest', bg: 'bg-pitchSoft/50' };

  const dimensions =
    size === 'lg'
      ? 'w-32 h-40'
      : size === 'sm'
      ? 'w-20 h-24'
      : 'w-24 h-32';

  return (
    <div className="inline-flex flex-col items-center gap-2">
      <div
        className={`relative ${dimensions} rounded-2xl border border-hairline ${fillPalette.bg} backdrop-blur-sm overflow-hidden shadow-editorial flex items-center justify-center`}
        role="img"
        aria-label={`${label}: ${clamped.toFixed(1)}%`}
      >
        {/* Liquid column positioned strictly from percentage */}
        <div
          className="absolute inset-x-0 bottom-0 transition-[height] duration-500 ease-out"
          style={{
            height: `${clamped}%`,
            backgroundColor: fillPalette.primary,
          }}
        >
          {/* SVG wave crest */}
          <svg
            viewBox="0 0 200 20"
            preserveAspectRatio="none"
            className="absolute -top-3 left-0 w-[200%] h-4 animate-wave-drift pointer-events-none"
            aria-hidden="true"
          >
            <path
              d="M0 10 Q 25 2, 50 10 T 100 10 T 150 10 T 200 10 L 200 20 L 0 20 Z"
              fill={fillPalette.secondary}
              opacity="0.7"
            />
            <path
              d="M0 12 Q 25 18, 50 12 T 100 12 T 150 12 T 200 12 L 200 20 L 0 20 Z"
              fill={fillPalette.primary}
            />
          </svg>
        </div>

        {/* Crisp glass highlight edge */}
        <div
          className="absolute inset-y-2 left-2 w-1.5 rounded-full bg-white/30 pointer-events-none"
          aria-hidden="true"
        />

        {/* Percentage readout */}
        <div className="relative z-10 text-center px-2.5 py-1 rounded-lg bg-surface/95 backdrop-blur-sm border border-hairline shadow-sm">
          <div
            className={`font-bold tabular-nums leading-none ${
              size === 'sm' ? 'text-base' : 'text-lg'
            } ${fillPalette.text}`}
            data-testid={testId}
          >
            {clamped.toFixed(1)}%
          </div>
          {sublabel && (
            <div className="mt-0.5 text-[10px] font-medium leading-tight text-inkMuted">
              {sublabel}
            </div>
          )}
        </div>
      </div>

      <span className="text-xs font-medium text-inkMuted text-center">{label}</span>
    </div>
  );
}
