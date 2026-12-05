import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { vi } from 'vitest';
import { LiveMatchCentrePage } from '../pages/LiveMatchCentrePage';
import { cricketApi } from '../api/client';

describe('LiveMatchCentrePage', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('renders live match centre tabs, win probability, key over, and bowling quotas', async () => {
    const user = userEvent.setup();

    vi.spyOn(cricketApi, 'getLiveMatchCentre').mockResolvedValueOnce({
      summary: {
        matchId: 'live-1',
        name: 'Mumbai Indians vs RCB',
        format: 'T20',
        seriesName: 'IPL 2026',
        seriesId: 'ipl',
        teams: [
          { name: 'Mumbai Indians', shortName: 'MI', logoUrl: null },
          { name: 'RCB', shortName: 'RCB', logoUrl: null },
        ],
        venue: 'Wankhede Stadium',
        startTimeUtc: '2026-12-04T14:00:00Z',
        statusText: 'RCB need 30 runs in 18 balls',
        category: 'LIVE',
        scores: [],
        matchStarted: true,
        matchEnded: false,
        dataSource: 'PROVIDER_LIVE',
      },
      currentInningsNumber: 2,
      battingTeam: 'RCB',
      bowlingTeam: 'Mumbai Indians',
      runs: 160,
      wickets: 5,
      legalBalls: 102,
      overs: '17.0',
      maxOvers: 20,
      ballsRemaining: 18,
      target: 190,
      runsRequired: 30,
      currentRunRate: 9.41,
      requiredRunRate: 10.0,
      wicketsRemaining: 5,
      currentBatters: [
        { name: 'V Kohli', dismissalText: 'not out', runs: 68, balls: 44, fours: 7, sixes: 2, strikeRate: 154.5, out: false },
      ],
      currentBowler: {
        name: 'JJ Bumrah',
        overs: '2.0',
        legalBalls: 12,
        maidens: 0,
        runsConceded: 12,
        wickets: 2,
        economy: 6.0,
        wides: 0,
        noBalls: 0,
        maxOversAllowed: 4,
        legalBallsRemaining: 12,
        oversRemaining: '2.0',
      },
      innings: [],
      bowlingQuota: [
        {
          name: 'JJ Bumrah',
          overs: '2.0',
          legalBalls: 12,
          maidens: 0,
          runsConceded: 12,
          wickets: 2,
          economy: 6.0,
          wides: 0,
          noBalls: 0,
          maxOversAllowed: 4,
          legalBallsRemaining: 12,
          oversRemaining: '2.0',
        },
      ],
      recentDeliveries: [],
      playingXiTeamA: [],
      playingXiTeamB: [],
      ballByBallAvailable: false,
      dataSource: 'PROVIDER_LIVE',
      lastUpdatedAt: '2026-12-04T14:30:00Z',
      freshnessStatus: 'FRESH',
      providerNotice: null,
    });

    vi.spyOn(cricketApi, 'getLiveIntelligence').mockResolvedValueOnce({
      matchId: 'live-1',
      matchTitle: 'Mumbai Indians vs RCB',
      dataSource: 'PROVIDER_LIVE',
      confidence: 'MEDIUM',
      confidenceReason: '2 bowlers with observed figures.',
      winProbability: {
        battingWinProbability: 46.2,
        bowlingWinProbability: 53.8,
        pressureIndex: 64.5,
        trend: [],
        turningPoints: [],
        modelNote: 'Baseline DLS logistic model',
      },
      bowlingQuotas: [],
      predictedAllocations: [
        {
          rank: 1,
          probability: 58.0,
          assignments: [
            { overNumber: 18, bowler: 'JJ Bumrah', probability: 58.0 },
            { overNumber: 19, bowler: 'Mohammed Siraj', probability: 58.0 },
            { overNumber: 20, bowler: 'JJ Bumrah', probability: 58.0 },
          ],
          rationale: 'Reserves Bumrah for 20th over.',
        },
      ],
      keyOver: {
        overNumber: 19,
        projectedBowler: 'Mohammed Siraj',
        bowlerProbability: 62.0,
        expectedRuns: 11.4,
        expectedWickets: 0.25,
        winProbabilitySwing: 18.5,
        impactScore: 78.2,
        opportunitySide: 'BATTING_OPPORTUNITY',
        rationale: 'Siraj is projected for over 19.',
      },
      remainingOverProjections: [
        {
          overNumber: 18,
          projectedBowler: 'JJ Bumrah',
          bowlerProbability: 70.0,
          expectedRuns: 7.2,
          expectedWickets: 0.35,
          winProbabilitySwing: 14.0,
          impactScore: 60.0,
          opportunitySide: 'BOWLING_THREAT',
          rationale: 'Bumrah threat.',
        },
      ],
      tacticalExplanation: 'Key over detected: Over 19.',
      generatedAt: '2026-12-04T14:30:00Z',
    });

    vi.spyOn(cricketApi, 'getLiveSimilarMatches').mockResolvedValueOnce({
      archivedMatchesCount: 1,
      evaluatedSnapshotsCount: 2,
      message: 'Found 1 similar scenario.',
      matches: [],
    });

    render(
      <MemoryRouter initialEntries={['/live/live-1']}>
        <Routes>
          <Route path="/live/:matchId" element={<LiveMatchCentrePage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByTestId('live-centre-score')).toHaveTextContent('160/5');
    });
    expect(screen.getByTestId('batting-win-prob')).toHaveTextContent('46.2%');
    expect(screen.getByTestId('key-over-card')).toHaveTextContent('Mohammed Siraj');

    await user.click(screen.getByRole('button', { name: /scorecard/i }));
    expect(screen.getByText('Bowling Figures & Remaining Quota')).toBeInTheDocument();
  });
});
