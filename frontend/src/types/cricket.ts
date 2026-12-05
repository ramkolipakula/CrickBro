export type MatchStatus = 'CREATED' | 'IN_PROGRESS' | 'COMPLETED';
export type InningsStatus = 'NOT_STARTED' | 'IN_PROGRESS' | 'COMPLETED';
export type ExtraType = 'NONE' | 'WIDE' | 'NO_BALL' | 'BYE' | 'LEG_BYE';
export type DismissalType = 'BOWLED' | 'CAUGHT' | 'LBW' | 'RUN_OUT' | 'STUMPED' | 'HIT_WICKET';
export type ReplayMode = 'STEP' | 'FAST' | 'FULL' | 'DETERMINISTIC';
export type ReplayAction = 'START' | 'PAUSE' | 'STEP' | 'RESET';
export type ReplayStatus = 'READY' | 'RUNNING' | 'PAUSED' | 'COMPLETED' | 'FAILED';

export type MatchFormat = 'T20' | 'ODI' | 'TEST' | 'OTHER';
export type DiscoveryCategory = 'LIVE' | 'UPCOMING' | 'COMPLETED';
export type FreshnessStatus = 'FRESH' | 'STALE_CACHE' | 'RATE_LIMITED' | 'PROVIDER_ERROR' | 'UNCONFIGURED';
export type ConfidenceLevel = 'HIGH' | 'MEDIUM' | 'LOW';

export interface BatterScoreDto {
  name: string;
  runs: number;
  ballsFaced: number;
  fours: number;
  sixes: number;
  out: boolean;
  dismissalType: DismissalType | null;
}

export interface BowlerFiguresDto {
  name: string;
  legalBalls: number;
  overs: string;
  runsConceded: number;
  wickets: number;
  wides: number;
  noBalls: number;
}

export interface BallEventDto {
  eventId: string;
  idempotencyKey: string;
  matchId: string;
  inningsNumber: number;
  eventSequence: number;
  overNumber: number;
  ballNumber: number;
  batter: string;
  nonStriker: string;
  bowler: string;
  batterRuns: number;
  extras: number;
  extraType: ExtraType;
  totalRuns: number;
  legalDelivery: boolean;
  wicket: boolean;
  dismissalType: DismissalType | null;
  dismissedBatter: string | null;
  nextBatter: string | null;
  eventTimestamp: string;
}

export interface InningsDto {
  inningsNumber: number;
  battingTeam: string;
  bowlingTeam: string;
  status: InningsStatus;
  totalRuns: number;
  wickets: number;
  legalBalls: number;
  overs: string;
  wides: number;
  noBalls: number;
  byes: number;
  legByes: number;
  targetRuns: number | null;
  striker: string | null;
  nonStriker: string | null;
  currentBowler: string | null;
  batters: BatterScoreDto[];
  bowlers: BowlerFiguresDto[];
}

export interface MatchScoreResponse {
  matchId: string;
  teamA: string;
  teamB: string;
  status: MatchStatus;
  currentInningsNumber: number;
  battingTeam: string;
  bowlingTeam: string;
  runs: number;
  wickets: number;
  legalBalls: number;
  overs: string;
  target: number | null;
  requiredRuns: number | null;
  ballsRemaining: number | null;
  striker: string | null;
  nonStriker: string | null;
  currentBowler: string | null;
  winnerTeam: string | null;
  resultSummary: string | null;
  innings1: InningsDto;
  innings2: InningsDto;
  recentDeliveries: BallEventDto[];
}

export interface MatchSummaryResponse {
  matchId: string;
  teamA: string;
  teamB: string;
  battingFirstTeam: string;
  venue: string | null;
  matchDate: string | null;
  oversPerInnings: number;
  source: string;
  status: MatchStatus;
  currentInningsNumber: number;
  innings1Score: string;
  innings2Score: string | null;
  target: number | null;
  winnerTeam: string | null;
  resultSummary: string | null;
  createdAt: string;
}

