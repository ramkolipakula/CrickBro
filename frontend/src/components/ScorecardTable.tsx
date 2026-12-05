import type { InningsDto } from '../types/cricket';
import { BeginnerTooltip } from './BeginnerTooltip';

export function ScorecardTable({ innings }: { innings: InningsDto }) {
  return (
    <div className="bg-surface border border-hairline rounded-panel overflow-hidden shadow-editorial">
      <div className="px-5 py-4 border-b border-hairline flex items-center justify-between bg-pitchSoft/45">
        <div>
          <h3 className="font-editorial text-lg text-forest">
            Innings {innings.inningsNumber}: {innings.battingTeam}
          </h3>
          <p className="text-xs text-inkMuted">vs {innings.bowlingTeam}</p>
        </div>
        <div className="text-right tabular-nums">
          <span className="text-xl font-bold text-ink">
            {innings.totalRuns}/{innings.wickets}
          </span>
          <span className="ml-2 text-xs text-inkMuted">({innings.overs} ov)</span>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 divide-y lg:divide-y-0 lg:divide-x divide-hairline">
        <div className="p-5 table-scroll-region">
          <h4 className="text-xs font-semibold text-inkMuted mb-3">Batting</h4>
          {innings.batters.length === 0 ? (
            <p className="text-xs text-inkMuted py-3">No deliveries recorded yet.</p>
          ) : (
            <table className="w-full text-xs">
              <thead>
                <tr className="text-inkMuted border-b border-hairline">
                  <th className="text-left py-2 font-medium">Batter</th>
                  <th className="text-right py-2 font-medium">R</th>
                  <th className="text-right py-2 font-medium">B</th>
                  <th className="text-right py-2 font-medium">4s</th>
                  <th className="text-right py-2 font-medium">6s</th>
                  <th className="text-right py-2 font-medium">
                    <span className="inline-flex items-center gap-1 justify-end">
                      SR <BeginnerTooltip term="Strike Rate" />
                    </span>
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-hairline/70">
                {innings.batters.map((b) => {
                  const sr = b.ballsFaced > 0 ? ((b.runs * 100) / b.ballsFaced).toFixed(1) : '0.0';
                  const isStriker = innings.striker === b.name;
                  return (
                    <tr key={b.name} className="text-ink">
                      <td className="py-2.5 pr-2">
                        <div className="font-semibold text-ink">
                          {b.name}
                          {isStriker && !b.out ? (
                            <span className="text-forestMid ml-1" title="On strike">
                              *
                            </span>
                          ) : null}
                        </div>
                        <div className="text-[11px] text-inkMuted">
                          {b.out ? b.dismissalType ?? 'Out' : 'Not out'}
                        </div>
                      </td>
                      <td className="text-right py-2.5 font-bold tabular-nums">{b.runs}</td>
                      <td className="text-right py-2.5 tabular-nums text-inkMuted">{b.ballsFaced}</td>
                      <td className="text-right py-2.5 tabular-nums text-inkMuted">{b.fours}</td>
                      <td className="text-right py-2.5 tabular-nums text-inkMuted">{b.sixes}</td>
                      <td className="text-right py-2.5 tabular-nums text-inkMuted">{sr}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          )}
          <div className="mt-3 pt-2.5 border-t border-hairline text-[11px] text-inkMuted flex flex-wrap gap-3 tabular-nums">
            <span>Extras: {innings.wides + innings.noBalls + innings.byes + innings.legByes}</span>
            <span>WD {innings.wides}</span>
            <span>NB {innings.noBalls}</span>
            <span>B {innings.byes}</span>
            <span>LB {innings.legByes}</span>
          </div>
        </div>

        <div className="p-5 table-scroll-region">
          <h4 className="text-xs font-semibold text-inkMuted mb-3">Bowling</h4>
          {innings.bowlers.length === 0 ? (
            <p className="text-xs text-inkMuted py-3">No overs bowled yet.</p>
          ) : (
            <table className="w-full text-xs">
              <thead>
                <tr className="text-inkMuted border-b border-hairline">
                  <th className="text-left py-2 font-medium">Bowler</th>
                  <th className="text-right py-2 font-medium">O</th>
                  <th className="text-right py-2 font-medium">R</th>
                  <th className="text-right py-2 font-medium">W</th>
                  <th className="text-right py-2 font-medium">WD</th>
                  <th className="text-right py-2 font-medium">NB</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-hairline/70">
                {innings.bowlers.map((bw) => (
                  <tr key={bw.name} className="text-ink">
                    <td className="py-2.5 pr-2 font-semibold text-ink">{bw.name}</td>
                    <td className="text-right py-2.5 tabular-nums">{bw.overs}</td>
                    <td className="text-right py-2.5 tabular-nums">{bw.runsConceded}</td>
                    <td className="text-right py-2.5 font-bold tabular-nums text-cricketRed">
                      {bw.wickets}
                    </td>
                    <td className="text-right py-2.5 tabular-nums text-inkMuted">{bw.wides}</td>
                    <td className="text-right py-2.5 tabular-nums text-inkMuted">{bw.noBalls}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      </div>
    </div>
  );
}
