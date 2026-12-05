import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { vi } from 'vitest';
import { cricketApi } from '../api/client';
import { Layout } from '../components/Layout';
import { EmptyState, ErrorState, LoadingSkeleton } from '../components/StateFeedback';
import { fetchWithSimulationFallback, MOCK_LIVE_DASHBOARD } from '../data/mockCricketData';
import { useCrickBroStore } from '../store/useCrickBroStore';
import { designTokens } from '../styles/tokens';

describe('Phase 1 — Stadium at Night Design System & Layout Shell', () => {
  beforeEach(() => {
    window.localStorage.clear();
    useCrickBroStore.setState({
      isMuted: true,
      audioUnlocked: false,
      feedMode: 'AUTO',
      backendOnline: true,
      fallbackActive: false,
      lowPowerMode: false,
      reducedMotion: false,
      introSeen: true,
      replayRequested: false,
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('defines Stadium at Night tokens and Bebas Neue / Inter / JetBrains Mono typography', () => {
    expect(designTokens.brand.tagline).toBe('Feel Every Ball.');
    expect(designTokens.colors.nightPitch).toBe('#05080A');
    expect(designTokens.colors.nightTurf).toBe('#0B1410');
    expect(designTokens.colors.floodlight).toBe('#F5F3EA');
    expect(designTokens.colors.leather).toBe('#B3121E');
    expect(designTokens.colors.trophy).toBe('#E8B84A');
    expect(designTokens.colors.telemetry).toBe('#3DF0FF');
    expect(designTokens.typography.display).toContain('Bebas Neue');
    expect(designTokens.typography.body).toContain('Inter');
    expect(designTokens.typography.mono).toContain('JetBrains Mono');
  });

  it('renders Layout shell with mute button, stump feed toggle, and Simulated feed badge on fallback', async () => {
    const user = userEvent.setup();
    render(
      <MemoryRouter initialEntries={['/']}>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<div>Pitch Ready</div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    );

    expect(screen.getAllByText('CRICKBRO').length).toBeGreaterThanOrEqual(1);
    expect(screen.getAllByText('Feel Every Ball.').length).toBeGreaterThanOrEqual(1);
    expect(screen.queryByTestId('simulated-feed-badge')).not.toBeInTheDocument();

    // Toggle audio mute
    const muteBtn = screen.getByRole('button', { name: /unmute stadium sound/i });
    await user.click(muteBtn);
    expect(screen.getByRole('button', { name: /mute stadium sound/i })).toBeInTheDocument();

    // Toggle simulated feed ON via StumpToggle switch
    const simSwitch = screen.getByRole('switch', { name: /toggle simulated match feed/i });
    await user.click(simSwitch);
    expect(screen.getByTestId('simulated-feed-badge')).toHaveTextContent('Simulated feed');

    // Toggle seam cursor OFF via Footer StumpToggle switch
    const cursorSwitch = screen.getByRole('switch', { name: /toggle cricket seam cursor/i });
    await user.click(cursorSwitch);
    expect(useCrickBroStore.getState().customCursorEnabled).toBe(false);
  });

  it('automatically falls back to typed mock data when backend fails and flags simulated mode', async () => {
    vi.spyOn(cricketApi, 'getLiveDashboard').mockRejectedValueOnce(new Error('ECONNREFUSED'));

    const result = await fetchWithSimulationFallback(
      () => cricketApi.getLiveDashboard(false),
      () => MOCK_LIVE_DASHBOARD
    );

    expect(result.isSimulated).toBe(true);
    expect(result.data.liveMatches.length).toBeGreaterThan(0);
    await waitFor(() => {
      expect(useCrickBroStore.getState().fallbackActive).toBe(true);
      expect(useCrickBroStore.getState().backendOnline).toBe(false);
    });
  });

  it('renders brand-aligned cricket loader, groundsman empty state, and DRS error state', () => {
    render(
      <div>
        <LoadingSkeleton rows={1} message="Loading stadium telemetry..." />
        <EmptyState title="Empty Stands" description="No fixtures scheduled tonight." />
        <ErrorState message="Stream timed out." onRetry={vi.fn()} />
      </div>
    );

    expect(screen.getByText('Loading stadium telemetry...')).toBeInTheDocument();
    expect(screen.getByText('Empty Stands')).toBeInTheDocument();
    expect(screen.getByText("DRS Review: Umpire's Call")).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /retry/i })).toBeInTheDocument();
  });
});
