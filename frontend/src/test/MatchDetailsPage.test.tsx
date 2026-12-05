import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { vi } from 'vitest';
import { MatchDetailsPage } from '../pages/MatchDetailsPage';
import { cricketApi } from '../api/client';
import type { MatchDetailResponse, MatchScoreResponse } from '../types/cricket';

const sampleScore: MatchScoreResponse = {
  matchId: 'match-123',
  teamA: 'India',
  teamB: 'South Africa',
  status: 'IN_PROGRESS',
  currentInningsNumber: 2,
  battingTeam: 'South Africa',
  bowlingTeam: 'India',
  runs: 142,
  wickets: 4,
  legalBalls: 95,
  overs: '15.5',
  target: 177,
  requiredRuns: 35,
  ballsRemaining: 25,
  striker: 'H Klaasen',
  nonStriker: 'DA Miller',
  currentBowler: 'JJ Bumrah',
  winnerTeam: null,
  resultSummary: null,
  innings1: {
    inningsNumber: 1,
    battingTeam: 'India',
    bowlingTeam: 'South Africa',
    status: 'COMPLETED',
    totalRuns: 176,
    wickets: 7,
    legalBalls: 120,
    overs: '20.0',
    wides: 4,
    noBalls: 0,
    byes: 0,
    legByes: 2,
    targetRuns: null,
    striker: null,
    nonStriker: null,
    currentBowler: 'A Nortje',
    batters: [{ name: 'V Kohli', runs: 76, ballsFaced: 59, fours: 6, sixes: 2, out: true, dismissalType: 'CAUGHT' }],
    bowlers: [{ name: 'K Maharaj', legalBalls: 18, overs: '3.0', runsConceded: 27, wickets: 2, wides: 0, noBalls: 0 }],
  },
  innings2: {
    inningsNumber: 2,
    battingTeam: 'South Africa',
    bowlingTeam: 'India',
    status: 'IN_PROGRESS',
    totalRuns: 142,
    wickets: 4,
    legalBalls: 95,
    overs: '15.5',
    wides: 3,
    noBalls: 1,
    byes: 0,
    legByes: 1,
    targetRuns: 177,
    striker: 'H Klaasen',
    nonStriker: 'DA Miller',
    currentBowler: 'JJ Bumrah',
    batters: [{ name: 'H Klaasen', runs: 48, ballsFaced: 24, fours: 2, sixes: 5, out: false, dismissalType: null }],
    bowlers: [{ name: 'JJ Bumrah', legalBalls: 17, overs: '2.5', runsConceded: 14, wickets: 1, wides: 0, noBalls: 0 }],
  },
  recentDeliveries: [
    {
      eventId: 'ev-1',
      idempotencyKey: 'k-1',
      matchId: 'match-123',
      inningsNumber: 2,
      eventSequence: 95,
      overNumber: 15,
      ballNumber: 5,
      batter: 'H Klaasen',
      nonStriker: 'DA Miller',
      bowler: 'JJ Bumrah',
      batterRuns: 6,
      extras: 0,
      extraType: 'NONE',
      totalRuns: 6,
      legalDelivery: true,
      wicket: false,
      dismissalType: null,
      dismissedBatter: null,
      nextBatter: null,
      eventTimestamp: '2026-01-01T14:00:00Z',
    },
  ],
};

const sampleDetail: MatchDetailResponse = {
  matchId: 'match-123',
  teamA: 'India',
  teamB: 'South Africa',
  battingFirstTeam: 'India',
  venue: 'Kensington Oval',
  matchDate: '2024-06-29',
  oversPerInnings: 20,
  source: 'MANUAL',
  externalMatchId: null,
  status: 'IN_PROGRESS',
  currentInningsNumber: 2,
  target: 177,
  winnerTeam: null,
  resultSummary: null,
  innings1: sampleScore.innings1,
  innings2: sampleScore.innings2,
  recentDeliveries: sampleScore.recentDeliveries,
  createdAt: '2024-06-29T14:00:00Z',
};

describe('MatchDetailsPage', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('renders live score, wickets, overs, target, and recent deliveries', async () => {
    vi.spyOn(cricketApi, 'getMatch').mockResolvedValueOnce(sampleDetail);
    vi.spyOn(cricketApi, 'getScore').mockResolvedValueOnce(sampleScore);

    render(
      <MemoryRouter initialEntries={['/matches/match-123']}>
        <Routes>
          <Route path="/matches/:matchId" element={<MatchDetailsPage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByTestId('current-score')).toHaveTextContent('142/4');
    });
    expect(screen.getByTestId('current-overs')).toHaveTextContent('15.5 overs');
    expect(screen.getByTestId('target-score')).toHaveTextContent('177');
    expect(screen.getByText('India vs South Africa')).toBeInTheDocument();
    expect(screen.getByText(/Need 35 off 25 balls/i)).toBeInTheDocument();
  });

  it('shows error state when match fails to load', async () => {
    vi.spyOn(cricketApi, 'getMatch').mockRejectedValueOnce(new Error('Match not found'));
    vi.spyOn(cricketApi, 'getScore').mockRejectedValueOnce(new Error('Match not found'));

    render(
      <MemoryRouter initialEntries={['/matches/missing']}>
        <Routes>
          <Route path="/matches/:matchId" element={<MatchDetailsPage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText(/unable to load match/i)).toBeInTheDocument();
    });
    expect(screen.getByText('Match not found')).toBeInTheDocument();
  });
});
