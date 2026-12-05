import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { vi } from 'vitest';
import { CreateMatchPage } from '../pages/CreateMatchPage';
import { cricketApi } from '../api/client';

describe('CreateMatchPage', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('submits create match payload to API and navigates to match details', async () => {
    const user = userEvent.setup();
    const createSpy = vi.spyOn(cricketApi, 'createMatch').mockResolvedValueOnce({
      matchId: 'new-match-1',
      teamA: 'India',
      teamB: 'England',
      battingFirstTeam: 'India',
      venue: 'Eden Gardens',
      matchDate: null,
      oversPerInnings: 20,
      source: 'MANUAL',
      externalMatchId: null,
      status: 'CREATED',
      currentInningsNumber: 1,
      target: null,
      winnerTeam: null,
      resultSummary: null,
      innings1: {
        inningsNumber: 1,
        battingTeam: 'India',
        bowlingTeam: 'England',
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
      innings2: {
        inningsNumber: 2,
        battingTeam: 'England',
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
      createdAt: '2026-01-01T10:00:00Z',
    });

    render(
      <MemoryRouter initialEntries={['/matches/new']}>
        <Routes>
          <Route path="/matches/new" element={<CreateMatchPage />} />
          <Route path="/matches/:matchId" element={<div>Match Details Destination</div>} />
        </Routes>
      </MemoryRouter>
    );

    await user.type(screen.getByLabelText(/team a/i), 'India');
    await user.type(screen.getByLabelText(/team b/i), 'England');
    await user.type(screen.getByLabelText(/venue/i), 'Eden Gardens');
    await user.click(screen.getByRole('button', { name: /create match/i }));

    await waitFor(() => {
      expect(screen.getByText('Match Details Destination')).toBeInTheDocument();
    });
    expect(createSpy).toHaveBeenCalledWith({
      teamA: 'India',
      teamB: 'England',
      battingFirstTeam: 'India',
      venue: 'Eden Gardens',
      matchDate: undefined,
      oversPerInnings: 20,
    });
  });
});
