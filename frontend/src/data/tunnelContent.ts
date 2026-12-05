export interface TunnelHighlightItem {
  id: string;
  title: string;
  matchLabel: string;
  overTag: string;
  metric: string;
  tone: 'crimson' | 'gold' | 'cyan' | 'turf';
  to: string;
}

export interface TunnelMomentItem {
  id: string;
  headline: string;
  context: string;
  swingLabel: string;
  to: string;
}

export interface TunnelStoryItem {
  id: string;
  chapter: string;
  title: string;
  excerpt: string;
  readTime: string;
  to: string;
}

const TEAM_TINTS: Array<{ match: string[]; hex: string }> = [
  { match: ['india', 'ind', 'mumbai', 'mi'], hex: '#1E5BB8' },
  { match: ['australia', 'aus', 'chennai', 'csk'], hex: '#C79624' },
  { match: ['england', 'eng', 'delhi', 'dc'], hex: '#23498C' },
  { match: ['south africa', 'rsa', 'pakistan', 'pak'], hex: '#1B7345' },
  { match: ['bengaluru', 'rcb', 'west indies', 'wi'], hex: '#B3121E' },
  { match: ['new zealand', 'nz', 'kolkata', 'kkr'], hex: '#4B5563' },
  { match: ['sri lanka', 'sl', 'afghanistan', 'afg'], hex: '#1E40AF' },
];

export function getTeamTint(teamName: string): string {
  const lower = teamName.toLowerCase();
  const found = TEAM_TINTS.find((entry) => entry.match.some((k) => lower.includes(k)));
  return found?.hex ?? '#1F7A4D';
}

export const TUNNEL_HIGHLIGHTS: TunnelHighlightItem[] = [
  {
    id: 'hl-verma-99',
    title: 'One blow away from a floodlit hundred',
    matchLabel: 'IND vs AUS · 17.3 Ov',
    overTag: 'SIX · 98m',
    metric: '146 kph picked off the pads',
    tone: 'gold',
    to: '/live/sim-ind-aus-wankhede-night',
  },
  {
    id: 'hl-starc-yorker',
    title: 'Toe-crushing tail at 148 kph',
    matchLabel: 'IND vs AUS · 17.4 Ov',
    overTag: 'DOT · YORKER',
    metric: '14 balls left · 24 needed',
    tone: 'crimson',
    to: '/live/sim-ind-aus-wankhede-night',
  },
  {
    id: 'hl-edgbaston-death',
    title: 'Edgbaston under dark cloud cover',
    matchLabel: 'ENG vs RSA · 43.2 Ov',
    overTag: 'POWERPLAY III',
    metric: 'RSA 248/6 · 6.8 RPO',
    tone: 'cyan',
    to: '/live/sim-eng-rsa-lords',
  },
  {
    id: 'hl-lahore-final',
    title: 'Four runs defended off the final over',
    matchLabel: 'PAK vs AUS · 20.0 Ov',
    overTag: 'LAST BALL',
    metric: 'AUS won by 4 runs',
    tone: 'turf',
    to: '/live/sim-pak-aus-lahore',
  },
];

export const TUNNEL_TRENDING_MOMENTS: TunnelMomentItem[] = [
  {
    id: 'tm-1',
    headline: 'Pressure spikes to 82/100 at Wankhede',
    context: 'Over 19 projected for Josh Hazlewood to protect the final six balls.',
    swingLabel: '+16.5% Win Swing',
    to: '/intelligence',
  },
  {
    id: 'tm-2',
    headline: 'Mohali 2016 ghost in the archive',
    context: '94.2% historical similarity: 24 needed from 14 balls, 6 wickets left.',
    swingLabel: '94.2% Match',
    to: '/scenarios',
  },
  {
    id: 'tm-3',
    headline: 'Death-overs seam movement',
    context: 'Late evening dew cuts swing by 18% while skidding yorkers speed up.',
    swingLabel: 'Key Over · 19',
    to: '/intelligence',
  },
  {
    id: 'tm-4',
    headline: 'MCG final-over chase precedent',
    context: '28 off 8 balls chased under floodlights with two late strikes.',
    swingLabel: '89.7% Match',
    to: '/scenarios',
  },
];

export const TUNNEL_STORIES: TunnelStoryItem[] = [
  {
    id: 'st-1',
    chapter: 'Chapter I',
    title: 'The loneliness of a batter on 99',
    excerpt: 'Fifty thousand voices go quiet the instant the bowler turns at the top of his mark.',
    readTime: '3 min read',
    to: '/players/arjun-verma',
  },
  {
    id: 'st-2',
    chapter: 'Chapter II',
    title: 'Why the 19th over decides modern chases',
    excerpt: 'When two pace bowlers share two overs left, captains play chess with field angles.',
    readTime: '4 min read',
    to: '/intelligence',
  },
  {
    id: 'st-3',
    chapter: 'Chapter III',
    title: 'Reading Cricsheet ghosts in real time',
    excerpt: 'How 28,400 historical ball snapshots surface the nearest comparable collapse or surge.',
    readTime: '5 min read',
    to: '/scenarios',
  },
];
