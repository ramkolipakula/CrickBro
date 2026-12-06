import { Suspense, lazy } from 'react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { Layout } from './components/Layout';
import { LoadingSkeleton } from './components/StateFeedback';
import { HomePage } from './pages/HomePage';

const LiveDiscoveryPage = lazy(() =>
  import('./pages/LiveDiscoveryPage').then((m) => ({ default: m.LiveDiscoveryPage }))
);
const LiveMatchCentrePage = lazy(() =>
  import('./pages/LiveMatchCentrePage').then((m) => ({ default: m.LiveMatchCentrePage }))
);
const IntelligencePage = lazy(() =>
  import('./pages/IntelligencePage').then((m) => ({ default: m.IntelligencePage }))
);
const HistoricalScenariosPage = lazy(() =>
  import('./pages/HistoricalScenariosPage').then((m) => ({ default: m.HistoricalScenariosPage }))
);
const DashboardPage = lazy(() =>
  import('./pages/DashboardPage').then((m) => ({ default: m.DashboardPage }))
);
const CreateMatchPage = lazy(() =>
  import('./pages/CreateMatchPage').then((m) => ({ default: m.CreateMatchPage }))
);
const MatchDetailsPage = lazy(() =>
  import('./pages/MatchDetailsPage').then((m) => ({ default: m.MatchDetailsPage }))
);
const HistoricalReplayPage = lazy(() =>
  import('./pages/HistoricalReplayPage').then((m) => ({ default: m.HistoricalReplayPage }))
);
const ReplayResultsPage = lazy(() =>
  import('./pages/ReplayResultsPage').then((m) => ({ default: m.ReplayResultsPage }))
);
const PlayerBiopicPage = lazy(() =>
  import('./pages/PlayerBiopicPage').then((m) => ({ default: m.PlayerBiopicPage }))
);
const ReelsPage = lazy(() =>
  import('./pages/ReelsPage').then((m) => ({ default: m.ReelsPage }))
);
const BroZonePage = lazy(() =>
  import('./pages/BroZonePage').then((m) => ({ default: m.BroZonePage }))
);
const TrophyCabinetPage = lazy(() =>
  import('./pages/TrophyCabinetPage').then((m) => ({ default: m.TrophyCabinetPage }))
);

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
    <Suspense fallback={<LoadingSkeleton rows={3} message="Entering scene..." />}>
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
    </Suspense>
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
