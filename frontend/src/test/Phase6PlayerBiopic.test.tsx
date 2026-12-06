import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { PlayerBiopicPage } from '../pages/PlayerBiopicPage';
import { useCrickBroStore } from '../store/useCrickBroStore';

describe('Phase 6 — Player Biopic', () => {
  beforeEach(() => {
    useCrickBroStore.setState({ reducedMotion: true, isMuted: true });
  });

  it('renders scroll chapters, self-drawing career graph, shot map, and gold milestones with player switcher', async () => {
    const user = userEvent.setup();

    render(
      <MemoryRouter initialEntries={['/players/arjun-verma']}>
        <Routes>
          <Route path="/players/:playerId" element={<PlayerBiopicPage />} />
        </Routes>
      </MemoryRouter>
    );

    expect(screen.getByRole('heading', { name: 'Arjun Verma' })).toBeInTheDocument();
    expect(screen.getByText('Chapter I')).toBeInTheDocument();
    expect(screen.getByText('99* Under Floodlights')).toBeInTheDocument();
    expect(screen.getByRole('img', { name: /career impact trajectory/i })).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Mitchell Starc' }));
    expect(screen.getByRole('heading', { name: 'Mitchell Starc' })).toBeInTheDocument();
    expect(screen.getByText('Pink-Ball Twilight Spell')).toBeInTheDocument();
  });
});
