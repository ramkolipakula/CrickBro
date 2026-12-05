import type { HTMLAttributes } from 'react';

export type AnalystVariant = 'hero' | 'compact' | 'empty' | 'insight';

interface AnalystCharacterProps extends HTMLAttributes<HTMLDivElement> {
  variant?: AnalystVariant;
  caption?: string;
}

/**
 * "Bro — The CrickBro Analyst"
 * Original fictional cricket analyst character wearing a forest-green blazer
 * with a stitched red-ball lapel pin and tactical match notebook.
 */
export function AnalystCharacter({
  variant = 'compact',
  caption,
  className = '',
  ...rest
}: AnalystCharacterProps) {
  const sizeClass =
    variant === 'hero'
      ? 'w-44 h-48 sm:w-52 sm:h-56'
      : variant === 'empty'
      ? 'w-28 h-32'
      : variant === 'insight'
      ? 'w-14 h-16'
      : 'w-20 h-24';

  return (
    <div className={`inline-flex flex-col items-center ${className}`} {...rest}>
      <svg
        viewBox="0 0 220 240"
        className={sizeClass}
        role="img"
        aria-label="Bro, the CrickBro cricket analyst wearing a forest-green blazer and holding a tactical notebook"
      >
        <defs>
          <linearGradient id="cb-blazer-grad" x1="0" y1="0" x2="1" y2="1">
            <stop offset="0%" stopColor="#174D3D" />
            <stop offset="100%" stopColor="#0E3328" />
          </linearGradient>
          <linearGradient id="cb-paper-grad" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#FFFFFF" />
            <stop offset="100%" stopColor="#EFECE3" />
          </linearGradient>
        </defs>

        {/* Subtle pavilion arch halo */}
        <circle cx="110" cy="112" r="92" fill="#EAF0E5" stroke="#E3E4DA" strokeWidth="2" />
        <path
          d="M 42 152 A 76 76 0 0 1 178 152"
          fill="none"
          stroke="#7D9B63"
          strokeWidth="1.5"
          strokeDasharray="4 4"
          opacity="0.65"
        />

        {/* Tailored Forest-Green Cricket Blazer */}
        <path
          d="M 44 222 C 44 176, 68 152, 110 152 C 152 152, 176 176, 176 222 Z"
          fill="url(#cb-blazer-grad)"
        />
        {/* Cream Oxford Shirt & Collar */}
        <path d="M 88 152 L 110 198 L 132 152 Z" fill="#F7F5EE" />
        <path d="M 82 152 L 98 186 L 88 192 L 74 162 Z" fill="#0E3328" />
        <path d="M 138 152 L 122 186 L 132 192 L 146 162 Z" fill="#0E3328" />

        {/* Forest & Red Regimental Tie */}
        <path d="M 105 162 L 115 162 L 113 190 L 110 196 L 107 190 Z" fill="#B64035" />

        {/* Stitched Red-Ball Lapel Pin */}
        <circle cx="136" cy="176" r="7" fill="#B64035" stroke="#F7F5EE" strokeWidth="1.5" />
        <path d="M 132 173 Q 136 176 132 179 M 140 173 Q 136 176 140 179" stroke="#F7F5EE" strokeWidth="1.1" fill="none" />

        {/* Neck */}
        <rect x="98" y="130" width="24" height="28" rx="10" fill="#D49B78" />

        {/* Head — clean editorial stylized silhouette */}
        <path
          d="M 76 96 C 76 66, 144 66, 144 96 C 144 124, 130 140, 110 140 C 90 140, 76 124, 76 96 Z"
          fill="#DFAA86"
        />
        {/* Ears */}
        <circle cx="75" cy="104" r="7" fill="#D49B78" />
        <circle cx="145" cy="104" r="7" fill="#D49B78" />

        {/* Styled Hair (distinct analytical character) */}
        <path
          d="M 73 96 C 70 64, 94 48, 116 50 C 138 52, 148 70, 146 94 C 138 78, 126 72, 108 74 C 92 75, 80 82, 73 96 Z"
          fill="#1E2B24"
        />

        {/* Editorial Spectacles */}
        <g stroke="#18251F" strokeWidth="2.4" fill="rgba(255,255,255,0.22)">
          <rect x="83" y="92" width="22" height="16" rx="5" />
          <rect x="115" y="92" width="22" height="16" rx="5" />
          <line x1="105" y1="99" x2="115" y2="99" />
          <line x1="76" y1="98" x2="83" y2="98" />
          <line x1="137" y1="98" x2="144" y2="98" />
        </g>

        {/* Eyes & Confident Analytical Smile */}
        <circle cx="94" cy="100" r="2.3" fill="#18251F" />
        <circle cx="126" cy="100" r="2.3" fill="#18251F" />
        <path d="M 86 87 Q 94 84 102 87" stroke="#1E2B24" strokeWidth="2.2" strokeLinecap="round" fill="none" />
        <path d="M 118 87 Q 126 84 134 87" stroke="#1E2B24" strokeWidth="2.2" strokeLinecap="round" fill="none" />
        <path d="M 101 120 Q 110 126 120 119" stroke="#7A4434" strokeWidth="2.4" strokeLinecap="round" fill="none" />

        {/* Tactical Field Clipboard held at side */}
        <g transform="translate(138, 166) rotate(-8)">
          <rect x="0" y="0" width="42" height="54" rx="5" fill="#18251F" />
          <rect x="4" y="6" width="34" height="44" rx="2" fill="url(#cb-paper-grad)" />
          <rect x="13" y="-3" width="16" height="7" rx="2" fill="#7D9B63" />
          {/* Field placement diagram on clipboard */}
          <ellipse cx="21" cy="24" rx="11" ry="13" fill="#EAF0E5" stroke="#2F6B50" strokeWidth="1" />
          <rect x="19" y="18" width="4" height="12" fill="#7D9B63" rx="0.5" />
          <circle cx="15" cy="19" r="1.5" fill="#B64035" />
          <circle cx="27" cy="28" r="1.5" fill="#123F32" />
          <line x1="9" y1="42" x2="33" y2="42" stroke="#58625A" strokeWidth="1.3" strokeLinecap="round" />
        </g>
      </svg>

      {caption && (
        <span className="mt-1.5 text-xs font-medium text-inkMuted text-center">{caption}</span>
      )}
    </div>
  );
}
