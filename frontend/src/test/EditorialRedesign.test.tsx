import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { vi } from 'vitest';
import { cricketApi } from '../api/client';
import { BeginnerTooltip } from '../components/BeginnerTooltip';
import { LiquidVessel } from '../components/LiquidVessel';
import { OpeningCurtain } from '../components/OpeningCurtain';
import { HomePage } from '../pages/HomePage';
import { IntelligencePage } from '../pages/IntelligencePage';

describe('CrickBro Editorial Redesign Components & Pages', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    window.sessionStorage.clear();
  });

  it('renders OpeningCurtain and dismisses cleanly on Explore Matches', async () => {
    const user = userEvent.setup();
    const onExplore = vi.fn();
    render(
      <OpeningCurtain
        forceOpen
        onExploreMatches={onExplore}
        onSeeHowItWorks={vi.fn()}
      />
    );

    expect(screen.getByText('Every match has a moment.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /explore matches/i }));
    expect(onExplore).toHaveBeenCalledTimes(1);
    expect(screen.queryByTestId('opening-curtain')).not.toBeInTheDocument();
  });

  it('opens and closes BeginnerTooltip via keyboard and button', async () => {
    const user = userEvent.setup();
    render(<BeginnerTooltip term="Required Run Rate" />);

    const trigger = screen.getByRole('button', { name: /explain required run rate/i });
    await user.click(trigger);
    expect(screen.getByRole('dialog')).toHaveTextContent(
      /how many runs the batting team must score per over/i
    );

    await user.keyboard('{Escape}');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('renders LiquidVessel with bound percentage and accessible label', () => {
    render(<LiquidVessel percentage={64.2} label="Batting Win" testId="vessel-val" />);
    expect(screen.getByTestId('vessel-val')).toHaveTextContent('64.2%');
    expect(screen.getByRole('img', { name: /batting win: 64.2%/i })).toBeInTheDocument();
  });

  it('renders HomePage Tunnel hero and live match poster from API', async () => {
    window.sessionStorage.setItem('crickbro_opening_seen_v1', '1');
    vi.spyOn(cricketApi, 'getLiveDashboard').mockResolvedValueOnce({
      configured: true,
      providerName: 'cricketdata',
      freshnessStatus: 'FRESH',
      lastUpdatedAt: '2026-12-06T01:00:00Z',
      providerNotice: null,
      hitsToday: 3,
      hitsLimit: 100,
      liveMatches: [
        {
          matchId: 'live-test-1',
          name: 'India vs Australia',
          format: 'TEST',
          seriesName: 'Border-Gavaskar Trophy',
          seriesId: 'bgt',
          teams: [
            { name: 'India', shortName: 'IND', logoUrl: null },
            { name: 'Australia', shortName: 'AUS', logoUrl: null },
          ],
          venue: 'MCG',
          startTimeUtc: '2026-12-06T00:00:00Z',
          statusText: 'Day 3 · India lead by 84 runs',
          category: 'LIVE',
          scores: [
            { inningLabel: 'IND', inningsNumber: 1, battingTeam: 'India', runs: 312, wickets: 7, overs: '88.2', legalBalls: 530, declared: false },
          ],
          matchStarted: true,
          matchEnded: false,
          dataSource: 'PROVIDER_LIVE',
        },
      ],
      upcomingMatches: [],
      recentMatches: [],
    });
    vi.spyOn(cricketApi, 'getLiveIntelligence').mockRejectedValueOnce(new Error('Not ready'));

    render(
      <MemoryRouter>
        <Routes>
          <Route path="/" element={<HomePage />} />
        </Routes>
      </MemoryRouter>
    );

    expect(screen.getByText(/Under the lights,/i)).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getAllByText('India').length).toBeGreaterThanOrEqual(1);
    });
    expect(screen.getAllByText('Day 3 · India lead by 84 runs').length).toBeGreaterThanOrEqual(1);
    expect(screen.getByTestId('movie-poster-match-card')).toBeInTheDocument();
  });

  it('renders IntelligencePage in clearly labeled Sample Demonstration Mode when no live matches exist', async () => {
    vi.spyOn(cricketApi, 'getLiveDashboard').mockResolvedValueOnce({
      configured: false,
      providerName: 'cricketdata',
      freshnessStatus: 'UNCONFIGURED',
      lastUpdatedAt: null,
      providerNotice: 'Not configured',
      hitsToday: null,
      hitsLimit: null,
      liveMatches: [],
      upcomingMatches: [],
      recentMatches: [],
    });
    vi.spyOn(cricketApi, 'listMatches').mockResolvedValueOnce([]);

    render(
      <MemoryRouter initialEntries={['/intelligence']}>
        <Routes>
          <Route path="/intelligence" element={<IntelligencePage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText(/Sample Demonstration Mode:/i)).toBeInTheDocument();
    });
    expect(screen.getByTestId('batting-win-prob')).toHaveTextContent('44.5%');
  });
});
