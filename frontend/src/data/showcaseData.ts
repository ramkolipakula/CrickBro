import type { ShotTrajectory } from '../components/cockpit/WagonWheelAndPitchMap';

export interface PlayerBiopicProfile {
  id: string;
  name: string;
  country: string;
  role: string;
  jerseyNumber: number;
  tagline: string;
  careerStats: { matches: number; runsOrWicketsLabel: string; runsOrWickets: string; strikeRateOrEcoLabel: string; strikeRateOrEco: string; highestLabel: string; highest: string };
  careerCurve: Array<{ year: string; rating: number; highlight: string }>;
  chapters: Array<{
    roman: string;
    title: string;
    narrative: string;
    statLabel: string;
    statValue: string;
  }>;
  milestones: Array<{ year: string; title: string; venue: string; figure: string }>;
  signatureShots: ShotTrajectory[];
}

export const PLAYER_BIOPICS: PlayerBiopicProfile[] = [
  {
    id: 'arjun-verma',
    name: 'Arjun Verma',
    country: 'India',
    role: 'Top-Order Finisher · RHB',
    jerseyNumber: 18,
    tagline: 'Built for the quiet before the nineteenth over.',
    careerStats: {
      matches: 64,
      runsOrWicketsLabel: 'T20I Runs',
      runsOrWickets: '2,184',
      strikeRateOrEcoLabel: 'Death Strike Rate',
      strikeRateOrEco: '198.4',
      highestLabel: 'Best',
      highest: '99*',
    },
    careerCurve: [
      { year: '2021', rating: 42, highlight: 'Domestic debut under lights' },
      { year: '2022', rating: 58, highlight: 'First chase fifty at Eden' },
      { year: '2023', rating: 74, highlight: '164 strike rate across 14 games' },
      { year: '2024', rating: 86, highlight: 'Unbeaten 82* in semifinal chase' },
      { year: '2025', rating: 91, highlight: 'ICC Top-5 finisher ranking' },
      { year: '2026', rating: 96, highlight: '99* at Wankhede against 148 kph pace' },
    ],
    chapters: [
      {
        roman: 'Chapter I',
        title: 'The Rise',
        narrative: 'Concrete nets in Pune after midnight, facing wet tennis balls skidding off tarpaulin until wrists dictated every angle behind square.',
        statLabel: 'First-Class Conversion',
        statValue: '54.2 AVG',
      },
      {
        roman: 'Chapter II',
        title: 'The Crucible',
        narrative: 'Three consecutive single-digit dismissals against high-seam pace forced a trigger-movement rebuild that unlocked deep-crease access.',
        statLabel: 'False Shot Drop',
        statValue: '-11.4%',
      },
      {
        roman: 'Chapter III',
        title: 'The Signature',
        narrative: 'Picked off the pads at 146 kph—an inside-out whip over deep square that turns yorkers into full tosses.',
        statLabel: 'Boundary Distance Peak',
        statValue: '98m',
      },
    ],
    milestones: [
      { year: '2026', title: '99* Under Floodlights', venue: 'Wankhede, Mumbai', figure: '99* (54)' },
      { year: '2024', title: 'Semifinal Chase Masterclass', venue: 'Kensington Oval', figure: '82* (41)' },
      { year: '2023', title: 'Fastest T20I Half-Century', venue: 'M. Chinnaswamy', figure: '19 Balls' },
    ],
    signatureShots: [
      { id: 'v1', angleDeg: -54, distancePct: 95, runs: 6, label: 'Deep Square Whip · 98m', pitchZone: 'FULL', lineOffsetPct: -14, lengthPct: 22 },
      { id: 'v2', angleDeg: 35, distancePct: 88, runs: 4, label: 'Inside-Out Extra Cover', pitchZone: 'FULL', lineOffsetPct: 24, lengthPct: 26 },
      { id: 'v3', angleDeg: 118, distancePct: 84, runs: 4, label: 'Late Ramp Over Third', pitchZone: 'YORKER', lineOffsetPct: 28, lengthPct: 16 },
      { id: 'v4', angleDeg: -82, distancePct: 92, runs: 6, label: 'Fine Leg Pick-Up', pitchZone: 'GOOD', lineOffsetPct: -20, lengthPct: 42 },
    ],
  },
  {
    id: 'mitchell-starc',
    name: 'Mitchell Starc',
    country: 'Australia',
    role: 'Left-Arm Strike Fast Bowler',
    jerseyNumber: 56,
    tagline: 'Late swing at 148 kph when the lights take hold.',
    careerStats: {
      matches: 72,
      runsOrWicketsLabel: 'T20I Wickets',
      runsOrWickets: '98',
      strikeRateOrEcoLabel: 'Death Economy',
      strikeRateOrEco: '8.14',
      highestLabel: 'Best',
      highest: '4/20',
    },
    careerCurve: [
      { year: '2021', rating: 78, highlight: 'World Cup new-ball spearhead' },
      { year: '2022', rating: 81, highlight: '149 kph toe-crushers at MCG' },
      { year: '2023', rating: 88, highlight: 'ODI & WTC double crown' },
      { year: '2024', rating: 90, highlight: '24M IPL surge · Finals MVP' },
      { year: '2025', rating: 92, highlight: 'Pink-ball 6/48 spell' },
      { year: '2026', rating: 94, highlight: '148 kph death-overs mastery' },
    ],
    chapters: [
      {
        roman: 'Chapter I',
        title: 'The Arc',
        narrative: 'Natural left-arm angle across right-handers before curling back into base of off stump at full tilt.',
        statLabel: 'Peak Release Speed',
        statValue: '150.4 KPH',
      },
      {
        roman: 'Chapter II',
        title: 'The Yorker',
        narrative: 'When the dew settles and batters clear the front leg, the white seam locks straight at the bootlace.',
        statLabel: 'Yorker Strike Rate',
        statValue: '11.2 BALLS',
      },
    ],
    milestones: [
      { year: '2024', title: 'Qualifier 1 Powerplay Blitz', venue: 'Ahmedabad', figure: '3/34' },
      { year: '2025', title: 'Pink-Ball Twilight Spell', venue: 'Adelaide Oval', figure: '6/48' },
    ],
    signatureShots: [
      { id: 'm1', angleDeg: 0, distancePct: 18, runs: 'W', label: 'Castled Off Stump · 148 kph', pitchZone: 'YORKER', lineOffsetPct: 2, lengthPct: 14 },
      { id: 'm2', angleDeg: 62, distancePct: 30, runs: 0, label: 'Play & Miss Corridor', pitchZone: 'GOOD', lineOffsetPct: 24, lengthPct: 46 },
    ],
  },
];

