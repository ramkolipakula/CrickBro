import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { vi } from 'vitest';
import { DashboardPage } from '../pages/DashboardPage';
import { cricketApi } from '../api/client';

describe('DashboardPage', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('shows loading state and then renders matches from API', async () => {
    let resolvePromise!: (value: Awaited<ReturnType<typeof cricketApi.listMatches>>) => void;
    const pending = new Promise<Awaited<ReturnType<typeof cricketApi.listMatches>>>((resolve) => {
      resolvePromise = resolve;
    });
    vi.spyOn(cricketApi, 'listMatches').mockReturnValueOnce(pending);

    render(
      <MemoryRouter>
        <Routes>
          <Route path="/" element={<DashboardPage />} />
        </Routes>
      </MemoryRouter>
    );

    expect(screen.getByText(/loading matches from backend/i)).toBeInTheDocument();

    resolvePromise([
      {
        matchId: 'match-1',
        teamA: 'India',
        teamB: 'Australia',
        battingFirstTeam: 'India',
        venue: 'MCG',
        matchDate: '2026-04-01',
        oversPerInnings: 20,
        source: 'MANUAL',
        status: 'IN_PROGRESS',
        currentInningsNumber: 2,
        innings1Score: '185/4 (20.0)',
        innings2Score: '102/2 (11.3)',
        target: 186,
        winnerTeam: null,
        resultSummary: null,
        createdAt: '2026-04-01T10:00:00Z',
      },
    ]);

    await waitFor(() => {
      expect(screen.getByText('India vs Australia')).toBeInTheDocument();
    });
    expect(screen.getByText('185/4 (20.0)')).toBeInTheDocument();
    expect(screen.getByText('102/2 (11.3)')).toBeInTheDocument();
  });

  it('renders error state when API fails', async () => {
    vi.spyOn(cricketApi, 'listMatches').mockRejectedValueOnce(new Error('Backend offline'));

    render(
      <MemoryRouter>
        <Routes>
          <Route path="/" element={<DashboardPage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText(/unable to load matches/i)).toBeInTheDocument();
    });
    expect(screen.getByText('Backend offline')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /retry/i })).toBeInTheDocument();
  });
});
