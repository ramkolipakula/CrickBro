import { useEffect, useId, useRef, useState } from 'react';
import { HelpCircle, X } from 'lucide-react';

export const CRICKET_GLOSSARY: Record<string, { title: string; summary: string }> = {
  'Required Run Rate': {
    title: 'Required Run Rate (RRR)',
    summary: 'How many runs the batting team must score per over to reach the target before balls run out.',
  },
  'Current Run Rate': {
    title: 'Current Run Rate (CRR)',
    summary: 'The average runs per over the batting team has scored so far in this innings.',
  },
  'Wickets Remaining': {
    title: 'Wickets Remaining',
    summary: 'How many batters the team can still lose before the innings ends (10 wickets total in an innings).',
  },
  'Bowling Quota': {
    title: 'Bowling Quota',
    summary: 'How many overs a bowler is still allowed to bowl in limited-overs cricket (e.g., max 4 overs in T20).',
  },
  'Economy Rate': {
    title: 'Economy Rate (Eco)',
    summary: 'Average runs conceded by a bowler per over. Lower numbers mean tighter, more economical bowling.',
  },
  'Win Probability': {
    title: 'Win Probability',
    summary: "CrickBro's statistical estimate of how likely each side is to win from this exact match state.",
  },
  'Match Pressure': {
    title: 'Match Pressure Index',
    summary: 'A 0–100 measure combining required run rate, wickets lost, and balls remaining to show chase difficulty.',
  },
  'Strike Rate': {
    title: 'Strike Rate (SR)',
    summary: 'Runs scored per 100 balls faced. A strike rate of 150 means roughly 1.5 runs per delivery.',
  },
};

interface BeginnerTooltipProps {
  term: keyof typeof CRICKET_GLOSSARY | string;
  explanation?: string;
  label?: string;
}

export function BeginnerTooltip({ term, explanation, label }: BeginnerTooltipProps) {
  const [open, setOpen] = useState(false);
  const containerRef = useRef<HTMLSpanElement>(null);
  const panelId = useId();

  const entry = CRICKET_GLOSSARY[term];
  const title = entry?.title ?? term;
  const body = explanation ?? entry?.summary ?? '';

  useEffect(() => {
    if (!open) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setOpen(false);
    };
    const onPointerDown = (e: PointerEvent) => {
      if (containerRef.current && !containerRef.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    document.addEventListener('keydown', onKeyDown);
    document.addEventListener('pointerdown', onPointerDown);
    return () => {
      document.removeEventListener('keydown', onKeyDown);
      document.removeEventListener('pointerdown', onPointerDown);
    };
  }, [open]);

  if (!body) return null;

  return (
    <span ref={containerRef} className="relative inline-flex items-center align-middle">
      <button
        type="button"
        aria-label={label ?? `Explain ${title}`}
        aria-expanded={open}
        aria-controls={panelId}
        onClick={(e) => {
          e.preventDefault();
          e.stopPropagation();
          setOpen((prev) => !prev);
        }}
        className="inline-flex items-center justify-center w-5 h-5 rounded-full text-inkMuted hover:text-forest hover:bg-pitchSoft transition-colors focus-visible:outline focus-visible:outline-2 focus-visible:outline-forest"
      >
        <HelpCircle className="h-3.5 w-3.5" aria-hidden="true" />
      </button>

      {open && (
        <div
          id={panelId}
          role="dialog"
          aria-label={title}
          className="absolute left-0 top-full mt-2 z-40 w-64 rounded-card bg-surface border border-hairline p-3.5 shadow-cardHover text-left"
        >
          <div className="flex items-start justify-between gap-2">
            <div className="text-xs font-semibold text-forest">{title}</div>
            <button
              type="button"
              onClick={() => setOpen(false)}
              aria-label="Close explanation"
              className="text-inkMuted hover:text-ink p-0.5 rounded"
            >
              <X className="h-3.5 w-3.5" aria-hidden="true" />
            </button>
          </div>
          <p className="mt-1 text-xs text-inkMuted leading-relaxed font-normal">{body}</p>
        </div>
      )}
    </span>
  );
}