export interface ReelClip {
  id: string;
  title: string;
  match: string;
  overBall: string;
  speedKph: string;
  distanceOrSwing: string;
  commentary: string;
  caption: string;
  accentTone: 'gold' | 'crimson' | 'cyan';
  scrubberMarkers: Array<{ pct: number; label: string; kind: 'SIX' | 'FOUR' | 'WICKET' }>;
}

export const CRICKET_REELS: ReelClip[] = [
  {
    id: 'reel-verma-98m',
    title: '98-Meter Floodlit Arc',
    match: 'IND vs AUS · 17.3 Ov',
    overBall: '17.3',
    speedKph: '146 KPH',
    distanceOrSwing: '98m · 108° Launch',
    commentary: 'Full length tailing in, picked cleanly off the pads into the second tier.',
    caption: 'Caption: Ball pitches 4.1m from stumps, Verma clears front hip, launches 98m over deep square.',
    accentTone: 'gold',
    scrubberMarkers: [
      { pct: 22, label: 'Run-up', kind: 'FOUR' },
      { pct: 58, label: 'Bat Crack', kind: 'SIX' },
      { pct: 88, label: 'Upper Tier', kind: 'SIX' },
    ],
  },
  {
    id: 'reel-starc-yorker',
    title: 'The 148 kph Bootlace Yorker',
    match: 'IND vs AUS · 17.2 Ov',
    overBall: '17.2',
    speedKph: '148 KPH',
    distanceOrSwing: '1.6° Late Tail',
    commentary: 'Searing length right on the popping crease—stumps missed by a whisker.',
    caption: 'Caption: Late inward tail at 148 kph dips underneath the bat toe; batter digs it out for zero.',
    accentTone: 'cyan',
    scrubberMarkers: [
      { pct: 30, label: 'Release', kind: 'FOUR' },
      { pct: 74, label: 'Crease Jam', kind: 'WICKET' },
    ],
  },
  {
    id: 'reel-stump-shatter',
    title: 'Off Stump Cartwheels at Night',
    match: 'PAK vs AUS · 19.6 Ov',
    overBall: '19.6',
    speedKph: '144 KPH',
    distanceOrSwing: 'Middle-Off Seam',
    commentary: 'Final ball, four to tie—skids off the deck and sends the off pole flying.',
    caption: 'Caption: Full straight seam splits the gate; LED bails flash crimson as Australia seal a 4-run win.',
    accentTone: 'crimson',
    scrubberMarkers: [
      { pct: 40, label: 'Skid', kind: 'FOUR' },
      { pct: 78, label: 'Stump Shatter', kind: 'WICKET' },
    ],
  },
];

export interface TrophyAchievement {
  id: string;
  title: string;
  subtitle: string;
  commentaryLine: string;
  unlocked: boolean;
  rarity: 'GOLD' | 'CRIMSON' | 'CYAN';
}

export const INITIAL_TROPHIES: TrophyAchievement[] = [
  {
    id: 'tr-99',
    title: 'Nervous Nineties',
    subtitle: 'Witnessed a batter at 99* in the final two overs',
    commentaryLine: 'Fifty thousand quiet breaths before the hundred.',
    unlocked: true,
    rarity: 'GOLD',
  },
  {
    id: 'tr-six',
    title: 'Floodlight Breaker',
    subtitle: 'Called a Six before impact in the Bro Zone',
    commentaryLine: 'Picked the length early and cleared the roof.',
    unlocked: true,
    rarity: 'CRIMSON',
  },
  {
    id: 'tr-warroom',
    title: 'Tactician of the 19th',
    subtitle: 'Audited key-over bowling allocation in The War Room',
    commentaryLine: 'You read the captain’s move before the field shifted.',
    unlocked: false,
    rarity: 'CYAN',
  },
];
