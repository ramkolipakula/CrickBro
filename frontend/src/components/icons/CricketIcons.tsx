import type { SVGProps } from 'react';

type IconProps = SVGProps<SVGSVGElement>;

/**
 * Custom CrickBro SVG Iconography
 * Consistent 1.5px stroke, 16px/18px default scale, inherits parent text color.
 */
export function CricketBallIcon({ className = 'w-4 h-4', ...props }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.5} className={className} {...props}>
      <circle cx="12" cy="12" r="9" />
      <path d="M7.5 6.2Q12 12 7.5 17.8" strokeDasharray="2 1.8" strokeLinecap="round" />
      <path d="M16.5 6.2Q12 12 16.5 17.8" strokeDasharray="2 1.8" strokeLinecap="round" />
    </svg>
  );
}

export function StumpsIcon({ className = 'w-4 h-4', ...props }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.5} strokeLinecap="round" className={className} {...props}>
      <path d="M7 6v14M12 6v14M17 6v14" />
      <path d="M6.5 5.5h4.5M13 5.5h4.5" />
      <path d="M4.5 20h15" opacity={0.6} />
    </svg>
  );
}

export function FloodlightTowerIcon({ className = 'w-4 h-4', ...props }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.5} strokeLinecap="round" strokeLinejoin="round" className={className} {...props}>
      <rect x="6" y="4" width="12" height="6" rx="1.5" />
      <path d="M9.5 6.5h.01M12 6.5h.01M14.5 6.5h.01" strokeWidth={2} />
      <path d="M12 10v10M8.5 20h7" />
    </svg>
  );
}

export function GroundsmanIcon({ className = 'w-12 h-12', ...props }: IconProps) {
  return (
    <svg viewBox="0 0 64 64" fill="none" stroke="currentColor" strokeWidth={1.5} strokeLinecap="round" strokeLinejoin="round" className={className} {...props}>
      {/* Empty stadium floodlight arc */}
      <path d="M8 46c12-6 36-6 48 0" opacity={0.35} />
      <path d="M16 14h8M14 14l2 14M40 14h8M50 14l-2 14" opacity={0.45} />
      {/* Pitch roller & lone groundsman silhouette */}
      <circle cx="32" cy="24" r="3.5" />
      <path d="M32 28v10l-4 7M32 38l4 7M32 31l7 3" />
      <circle cx="43" cy="40" r="4.5" />
      <path d="M39 34l3 2.5" />
    </svg>
  );
}

export function UmpireSignalIcon({ className = 'w-11 h-11', ...props }: IconProps) {
  return (
    <svg viewBox="0 0 64 64" fill="none" stroke="currentColor" strokeWidth={1.5} strokeLinecap="round" strokeLinejoin="round" className={className} {...props}>
      {/* DRS TV Review Box */}
      <rect x="14" y="14" width="36" height="24" rx="3" />
      <path d="M22 46h20M32 38v8" />
      <path d="M24 26l5 5 11-11" />
    </svg>
  );
}
