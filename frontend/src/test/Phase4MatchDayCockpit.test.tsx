import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { vi } from 'vitest';
import { LiveMatchCentrePage } from '../pages/LiveMatchCentrePage';
import { useCrickBroStore } from '../store/useCrickBroStore';

describe('Phase 4 — Match Day Cockpit', () => {
  beforeEach(() => {
    window.localStorage.clear();
    useCrickBroStore.setState({
      isMuted: true,
      feedMode: 'AUTO',
      backendOnline: true,
      fallbackActive: false,
      reducedMotion: true,
      introSeen: true,
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('renders Match Day Cockpit with Pressure Mode, Momentum River, Wagon Wheel, and live Six shockwave', async () => {
    const user = userEvent.setup();

    render(
      <MemoryRouter initialEntries={['/live/sim-ind-aus-wankhede-night']}>
        <Routes>
          <Route path="/live/:matchId" element={<LiveMatchCentrePage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByTestId('live-centre-score')).toHaveTextContent('161/4');
    });

    expect(screen.getByTestId('pressure-mode-badge')).toBeInTheDocument();
    expect(screen.getByText(/PARTNERSHIP BRIDGE/i)).toBeInTheDocument();
    expect(screen.getByRole('img', { name: /win probability momentum river/i })).toBeInTheDocument();
    expect(screen.getByRole('img', { name: /interactive cricket wagon wheel shot map/i })).toBeInTheDocument();

    // Trigger Launch Six shockwave
    await user.click(screen.getByRole('button', { name: /launch six/i }));

    await waitFor(() => {
      expect(screen.getByTestId('live-centre-score')).toHaveTextContent('167/4');
    });
    expect(screen.getByTestId('ball-impact-overlay')).toHaveTextContent('MAXIMUM · SLOW-MOTION REPLAY');

    // Filter Wagon Wheel shots
    await user.click(screen.getByRole('button', { name: 'BOUNDARIES' }));
    await user.click(screen.getByRole('button', { name: 'ALL' }));
  });
});
