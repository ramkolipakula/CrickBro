import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { Layout } from './components/Layout';
import { BroZonePage } from './pages/BroZonePage';
import { CreateMatchPage } from './pages/CreateMatchPage';
import { DashboardPage } from './pages/DashboardPage';
import { HistoricalReplayPage } from './pages/HistoricalReplayPage';
import { HistoricalScenariosPage } from './pages/HistoricalScenariosPage';
import { HomePage } from './pages/HomePage';
import { IntelligencePage } from './pages/IntelligencePage';
import { LiveDiscoveryPage } from './pages/LiveDiscoveryPage';
import { LiveMatchCentrePage } from './pages/LiveMatchCentrePage';
import { MatchDetailsPage } from './pages/MatchDetailsPage';
import { PlayerBiopicPage } from './pages/PlayerBiopicPage';
import { ReelsPage } from './pages/ReelsPage';
import { ReplayResultsPage } from './pages/ReplayResultsPage';
import { TrophyCabinetPage } from './pages/TrophyCabinetPage';

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: 1,
      staleTime: 10_000,
      refetchOnWindowFocus: false,
    },
  },
});

export function AppRoutes() {
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route path="/" element={<HomePage />} />
        <Route path="/matches" element={<LiveDiscoveryPage />} />
        <Route path="/live/:matchId" element={<LiveMatchCentrePage />} />
        <Route path="/intelligence" element={<IntelligencePage />} />
        <Route path="/scenarios" element={<HistoricalScenariosPage />} />
        <Route path="/historical" element={<HistoricalScenariosPage />} />
        <Route path="/simulation" element={<DashboardPage />} />
        <Route path="/matches/new" element={<CreateMatchPage />} />
        <Route path="/matches/:matchId" element={<MatchDetailsPage />} />
        <Route path="/replay" element={<HistoricalReplayPage />} />
        <Route path="/replay/:matchId" element={<HistoricalReplayPage />} />
        <Route path="/replay/results" element={<ReplayResultsPage />} />
        <Route path="/replay/:matchId/results" element={<ReplayResultsPage />} />
        <Route path="/players" element={<PlayerBiopicPage />} />
        <Route path="/players/:playerId" element={<PlayerBiopicPage />} />
        <Route path="/reels" element={<ReelsPage />} />
        <Route path="/bro-zone" element={<BroZonePage />} />
        <Route path="/cabinet" element={<TrophyCabinetPage />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Route>
    </Routes>
  );
}

export default function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <AppRoutes />
      </BrowserRouter>
    </QueryClientProvider>
  );
}
