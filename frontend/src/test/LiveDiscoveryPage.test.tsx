import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { vi } from 'vitest';
import { LiveDiscoveryPage } from '../pages/LiveDiscoveryPage';
import { cricketApi } from '../api/client';

describe('LiveDiscoveryPage', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('displays clear server configuration notice without fake matches when API key is missing', async () => {
    vi.spyOn(cricketApi, 'getLiveDashboard').mockResolvedValueOnce({
      configured: false,
      providerName: 'cricketdata',
      freshnessStatus: 'UNCONFIGURED',
      lastUpdatedAt: null,
      providerNotice: 'CRICKET_API_KEY is not configured on the backend server.',
      hitsToday: null,
      hitsLimit: null,
      liveMatches: [],
      upcomingMatches: [],
      recentMatches: [],
    });

    render(
      <MemoryRouter>
        <Routes>
          <Route path="/" element={<LiveDiscoveryPage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByTestId('unconfigured-banner')).toBeInTheDocument();
    });
    expect(screen.getByTestId('freshness-badge')).toHaveTextContent('UNCONFIGURED');
    expect(screen.getByText(/CRICKET_API_KEY is not configured/i)).toBeInTheDocument();
  });

  it('automatically displays live, upcoming, and recent matches from backend provider', async () => {
    vi.spyOn(cricketApi, 'getLiveDashboard').mockResolvedValueOnce({
      configured: true,
      providerName: 'cricketdata',
      freshnessStatus: 'FRESH',
      lastUpdatedAt: '2026-12-04T03:00:00Z',
      providerNotice: null,
      hitsToday: 5,
      hitsLimit: 100,
      liveMatches: [
        {
          matchId: 'live-1',
          name: 'Mumbai Indians vs Royal Challengers Bengaluru',
          format: 'T20',
          seriesName: 'IPL 2026',
          seriesId: 'ipl-2026',
          teams: [
            { name: 'Mumbai Indians', shortName: 'MI', logoUrl: null },
            { name: 'Royal Challengers Bengaluru', shortName: 'RCB', logoUrl: null },
          ],
          venue: 'Wankhede Stadium',
          startTimeUtc: '2026-12-04T14:00:00Z',
          statusText: 'RCB need 30 off 18 balls',
          category: 'LIVE',
          scores: [
            { inningLabel: 'MI', inningsNumber: 1, battingTeam: 'Mumbai Indians', runs: 189, wickets: 6, overs: '20.0', legalBalls: 120, declared: false },
            { inningLabel: 'RCB', inningsNumber: 2, battingTeam: 'Royal Challengers Bengaluru', runs: 160, wickets: 5, overs: '17.0', legalBalls: 102, declared: false },
          ],
          matchStarted: true,
          matchEnded: false,
          dataSource: 'PROVIDER_LIVE',
        },
      ],
      upcomingMatches: [
        {
          matchId: 'up-1',
          name: 'India vs New Zealand',
          format: 'T20',
          seriesName: 'NZ Tour of India',
          seriesId: 'nz-ind',
          teams: [
            { name: 'India', shortName: 'IND', logoUrl: null },
            { name: 'New Zealand', shortName: 'NZ', logoUrl: null },
          ],
          venue: 'Eden Gardens',
          startTimeUtc: '2026-12-10T13:30:00Z',
          statusText: 'Scheduled',
          category: 'UPCOMING',
          scores: [],
          matchStarted: false,
          matchEnded: false,
          dataSource: 'PROVIDER_LIVE',
        },
      ],
      recentMatches: [],
    });

    render(
      <MemoryRouter>
        <Routes>
          <Route path="/" element={<LiveDiscoveryPage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Mumbai Indians')).toBeInTheDocument();
    });
    expect(screen.getByText('Royal Challengers Bengaluru')).toBeInTheDocument();
    expect(screen.getByText('RCB need 30 off 18 balls')).toBeInTheDocument();
    expect(screen.getByText('India')).toBeInTheDocument();
    expect(screen.getByText('Provider Quota: 5 / 100 hits')).toBeInTheDocument();
  });
});
