import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { vi } from 'vitest';
import { HistoricalScenariosPage } from '../pages/HistoricalScenariosPage';
import { cricketApi } from '../api/client';

describe('HistoricalScenariosPage', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('submits scenario query and displays ranked historical matches', async () => {
    const user = userEvent.setup();
    vi.spyOn(cricketApi, 'searchHistoricalScenarios').mockResolvedValueOnce({
      archivedMatchesCount: 2,
      evaluatedSnapshotsCount: 24,
      message: 'Found 1 historically similar scenario(s).',
      matches: [
        {
          matchId: 'hist-1',
          teams: 'India vs South Africa',
          venue: 'Kensington Oval',
          matchDate: '2024-06-29',
          format: 'T20',
          inningsNumber: 2,
          similarSituation: '150/4 after 17.0 ov (target 177, need 27)',
          runsScoredInRemainingOvers: 19,
          wicketsLostInRemainingOvers: 4,
          chasingTeamWon: false,
          finalResult: 'India won by 7 runs',
          similarityScore: 86.4,
          confidence: 'HIGH',
          dataSource: 'HISTORICAL_CRICSHEET',
        },
      ],
    });

    render(
      <MemoryRouter>
        <Routes>
          <Route path="/scenarios" element={<HistoricalScenariosPage />} />
          <Route path="/" element={<HistoricalScenariosPage />} />
        </Routes>
      </MemoryRouter>
    );

    await user.click(screen.getByRole('button', { name: /search archive/i }));

    await waitFor(() => {
      expect(screen.getByText('India vs South Africa')).toBeInTheDocument();
    });
    expect(screen.getByText('86.4% match')).toBeInTheDocument();
    expect(screen.getByText('India won by 7 runs')).toBeInTheDocument();
  });
});
