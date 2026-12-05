import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { vi } from 'vitest';
import { HistoricalReplayPage } from '../pages/HistoricalReplayPage';
import { cricketApi } from '../api/client';
import type { ReplayStatusResponse } from '../types/cricket';

const baseReplayStatus = (pos: number, runs: number, overs: string, status: ReplayStatusResponse['status']): ReplayStatusResponse => ({
  sessionId: 'sess-1',
  matchId: 'match-r1',
  status,
  mode: 'STEP',
  speedMs: 250,
  currentPosition: pos,
  totalEvents: 10,
  progressPercent: pos * 10,
  sourceName: 'sample.json',
  errorMessage: null,
  lastAppliedEvent: null,
  score: {
    matchId: 'match-r1',
    teamA: 'India',
    teamB: 'South Africa',
    status: status === 'COMPLETED' ? 'COMPLETED' : 'IN_PROGRESS',
    currentInningsNumber: 1,
    battingTeam: 'India',
    bowlingTeam: 'South Africa',
    runs,
    wickets: 0,
    legalBalls: pos,
    overs,
    target: null,
    requiredRuns: null,
    ballsRemaining: null,
    striker: 'R Sharma',
    nonStriker: 'V Kohli',
    currentBowler: 'M Jansen',
    winnerTeam: status === 'COMPLETED' ? 'India' : null,
    resultSummary: status === 'COMPLETED' ? 'India won by 2 runs' : null,
    innings1: {
      inningsNumber: 1,
      battingTeam: 'India',
      bowlingTeam: 'South Africa',
      status: 'IN_PROGRESS',
      totalRuns: runs,
      wickets: 0,
      legalBalls: pos,
      overs,
      wides: 0,
      noBalls: 0,
      byes: 0,
      legByes: 0,
      targetRuns: null,
      striker: 'R Sharma',
      nonStriker: 'V Kohli',
      currentBowler: 'M Jansen',
      batters: [],
      bowlers: [],
    },
    innings2: {
      inningsNumber: 2,
      battingTeam: 'South Africa',
      bowlingTeam: 'India',
      status: 'NOT_STARTED',
      totalRuns: 0,
      wickets: 0,
      legalBalls: 0,
      overs: '0.0',
      wides: 0,
      noBalls: 0,
      byes: 0,
      legByes: 0,
      targetRuns: null,
      striker: null,
      nonStriker: null,
      currentBowler: null,
      batters: [],
      bowlers: [],
    },
    recentDeliveries: [],
  },
  updatedAt: '2026-01-01T10:00:00Z',
});

describe('HistoricalReplayPage', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('renders replay controls and updates position & score on step forward and full replay', async () => {
    const user = userEvent.setup();

    vi.spyOn(cricketApi, 'listMatches').mockResolvedValue([
      {
        matchId: 'match-r1',
        teamA: 'India',
        teamB: 'South Africa',
        battingFirstTeam: 'India',
        venue: 'Kensington Oval',
        matchDate: '2024-06-29',
        oversPerInnings: 2,
        source: 'CRICSHEET_REPLAY',
        status: 'CREATED',
        currentInningsNumber: 1,
        innings1Score: '0/0 (0.0)',
        innings2Score: null,
        target: null,
        winnerTeam: null,
        resultSummary: null,
        createdAt: '2026-01-01T10:00:00Z',
      },
    ]);

    const listSpy = cricketApi.listMatches;

    vi.spyOn(cricketApi, 'getReplayStatus').mockResolvedValueOnce(baseReplayStatus(0, 0, '0.0', 'READY'));
    const controlSpy = vi
      .spyOn(cricketApi, 'controlReplay')
      .mockResolvedValueOnce(baseReplayStatus(1, 4, '0.1', 'PAUSED'))
      .mockResolvedValueOnce(baseReplayStatus(10, 25, '2.0', 'COMPLETED'));

    render(
      <MemoryRouter initialEntries={['/replay/match-r1']}>
        <Routes>
          <Route path="/replay/:matchId" element={<HistoricalReplayPage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByTestId('replay-position')).toHaveTextContent('0 / 10 balls');
    });
    expect(screen.getByTestId('replay-score')).toHaveTextContent('0/0');

    await user.click(screen.getByRole('button', { name: /step forward/i }));
    await waitFor(() => {
      expect(screen.getByTestId('replay-position')).toHaveTextContent('1 / 10 balls');
    });
    expect(screen.getByTestId('replay-score')).toHaveTextContent('4/0');
    expect(controlSpy).toHaveBeenCalledWith('match-r1', { mode: 'STEP', action: 'STEP', steps: 1 });

    await user.click(screen.getByRole('button', { name: /full replay/i }));
    await waitFor(() => {
      expect(screen.getByTestId('replay-position')).toHaveTextContent('10 / 10 balls');
    });
    expect(screen.getByText('India won by 2 runs')).toBeInTheDocument();
    expect(listSpy).toHaveBeenCalledTimes(1);
  });
});
