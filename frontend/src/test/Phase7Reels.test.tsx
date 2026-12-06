import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ReelsPage } from '../pages/ReelsPage';
import { useCrickBroStore } from '../store/useCrickBroStore';

describe('Phase 7 — Highlights & Reels', () => {
  beforeEach(() => {
    useCrickBroStore.setState({ reducedMotion: true, isMuted: true });
  });

  it('renders vertical snap reels with ball scrubber markers, slow-mo toggle, and captions', async () => {
    const user = userEvent.setup();

    render(
      <MemoryRouter initialEntries={['/reels']}>
        <Routes>
          <Route path="/reels" element={<ReelsPage />} />
        </Routes>
      </MemoryRouter>
    );

    expect(screen.getByRole('heading', { name: 'Moments Under Floodlights' })).toBeInTheDocument();
    expect(screen.getByTestId('reel-caption-reel-verma-98m')).toBeInTheDocument();

    // Toggle Slow-Mo on first reel
    const slowMoButtons = screen.getAllByRole('button', { name: /1\.0x/i });
    await user.click(slowMoButtons[0]);
    expect(screen.getByText('0.25x SLOW-MO')).toBeInTheDocument();

    // Jump via ball-marker scrubber
    await user.click(screen.getByRole('button', { name: 'Jump to Bat Crack' }));
  });
});