export interface MatchDetailResponse {
  matchId: string;
  teamA: string;
  teamB: string;
  battingFirstTeam: string;
  venue: string | null;
  matchDate: string | null;
  oversPerInnings: number;
  source: string;
  externalMatchId: string | null;
  status: MatchStatus;
  currentInningsNumber: number;
  target: number | null;
  winnerTeam: string | null;
  resultSummary: string | null;
  innings1: InningsDto;
  innings2: InningsDto;
  recentDeliveries: BallEventDto[];
  createdAt: string;
}

export interface CreateMatchRequest {
  teamA: string;
  teamB: string;
  battingFirstTeam: string;
  venue?: string;
  matchDate?: string;
  oversPerInnings: number;
}

export interface SubmitBallEventRequest {
  idempotencyKey?: string;
  batter: string;
  nonStriker: string;
  bowler: string;
  batterRuns: number;
  extras: number;
  extraType: ExtraType;
  wicket: boolean;
  dismissalType?: DismissalType | null;
  dismissedBatter?: string | null;
  nextBatter?: string | null;
}

export interface BallEventSubmissionResponse {
  duplicate: boolean;
  event: BallEventDto;
  score: MatchScoreResponse;
}

export interface ReplayStatusResponse {
  sessionId: string;
  matchId: string;
  status: ReplayStatus;
  mode: ReplayMode;
  speedMs: number;
  currentPosition: number;
  totalEvents: number;
  progressPercent: number;
  sourceName: string | null;
  errorMessage: string | null;
  lastAppliedEvent: BallEventDto | null;
  score: MatchScoreResponse;
  updatedAt: string;
}

export interface ReplayControlRequest {
  mode?: ReplayMode;
  action?: ReplayAction;
  speedMs?: number;
  steps?: number;
}

// --- Live Cricket Provider & Intelligence Types ---

export interface TeamBadge {
  name: string;
  shortName: string;
  logoUrl: string | null;
}

export interface InningsSummary {
  inningLabel: string;
  inningsNumber: number;
  battingTeam: string;
  runs: number;
  wickets: number;
  overs: string;
  legalBalls: number;
  declared: boolean;
}

export interface NormalizedMatchSummary {
  matchId: string;
  name: string;
  format: MatchFormat;
  seriesName: string;
  seriesId: string | null;
  teams: TeamBadge[];
  venue: string | null;
  startTimeUtc: string | null;
  statusText: string;
  category: DiscoveryCategory;
  scores: InningsSummary[];
  matchStarted: boolean;
  matchEnded: boolean;
  dataSource: string;
}

export interface LiveDashboardResponse {
  configured: boolean;
  providerName: string;
  freshnessStatus: FreshnessStatus;
  lastUpdatedAt: string | null;
  providerNotice: string | null;
  hitsToday: number | null;
  hitsLimit: number | null;
  liveMatches: NormalizedMatchSummary[];
  upcomingMatches: NormalizedMatchSummary[];
  recentMatches: NormalizedMatchSummary[];
}

export interface NormalizedBatterLine {
  name: string;
  dismissalText: string;
  runs: number;
  balls: number;
  fours: number;
  sixes: number;
  strikeRate: number;
  out: boolean;
}

export interface NormalizedBowlerLine {
  name: string;
  overs: string;
  legalBalls: number;
  maidens: number;
  runsConceded: number;
  wickets: number;
  economy: number;
  wides: number;
  noBalls: number;
  maxOversAllowed: number | null;
  legalBallsRemaining: number | null;
  oversRemaining: string | null;
}

export interface NormalizedFallOfWicket {
  wicketNumber: number;
  batter: string;
  score: number;
  overs: string;
}

export interface NormalizedScorecardInnings {
  inningsNumber: number;
  inningLabel: string;
  battingTeam: string;
  bowlingTeam: string;
  runs: number;
  wickets: number;
  overs: string;
  legalBalls: number;
  batting: NormalizedBatterLine[];
  bowling: NormalizedBowlerLine[];
  fallOfWickets: NormalizedFallOfWicket[];
}

