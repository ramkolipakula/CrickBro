import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { Flame, ShieldAlert, TrendingUp } from 'lucide-react';
import { designTokens } from '../styles/tokens';
import type { TacticalIntelligenceReport } from '../types/cricket';
import { AnalystCharacter } from './AnalystCharacter';
import { BeginnerTooltip } from './BeginnerTooltip';
import { LiquidVessel } from './LiquidVessel';

function describePressure(pressureIndex: number): {
  level: string;
  tone: 'forest' | 'amber' | 'red';
  summary: string;
} {
  if (pressureIndex >= 75) {
    return {
      level: 'Critical',
      tone: 'red',
      summary: 'High required scoring rate and limited margin for dot balls.',
    };
  }
  if (pressureIndex >= 55) {
    return {
      level: 'High',
      tone: 'amber',
      summary: 'Chase demands boundaries every over while protecting remaining wickets.',
    };
  }
  if (pressureIndex >= 35) {
    return {
      level: 'Balanced',
      tone: 'forest',
      summary: 'Both sides remain firmly in contention; one big over shifts control.',
    };
  }
  return {
    level: 'Calm',
    tone: 'forest',
    summary: 'Batting side has comfortable run-rate control with wickets in hand.',
  };
}

export function IntelligencePanel({
  report,
  isSample = false,
}: {
  report: TacticalIntelligenceReport;
  isSample?: boolean;
}) {
  const { winProbability, predictedAllocations, keyOver, remainingOverProjections } = report;
  const pressure = describePressure(winProbability.pressureIndex);

  const confidenceStyle =
    report.confidence === 'HIGH'
      ? 'bg-pitchSoft text-forest border-forest/25'
      : report.confidence === 'MEDIUM'
      ? 'bg-amberClaySoft text-amberClay border-amberClay/30'
      : 'bg-cricketRedSoft text-cricketRed border-cricketRed/30';

  return (
    <div className="space-y-6">
      {/* Analyst Editorial Brief */}
      <div className="bg-surface border border-hairline rounded-panel p-6 shadow-editorial">
        <div className="flex flex-col md:flex-row md:items-start justify-between gap-4">
          <div className="flex items-start gap-4">
            <AnalystCharacter variant="insight" className="shrink-0 hidden sm:inline-flex" />
            <div className="space-y-2">
              <div className="flex flex-wrap items-center gap-2">
                <h2 className="font-editorial text-xl text-forest">
                  CrickBro Tactical Intelligence
                </h2>
                <span className="text-[11px] font-semibold px-2.5 py-0.5 rounded-full bg-pitchSoft text-forest border border-forest/20">
                  {isSample ? 'Sample Demonstration' : 'Statistical Estimate'}
                </span>
              </div>
              <p className="text-sm text-ink leading-relaxed max-w-3xl">
                {report.tacticalExplanation}
              </p>
              <p className="text-xs text-inkMuted">{report.confidenceReason}</p>
            </div>
          </div>

          <div className="flex flex-wrap md:flex-col items-start md:items-end gap-2 shrink-0">
            <span
              className={`text-xs font-semibold px-3 py-1 rounded-full border ${confidenceStyle}`}
              data-testid="confidence-badge"
            >
              Confidence: {report.confidence}
            </span>
            <span className="text-[11px] font-mono text-inkMuted">
              Source: {report.dataSource}
            </span>
          </div>
        </div>
      </div>

      {/* Win Probability (Liquid Vessel + Trend) & Pressure */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
        <div className="lg:col-span-7 bg-surface border border-hairline rounded-panel p-6 shadow-editorial space-y-5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-1.5">
              <h3 className="font-editorial text-lg text-forest">Win Probability</h3>
              <BeginnerTooltip term="Win Probability" />
            </div>
            <span className="text-[11px] text-inkMuted">{winProbability.modelNote}</span>
          </div>

          <div className="flex flex-col sm:flex-row items-center gap-6 py-2">
            <div className="flex items-center gap-5 shrink-0">
              <LiquidVessel
                percentage={winProbability.battingWinProbability}
                label="Batting Side"
                sublabel="Win Est."
                tone="forest"
                size="md"
              />
              <LiquidVessel
                percentage={winProbability.bowlingWinProbability}
                label="Bowling Side"
                sublabel="Win Est."
                tone="amber"
                size="md"
              />
            </div>

            <div className="flex-1 w-full space-y-3">
              <div className="flex justify-between text-xs font-semibold tabular-nums">
                <span className="text-forest" data-testid="batting-win-prob">
                  Batting: {winProbability.battingWinProbability}%
                </span>
                <span className="text-amberClay" data-testid="bowling-win-prob">
                  Bowling: {winProbability.bowlingWinProbability}%
                </span>
              </div>
              <div className="w-full h-3.5 rounded-full bg-amberClaySoft overflow-hidden flex border border-hairline">
                <div
                  className="h-full bg-forest transition-[width] duration-500 ease-out"
                  style={{ width: `${winProbability.battingWinProbability}%` }}
                />
              </div>
              <p className="text-xs text-inkMuted leading-relaxed">
                Calculated from runs needed, balls remaining, and wickets in hand. These probabilities update as each over changes match leverage.
              </p>
            </div>
          </div>

          {winProbability.trend.length > 1 && (
            <div className="h-48 pt-2 border-t border-hairline">
              <ResponsiveContainer width="100%" height="100%">
                <AreaChart data={winProbability.trend}>
                  <CartesianGrid strokeDasharray="3 3" stroke={designTokens.colors.hairline} />
                  <XAxis dataKey="label" tick={{ fill: designTokens.colors.inkMuted, fontSize: 11 }} />
                  <YAxis domain={[0, 100]} tick={{ fill: designTokens.colors.inkMuted, fontSize: 11 }} />
                  <Tooltip
                    contentStyle={{
                      backgroundColor: designTokens.colors.surface,
                      border: `1px solid ${designTokens.colors.hairline}`,
                      borderRadius: '10px',
                      color: designTokens.colors.ink,
                      fontSize: '12px',
                    }}
                  />
                  <Area
                    type="monotone"
                    dataKey="battingWinProbability"
                    name="Batting Win %"
                    stroke={designTokens.colors.forest}
                    strokeWidth={2}
                    fill={designTokens.colors.pitch}
                    fillOpacity={0.28}
                  />
                </AreaChart>
              </ResponsiveContainer>
            </div>
          )}
        </div>

        {/* Pressure & Turning Points */}
        <div className="lg:col-span-5 bg-surface border border-hairline rounded-panel p-6 shadow-editorial space-y-5">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <Flame className="h-4 w-4 text-cricketRed" aria-hidden="true" />
              <h3 className="font-editorial text-lg text-forest">Match Pressure</h3>
              <BeginnerTooltip term="Match Pressure" />
            </div>
            <span
              className={`text-xs font-semibold px-2.5 py-0.5 rounded-full border ${
                pressure.tone === 'red'
                  ? 'bg-cricketRedSoft text-cricketRed border-cricketRed/30'
                  : pressure.tone === 'amber'
                  ? 'bg-amberClaySoft text-amberClay border-amberClay/30'
                  : 'bg-pitchSoft text-forest border-forest/25'
              }`}
            >
              Pressure: {pressure.level}
            </span>
          </div>

          <div className="flex items-center gap-5 bg-paper border border-hairline rounded-card p-4">
            <LiquidVessel
              percentage={winProbability.pressureIndex}
              label="Index"
              tone={pressure.tone}
              size="sm"
            />
            <div className="space-y-1">
              <div className="text-2xl font-bold text-ink tabular-nums" data-testid="pressure-index">
                {winProbability.pressureIndex} / 100
              </div>
              <p className="text-xs text-inkMuted leading-relaxed">{pressure.summary}</p>
            </div>
          </div>

          <div className="space-y-2.5">
            <div className="text-xs font-semibold text-ink">Key Turning Points</div>
            {winProbability.turningPoints.length === 0 ? (
              <p className="text-xs text-inkMuted">
                Over-by-over turning points appear as innings progression history accumulates.
              </p>
            ) : (
              winProbability.turningPoints.map((tp, idx) => (
                <div
                  key={`${tp.overLabel}-${idx}`}
                  className="bg-paper border border-hairline rounded-control px-3.5 py-2.5 text-xs"
                >
                  <div className="flex justify-between font-semibold tabular-nums">
                    <span className="text-ink">{tp.overLabel}</span>
                    <span
                      className={
                        tp.battingWinProbDelta >= 0 ? 'text-forestMid' : 'text-cricketRed'
                      }
                    >
                      {tp.battingWinProbDelta >= 0 ? '+' : ''}
                      {tp.battingWinProbDelta}% swing
                    </span>
                  </div>
                  <div className="text-inkMuted mt-1 leading-relaxed">{tp.description}</div>
                </div>
              ))
            )}
          </div>
        </div>
      </div>

      {/* Key Over + Expected Runs per Remaining Over */}
      {keyOver && (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
          <div
            className="lg:col-span-6 bg-surface border-2 border-forest/25 rounded-panel p-6 shadow-editorial space-y-4"
            data-testid="key-over-card"
          >
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <ShieldAlert className="h-4 w-4 text-cricketRed" aria-hidden="true" />
                <h3 className="font-editorial text-lg text-forest">Key Over Projection</h3>
              </div>
              <span className="text-xs font-semibold px-3 py-1 rounded-full bg-pitchSoft text-forest border border-forest/20">
                Over {keyOver.overNumber} ·{' '}
                {keyOver.opportunitySide === 'BATTING_OPPORTUNITY'
                  ? 'Batting Opportunity'
                  : 'Bowling Threat'}
              </span>
            </div>

            <div className="grid grid-cols-3 gap-3 tabular-nums">
              <div className="bg-paper border border-hairline rounded-card p-3.5">
                <div className="text-[11px] text-inkMuted">Expected Bowler</div>
                <div className="text-sm font-bold text-ink mt-1">{keyOver.projectedBowler}</div>
                <div className="text-[11px] text-forestMid font-medium">
                  {keyOver.bowlerProbability}% likelihood
                </div>
              </div>
              <div className="bg-paper border border-hairline rounded-card p-3.5">
                <div className="text-[11px] text-inkMuted">Expected Runs</div>
                <div className="text-xl font-bold text-forest mt-1">{keyOver.expectedRuns}</div>
                <div className="text-[11px] text-inkMuted">Exp. wkts {keyOver.expectedWickets}</div>
              </div>
              <div className="bg-paper border border-hairline rounded-card p-3.5">
                <div className="text-[11px] text-inkMuted">Win Swing</div>
                <div className="text-xl font-bold text-cricketRed mt-1">
                  {keyOver.winProbabilitySwing}%
                </div>
                <div className="text-[11px] text-inkMuted">Impact {keyOver.impactScore}</div>
              </div>
            </div>

            <p className="text-xs text-inkMuted leading-relaxed">{keyOver.rationale}</p>
          </div>

          <div className="lg:col-span-6 bg-surface border border-hairline rounded-panel p-6 shadow-editorial space-y-4">
            <div className="flex items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <TrendingUp className="h-4 w-4 text-forestMid" aria-hidden="true" />
                <h3 className="font-editorial text-lg text-forest">Expected Runs per Over</h3>
              </div>
              <span className="text-xs text-inkMuted">Remaining overs</span>
            </div>
            {remainingOverProjections.length === 0 ? (
              <p className="text-xs text-inkMuted">No remaining overs projected.</p>
            ) : (
              <div className="h-48">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={remainingOverProjections}>
                    <CartesianGrid strokeDasharray="3 3" stroke={designTokens.colors.hairline} />
                    <XAxis
                      dataKey="overNumber"
                      tickFormatter={(v) => `Ov ${v}`}
                      tick={{ fill: designTokens.colors.inkMuted, fontSize: 11 }}
                    />
                    <YAxis tick={{ fill: designTokens.colors.inkMuted, fontSize: 11 }} />
                    <Tooltip
                      contentStyle={{
                        backgroundColor: designTokens.colors.surface,
                        border: `1px solid ${designTokens.colors.hairline}`,
                        borderRadius: '10px',
                        color: designTokens.colors.ink,
                        fontSize: '12px',
                      }}
                    />
                    <Bar
                      dataKey="expectedRuns"
                      name="Expected Runs"
                      fill={designTokens.colors.forest}
                      radius={[6, 6, 0, 0]}
                    />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            )}
          </div>
        </div>
      )}

      {/* Predicted Bowling Allocations */}
      <div className="bg-surface border border-hairline rounded-panel p-6 shadow-editorial space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-1.5">
            <h3 className="font-editorial text-lg text-forest">
              Predicted Bowling Allocation
            </h3>
            <BeginnerTooltip term="Bowling Quota" />
          </div>
          <span className="text-xs text-inkMuted">
            Respects remaining over quotas and no-consecutive-overs rules
          </span>
        </div>

        {predictedAllocations.length === 0 ? (
          <p className="text-xs text-inkMuted">No remaining overs to allocate.</p>
        ) : (
          <div className="space-y-3">
            {predictedAllocations.map((opt) => (
              <div
                key={opt.rank}
                className="bg-paper border border-hairline rounded-card p-4 space-y-2.5"
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="text-xs font-semibold text-ink">
                    Projected Sequence #{opt.rank}
                  </span>
                  <span className="text-xs font-semibold tabular-nums px-2.5 py-0.5 rounded-full bg-pitchSoft text-forest border border-forest/20">
                    {opt.probability}% estimated likelihood
                  </span>
                </div>
                <div className="flex flex-wrap gap-2">
                  {opt.assignments.map((a) => (
                    <span
                      key={`${opt.rank}-${a.overNumber}`}
                      className="text-xs px-3 py-1.5 rounded-control bg-surface border border-hairline text-ink tabular-nums"
                    >
                      Over {a.overNumber}:{' '}
                      <strong className="text-forest">{a.bowler}</strong>
                    </span>
                  ))}
                </div>
                <p className="text-xs text-inkMuted leading-relaxed">{opt.rationale}</p>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
