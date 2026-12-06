import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { Layout } from '../components/Layout';
import { useCrickBroStore } from '../store/useCrickBroStore';

describe('Phase 9 — Performance, Accessibility, Low-Power & PWA Shell', () => {
  beforeEach(() => {
    window.localStorage.clear();
    useCrickBroStore.setState({
      introSeen: true,
      replayRequested: false,
      lowPowerMode: false,
      reducedMotion: false,
      reducedSound: false,
      isMuted: true,
    });
  });

  it('renders skip-to-content link, disables atmospheric layers in low-power mode, and toggles reduced sound', async () => {
    const user = userEvent.setup();

    render(
      <MemoryRouter initialEntries={['/']}>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<div>Pitch Content</div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    );

    expect(screen.getByRole('link', { name: /skip to pitch content/i })).toHaveAttribute('href', '#main-content');
    expect(screen.getByTestId('stadium-vignette')).toBeInTheDocument();

    // Toggle Low Power Mode ON -> disables atmospheric vignette/grain
    await user.click(screen.getByRole('switch', { name: /toggle low power mode/i }));
    expect(useCrickBroStore.getState().lowPowerMode).toBe(true);
    expect(screen.queryByTestId('stadium-vignette')).not.toBeInTheDocument();

    // Toggle Reduced Sound ON
    await user.click(screen.getByRole('switch', { name: /toggle reduced sound/i }));
    expect(useCrickBroStore.getState().reducedSound).toBe(true);
  });

  it('automatically enables low-power mode on <= 2-core devices when no prior preference exists', () => {
    window.localStorage.clear();
    const originalDescriptor = Object.getOwnPropertyDescriptor(navigator, 'hardwareConcurrency');
    Object.defineProperty(navigator, 'hardwareConcurrency', {
      configurable: true,
      get: () => 2,
    });

    try {
      render(
        <MemoryRouter initialEntries={['/']}>
          <Routes>
            <Route element={<Layout />}>
              <Route path="/" element={<div>Low Power Pitch</div>} />
            </Route>
          </Routes>
        </MemoryRouter>
      );

      expect(useCrickBroStore.getState().lowPowerMode).toBe(true);
    } finally {
      if (originalDescriptor) {
        Object.defineProperty(navigator, 'hardwareConcurrency', originalDescriptor);
      }
    }
  });
});
