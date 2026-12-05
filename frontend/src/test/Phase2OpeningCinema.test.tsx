import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { vi } from 'vitest';
import { Layout } from '../components/Layout';
import { OpeningCinemaScene } from '../experience/OpeningCinemaScene';
import { useCrickBroStore } from '../store/useCrickBroStore';

describe('Phase 2 — Cinematic Opening Scene & Precision Cursor', () => {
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
      customCursorEnabled: true,
      introSeen: false,
      replayRequested: false,
    });
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it('renders audio unlock gate on first visit and remembers skip choice', async () => {
    const user = userEvent.setup();
    render(<OpeningCinemaScene />);

    expect(screen.getByTestId('opening-cinema')).toBeInTheDocument();
    expect(screen.getByText(/STADIUM TUNNEL/i)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /tap to enter the stadium/i })).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /skip straight in/i }));
    expect(useCrickBroStore.getState().introSeen).toBe(true);
    expect(screen.queryByTestId('opening-cinema')).not.toBeInTheDocument();
  });

  it('enters 2.39:1 playback with audio unlocked on Tap to enter the stadium and reveals Skip after 2s', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });

    render(<OpeningCinemaScene />);
    await user.click(screen.getByRole('button', { name: /tap to enter the stadium/i }));

    expect(useCrickBroStore.getState().isMuted).toBe(false);
    expect(screen.getByText(/2\.39:1 · FLOODLIGHT FEED/i)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^skip$/i })).not.toBeInTheDocument();

    await act(async () => {
      vi.advanceTimersByTime(2250);
    });

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /^skip$/i })).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /^skip$/i }));
    expect(useCrickBroStore.getState().introSeen).toBe(true);
    expect(screen.queryByTestId('opening-cinema')).not.toBeInTheDocument();
  });

  it('renders calm static title card when reducedMotion is enabled', async () => {
    const user = userEvent.setup();
    useCrickBroStore.setState({ reducedMotion: true, introSeen: false });

    render(<OpeningCinemaScene />);
    expect(screen.getByRole('heading', { name: 'CRICKBRO' })).toBeInTheDocument();
    expect(screen.getByText('Feel Every Ball.')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /enter the stadium/i }));
    expect(useCrickBroStore.getState().introSeen).toBe(true);
  });

  it('allows replaying the opening scene from the Navbar Intro button', async () => {
    const user = userEvent.setup();
    useCrickBroStore.setState({ introSeen: true, replayRequested: false });

    render(
      <MemoryRouter initialEntries={['/']}>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<div>Home Surface</div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    );

    expect(screen.queryByTestId('opening-cinema')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /replay opening scene/i }));

    await waitFor(() => {
      expect(screen.getByTestId('opening-cinema')).toBeInTheDocument();
    });
  });
});
