import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { vi } from 'vitest';
import { cricketApi } from '../api/client';
import { IntelligencePage } from '../pages/IntelligencePage';
import { useCrickBroStore } from '../store/useCrickBroStore';

describe('Phase 5 — The War Room', () => {
  beforeEach(() => {
    useCrickBroStore.setState({ reducedMotion: true, isMuted: true });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('renders War Room command center, VS fight-card slam switcher, and Run-Up Refresh', async () => {
    const user = userEvent.setup();
    vi.spyOn(cricketApi, 'getLiveDashboard').mockRejectedValueOnce(new Error('offline'));
    vi.spyOn(cricketApi, 'listMatches').mockRejectedValueOnce(new Error('offline'));

    render(
      <MemoryRouter initialEntries={['/intelligence']}>
        <Routes>
          <Route path="/intelligence" element={<IntelligencePage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByTestId('fight-card-split')).toBeInTheDocument();
    });

    expect(screen.getByText('Arjun Verma vs Mitchell Starc')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /run-up refresh/i })).toBeInTheDocument();

    // Switch head-to-head fight card matchup
    await user.click(screen.getByRole('button', { name: /IND vs AUS · Death/i }));
    expect(screen.getByText('India vs Australia (Overs 16–20)')).toBeInTheDocument();
  });
});
