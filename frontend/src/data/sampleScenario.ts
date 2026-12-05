import type {
  HistoricalScenarioSearchResponse,
  TacticalIntelligenceReport,
} from '../types/cricket';

/**
 * Clearly labeled demonstration scenario used ONLY for educational preview
 * when no active live match is selected or available.
 * Never presented as live fixture data.
 */
export const SAMPLE_INTELLIGENCE_SCENARIO: TacticalIntelligenceReport = {
  matchId: 'sample-demo-t20',
  matchTitle: 'Sample Chase Scenario · 160/5 chasing 190 (17.0 ov)',
  dataSource: 'SAMPLE_DEMONSTRATION',
  confidence: 'HIGH',
  confidenceReason:
    'Illustrative example using remaining bowling quotas (Bumrah 2 overs left, Siraj 1 over left).',
  winProbability: {
    battingWinProbability: 44.5,
    bowlingWinProbability: 55.5,
    pressureIndex: 72.0,
    trend: [
      { label: 'Ov 12', overNumber: 12, runs: 102, wickets: 3, battingWinProbability: 58.0, bowlingWinProbability: 42.0 },
      { label: 'Ov 14', overNumber: 14, runs: 121, wickets: 4, battingWinProbability: 51.0, bowlingWinProbability: 49.0 },
      { label: 'Ov 16', overNumber: 16, runs: 146, wickets: 5, battingWinProbability: 41.0, bowlingWinProbability: 59.0 },
      { label: 'Ov 17', overNumber: 17, runs: 160, wickets: 5, battingWinProbability: 44.5, bowlingWinProbability: 55.5 },
    ],
    turningPoints: [
      {
        overLabel: 'Over 15.4',
        description: 'Key middle-order wicket slowed scoring momentum as required rate crossed 10.0.',
        battingWinProbDelta: -11.5,
      },
      {
        overLabel: 'Over 16.6',
        description: 'Late boundary kept the chase within 30 runs off the final 18 deliveries.',
        battingWinProbDelta: +3.5,
      },
    ],
    modelNote: 'Sample demonstration estimate · Not a live match feed',
  },
  bowlingQuotas: [
    {
      name: 'JJ Bumrah',
      legalBallsBowled: 12,
      oversBowled: '2.0',
      maxOversAllowed: 4,
      legalBallsRemaining: 12,
      oversRemaining: '2.0',
      runsConceded: 13,
      wickets: 2,
      economy: 6.5,
      bowlingQualityScore: 92,
      currentlyMidOver: false,
    },
    {
      name: 'Mohammed Siraj',
      legalBallsBowled: 18,
      oversBowled: '3.0',
      maxOversAllowed: 4,
      legalBallsRemaining: 6,
      oversRemaining: '1.0',
      runsConceded: 29,
      wickets: 1,
      economy: 9.67,
      bowlingQualityScore: 71,
      currentlyMidOver: false,
    },
  ],
  predictedAllocations: [
    {
      rank: 1,
      probability: 64.0,
      assignments: [
        { overNumber: 18, bowler: 'JJ Bumrah', probability: 64.0 },
        { overNumber: 19, bowler: 'Mohammed Siraj', probability: 64.0 },
        { overNumber: 20, bowler: 'JJ Bumrah', probability: 64.0 },
      ],
      rationale:
        'Reserves Bumrah for the 20th over while preventing consecutive overs by the same bowler.',
    },
    {
      rank: 2,
      probability: 24.0,
      assignments: [
        { overNumber: 18, bowler: 'Mohammed Siraj', probability: 24.0 },
        { overNumber: 19, bowler: 'JJ Bumrah', probability: 24.0 },
        { overNumber: 20, bowler: 'All-rounder / Pace', probability: 24.0 },
      ],
      rationale: 'Alternative sequence if the captain attacks early in Over 18 with Siraj.',
    },
  ],
  keyOver: {
    overNumber: 19,
    projectedBowler: 'Mohammed Siraj',
    bowlerProbability: 64.0,
    expectedRuns: 11.8,
    expectedWickets: 0.24,
    winProbabilitySwing: 19.4,
    impactScore: 81.5,
    opportunitySide: 'BATTING_OPPORTUNITY',
    rationale:
      'CrickBro estimates Bumrah will be held for the 20th over, making the 19th over against Siraj the highest-leverage scoring window.',
  },
  remainingOverProjections: [
    {
      overNumber: 18,
      projectedBowler: 'JJ Bumrah',
      bowlerProbability: 64.0,
      expectedRuns: 7.4,
      expectedWickets: 0.34,
      winProbabilitySwing: 15.2,
      impactScore: 74.0,
      opportunitySide: 'BOWLING_THREAT',
      rationale: 'Death-bowling yorker specialist limits boundary options.',
    },
    {
      overNumber: 19,
      projectedBowler: 'Mohammed Siraj',
      bowlerProbability: 64.0,
      expectedRuns: 11.8,
      expectedWickets: 0.24,
      winProbabilitySwing: 19.4,
      impactScore: 81.5,
      opportunitySide: 'BATTING_OPPORTUNITY',
      rationale: 'Primary scoring opportunity before the final over.',
    },
    {
      overNumber: 20,
      projectedBowler: 'JJ Bumrah',
      bowlerProbability: 64.0,
      expectedRuns: 8.6,
      expectedWickets: 0.42,
      winProbabilitySwing: 21.0,
      impactScore: 79.0,
      opportunitySide: 'BOWLING_THREAT',
      rationale: 'Final over decider with highest wicket risk.',
    },
  ],
  tacticalExplanation:
    '30 runs needed from 18 balls with 5 wickets left. One bowler has two overs remaining and another has one. CrickBro estimates which over offers the best scoring opportunity.',
  generatedAt: '2026-12-06T00:00:00Z',
};

export const SAMPLE_HISTORICAL_PREVIEW: HistoricalScenarioSearchResponse = {
  archivedMatchesCount: 1,
  evaluatedSnapshotsCount: 12,
  message: 'Sample illustration of how CrickBro matches a chase state against archived Cricsheet innings.',
  matches: [
    {
      matchId: 'sample-hist-1',
      teams: 'Sample Illustration · T20 Chase Benchmark',
      venue: 'Import Cricsheet JSON in Historical Matches to search your real archive',
      matchDate: '2024-06-29',
      format: 'T20',
      inningsNumber: 2,
      similarSituation: '150/4 after 17.0 ov (target 177, need 27 off 18 balls)',
      runsScoredInRemainingOvers: 19,
      wicketsLostInRemainingOvers: 4,
      chasingTeamWon: false,
      finalResult: 'Defending side won by 7 runs',
      similarityScore: 86.4,
      confidence: 'HIGH',
      dataSource: 'SAMPLE_ILLUSTRATION',
    },
  ],
};
