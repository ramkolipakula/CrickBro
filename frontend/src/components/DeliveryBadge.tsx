import type { BallEventDto } from '../types/cricket';

export function formatDeliveryLabel(event: BallEventDto): string {
  if (event.wicket) {
    return event.totalRuns > 0 ? `W+${event.totalRuns}` : 'W';
  }
  switch (event.extraType) {
    case 'WIDE':
      return event.extras > 1 ? `WD+${event.extras - 1}` : 'WD';
    case 'NO_BALL':
      return event.batterRuns > 0 ? `NB+${event.batterRuns}` : 'NB';
    case 'BYE':
      return `B${event.extras}`;
    case 'LEG_BYE':
      return `LB${event.extras}`;
    case 'NONE':
      return String(event.batterRuns);
  }
}

export function DeliveryBadge({ event }: { event: BallEventDto }) {
  const label = formatDeliveryLabel(event);

  let tone = 'bg-paper text-ink border-hairline';
  if (event.wicket) {
    tone = 'bg-cricketRedSoft text-cricketRed border-cricketRed/35';
  } else if (event.batterRuns === 6) {
    tone = 'bg-forest text-paper border-forest';
  } else if (event.batterRuns === 4) {
    tone = 'bg-pitchSoft text-forest border-forestMid/30';
  } else if (event.extraType === 'WIDE' || event.extraType === 'NO_BALL') {
    tone = 'bg-amberClaySoft text-amberClay border-amberClay/30';
  }

  return (
    <div
      className={`inline-flex flex-col items-center justify-center min-w-[2.75rem] px-2.5 py-1.5 rounded-control border text-xs font-semibold tabular-nums ${tone}`}
      title={`${event.overNumber}.${event.ballNumber} ${event.bowler} to ${event.batter}: ${event.totalRuns} run(s)`}
    >
      <span>{label}</span>
      <span className="text-[10px] font-normal opacity-75">
        {event.overNumber}.{event.ballNumber}
      </span>
    </div>
  );
}