export interface NormalizedBallEntry {
  inningsNumber: number;
  over: number;
  ball: number;
  batter: string;
  bowler: string;
  runs: number;
  outcomeLabel: string;
  wicket: boolean;
  commentary: string;
}

export interface NormalizedMatchCentre {
  summary: NormalizedMatchSummary;
  currentInningsNumber: number | null;
  battingTeam: string;
  bowlingTeam: string;
  runs: number;
  wickets: number;
  legalBalls: number;
  overs: string;
  maxOvers: number | null;
  ballsRemaining: number | null;
  target: number | null;
  runsRequired: number | null;
  currentRunRate: number | null;
  requiredRunRate: number | null;
  wicketsRemaining: number | null;
  currentBatters: NormalizedBatterLine[];
  currentBowler: NormalizedBowlerLine | null;
  innings: NormalizedScorecardInnings[];
  bowlingQuota: NormalizedBowlerLine[];
  recentDeliveries: NormalizedBallEntry[];
  playingXiTeamA: string[];
  playingXiTeamB: string[];
  ballByBallAvailable: boolean;
  dataSource: string;
  lastUpdatedAt: string | null;
  freshnessStatus: FreshnessStatus;
  providerNotice: string | null;
}

export interface BowlerQuotaState {
  name: string;
  legalBallsBowled: number;
  oversBowled: string;
  maxOversAllowed: number | null;
  legalBallsRemaining: number;
  oversRemaining: string;
  runsConceded: number;
  wickets: number;
  economy: number;
  bowlingQualityScore: number;
  currentlyMidOver: boolean;
}

export interface OverBowlerAssignment {
  overNumber: number;
  bowler: string;
  probability: number;
}

export interface BowlingAllocationOption {
  rank: number;
  probability: number;
  assignments: OverBowlerAssignment[];
  rationale: string;
}

export interface KeyOverProjection {
  overNumber: number;
  projectedBowler: string;
  bowlerProbability: number;
  expectedRuns: number;
  expectedWickets: number;
  winProbabilitySwing: number;
  impactScore: number;
  opportunitySide: string;
  rationale: string;
}

export interface WinProbabilityTrendPoint {
  label: string;
  overNumber: number;
  runs: number;
  wickets: number;
  battingWinProbability: number;
  bowlingWinProbability: number;
}

export interface TurningPoint {
  overLabel: string;
  description: string;
  battingWinProbDelta: number;
}

export interface WinProbabilityReport {
  battingWinProbability: number;
  bowlingWinProbability: number;
  pressureIndex: number;
  trend: WinProbabilityTrendPoint[];
  turningPoints: TurningPoint[];
  modelNote: string;
}

export interface TacticalIntelligenceReport {
  matchId: string;
  matchTitle: string;
  dataSource: string;
  confidence: ConfidenceLevel;
  confidenceReason: string;
  winProbability: WinProbabilityReport;
  bowlingQuotas: BowlerQuotaState[];
  predictedAllocations: BowlingAllocationOption[];
  keyOver: KeyOverProjection | null;
  remainingOverProjections: KeyOverProjection[];
  tacticalExplanation: string;
  generatedAt: string;
}

export interface ScenarioQueryRequest {
  format: MatchFormat;
  inningsNumber: number;
  oversRemaining: number;
  score: number;
  target: number | null;
  wicketsRemaining: number;
  requiredRunRate: number | null;
  limit?: number;
}

export interface HistoricalScenarioMatch {
  matchId: string;
  teams: string;
  venue: string;
  matchDate: string;
  format: MatchFormat;
  inningsNumber: number;
  similarSituation: string;
  runsScoredInRemainingOvers: number;
  wicketsLostInRemainingOvers: number;
  chasingTeamWon: boolean | null;
  finalResult: string;
  similarityScore: number;
  confidence: ConfidenceLevel;
  dataSource: string;
}

export interface HistoricalScenarioSearchResponse {
  archivedMatchesCount: number;
  evaluatedSnapshotsCount: number;
  message: string;
  matches: HistoricalScenarioMatch[];
}
