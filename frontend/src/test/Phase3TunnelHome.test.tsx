import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { vi } from 'vitest';
import { cricketApi } from '../api/client';
import { HomePage } from '../pages/HomePage';
import { LiveDiscoveryPage } from '../pages/LiveDiscoveryPage';
import { useCrickBroStore } from '../store/useCrickBroStore';

describe('Phase 3 — The Tunnel Home & Discovery Fallback', () => {
  beforeEach(() => {
    window.localStorage.clear();
    useCrickBroStore.setState({
      feedMode: 'AUTO',
      backendOnline: true,
      fallbackActive: false,
      reducedMotion: true,
      introSeen: true,
      replayRequested: false,
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('renders Tunnel hero, 4 horizontal scroll rails, and falls back to simulated poster when backend is down', async () => {
    vi.spyOn(cricketApi, 'getLiveDashboard').mockRejectedValueOnce(new Error('Network down'));
    vi.spyOn(cricketApi, 'getLiveIntelligence').mockRejectedValueOnce(new Error('Network down'));

    render(
      <MemoryRouter>
        <Routes>
          <Route path="/" element={<HomePage />} />
        </Routes>
      </MemoryRouter>
    );

    expect(screen.getByText(/Under the lights,/i)).toBeInTheDocument();
    expect(screen.getByText(/legends are made\./i)).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByTestId('movie-poster-match-card')).toBeInTheDocument();
    });

    // Check 4 accessible horizontal rails
    expect(screen.getByRole('region', { name: /live and upcoming cricket matches/i })).toBeInTheDocument();
    expect(screen.getByRole('region', { name: /match highlights/i })).toBeInTheDocument();
    expect(screen.getByRole('region', { name: /trending tactical moments/i })).toBeInTheDocument();
    expect(screen.getByRole('region', { name: /cricket cinema stories/i })).toBeInTheDocument();

    // Simulated fallback flagged visibly
    expect(useCrickBroStore.getState().fallbackActive).toBe(true);
    expect(screen.getByText('Simulated feed')).toBeInTheDocument();
  });

  it('falls back cleanly to simulated fixtures on LiveDiscoveryPage when backend request rejects', async () => {
    vi.spyOn(cricketApi, 'getLiveDashboard').mockRejectedValueOnce(new Error('Connection refused'));

    render(
      <MemoryRouter initialEntries={['/matches']}>
        <Routes>
          <Route path="/matches" element={<LiveDiscoveryPage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Simulated feed')).toBeInTheDocument();
    });
    expect(screen.getAllByText('India').length).toBeGreaterThanOrEqual(1);
  });
});
