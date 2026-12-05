import { Award } from 'lucide-react';
import type { NormalizedBatterLine } from '../types/cricket';

interface KohliSpotlightProps {
  batter: NormalizedBatterLine;
  matchContext: string;
}

/**
 * Editorial cricket feature for Virat Kohli when present in real match data.
 * Uses only provider/match statistics and a neutral typographic monogram —
 * never an unlicensed portrait, photo, signature, or fake endorsement.
 */
export function KohliSpotlight({ batter, matchContext }: KohliSpotlightProps) {
  return (
    <aside
      className="bg-surface border border-hairline rounded-panel p-5 shadow-editorial flex flex-col sm:flex-row sm:items-center justify-between gap-4"
      aria-label="Editorial player focus: Virat Kohli"
    >
      <div className="flex items-center gap-4">
        <div
          className="h-14 w-14 rounded-full bg-pitchSoft border border-forest/20 flex items-center justify-center shrink-0"
          aria-hidden="true"
        >
          <span className="font-editorial text-lg text-forest">VK</span>
        </div>
        <div>
          <div className="inline-flex items-center gap-1.5 text-xs font-medium text-cricketRed">
            <Award className="h-3.5 w-3.5" aria-hidden="true" />
            <span>Editorial Focus · Provider Match Stats</span>
          </div>
          <h3 className="font-editorial text-xl text-forest mt-0.5">
            {batter.name === 'V Kohli' ? 'Virat Kohli' : batter.name}
          </h3>
          <p className="text-xs text-inkMuted mt-0.5">{matchContext}</p>
        </div>
      </div>

      <div className="grid grid-cols-4 gap-3 sm:gap-5 tabular-nums bg-paper border border-hairline rounded-card px-4 py-3">
        <div>
          <div className="text-[11px] text-inkMuted">Runs</div>
          <div className="text-lg font-bold text-forest">{batter.runs}</div>
        </div>
        <div>
          <div className="text-[11px] text-inkMuted">Balls</div>
          <div className="text-lg font-semibold text-ink">{batter.balls}</div>
        </div>
        <div>
          <div className="text-[11px] text-inkMuted">4s / 6s</div>
          <div className="text-lg font-semibold text-ink">
            {batter.fours}/{batter.sixes}
          </div>
        </div>
        <div>
          <div className="text-[11px] text-inkMuted">SR</div>
          <div className="text-lg font-semibold text-forestMid">{batter.strikeRate}</div>
        </div>
      </div>
    </aside>
  );
}
