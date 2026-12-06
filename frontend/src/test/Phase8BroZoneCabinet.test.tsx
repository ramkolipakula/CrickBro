import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { BroZonePage } from '../pages/BroZonePage';
import { TrophyCabinetPage } from '../pages/TrophyCabinetPage';
import { useCrickBroStore } from '../store/useCrickBroStore';

describe('Phase 8 — Bro Zone & 3D Trophy Cabinet', () => {
  beforeEach(() => {
    useCrickBroStore.setState({ reducedMotion: true, lowPowerMode: true, isMuted: true });
  });

  it('supports live wave reactions, bat-swing shot prediction reveal, and poll voting in Bro Zone', async () => {
    const user = userEvent.setup();

    render(
      <MemoryRouter initialEntries={['/bro-zone']}>
        <Routes>
          <Route path="/bro-zone" element={<BroZonePage />} />
        </Routes>
      </MemoryRouter>
    );

    await user.click(screen.getByRole('button', { name: /six roar/i }));
    expect(screen.getByRole('button', { name: /six roar \(143\)/i })).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /swing bat to lock call/i }));
    await waitFor(() => {
      expect(screen.getByTestId('shot-call-reveal')).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /josh hazlewood/i }));
    expect(screen.getByRole('button', { name: /josh hazlewood/i })).toBeInTheDocument();
  });

  it('unlocks trophy badge with commentary banner in Trophy Cabinet', async () => {
    const user = userEvent.setup();

    render(
      <MemoryRouter initialEntries={['/cabinet']}>
        <Routes>
          <Route path="/cabinet" element={<TrophyCabinetPage />} />
        </Routes>
      </MemoryRouter>
    );

    expect(screen.getByRole('heading', { name: 'Honors Under the Lights' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /unlock badge/i }));

    expect(screen.getByTestId('trophy-unlock-banner')).toHaveTextContent(
      /Tactician of the 19th unlocked/i
    );
  });
});
