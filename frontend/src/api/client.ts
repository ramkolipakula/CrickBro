import type {
  BallEventDto,
  BallEventSubmissionResponse,
  CreateMatchRequest,
  HistoricalScenarioSearchResponse,
  LiveDashboardResponse,
  MatchDetailResponse,
  MatchScoreResponse,
  MatchSummaryResponse,
  NormalizedBallEntry,
  NormalizedMatchCentre,
  ReplayControlRequest,
  ReplayStatusResponse,
  ScenarioQueryRequest,
  SubmitBallEventRequest,
  TacticalIntelligenceReport,
} from '../types/cricket';

const BASE_URL = (import.meta.env.VITE_API_BASE_URL ?? '').replace(/\/$/, '');

export class ApiError extends Error {
  status: number;
  validationErrors?: Record<string, string>;

  constructor(message: string, status: number, validationErrors?: Record<string, string>) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.validationErrors = validationErrors;
  }
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`${BASE_URL}${path}`, {
    ...init,
    headers: {
      ...(init?.body instanceof FormData ? {} : { 'Content-Type': 'application/json' }),
      ...(init?.headers ?? {}),
    },
  });

  if (!response.ok) {
    let message = `Request failed with status ${response.status}`;
    let validationErrors: Record<string, string> | undefined;
    try {
      const payload = (await response.json()) as {
        message?: string;
        validationErrors?: Record<string, string>;
      };
      if (payload.message) {
        message = payload.message;
      }
      validationErrors = payload.validationErrors ?? undefined;
    } catch {
      // Ignore non-JSON error body
    }
    throw new ApiError(message, response.status, validationErrors);
  }

  return (await response.json()) as T;
}

export const cricketApi = {
  // --- Live Provider Discovery & Match Centre ---
  getLiveDashboard(refresh = false): Promise<LiveDashboardResponse> {
    return request<LiveDashboardResponse>(`/api/live-matches/dashboard${refresh ? '?refresh=true' : ''}`);
  },

  getLiveMatchCentre(matchId: string, refresh = false): Promise<NormalizedMatchCentre> {
    return request<NormalizedMatchCentre>(`/api/live-matches/${matchId}${refresh ? '?refresh=true' : ''}`);
  },

  getLiveBallByBall(matchId: string): Promise<NormalizedBallEntry[]> {
    return request<NormalizedBallEntry[]>(`/api/live-matches/${matchId}/ball-by-ball`);
  },

  getLiveIntelligence(matchId: string): Promise<TacticalIntelligenceReport> {
    return request<TacticalIntelligenceReport>(`/api/live-matches/${matchId}/intelligence`);
  },

  getLiveSimilarMatches(matchId: string): Promise<HistoricalScenarioSearchResponse> {
    return request<HistoricalScenarioSearchResponse>(`/api/live-matches/${matchId}/similar-matches`);
  },

  // --- Historical Scenario Search ---
  searchHistoricalScenarios(payload: ScenarioQueryRequest): Promise<HistoricalScenarioSearchResponse> {
    return request<HistoricalScenarioSearchResponse>('/api/historical/scenarios/search', {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },

  getLocalIntelligence(matchId: string): Promise<TacticalIntelligenceReport> {
    return request<TacticalIntelligenceReport>(`/api/matches/${matchId}/intelligence`);
  },

  getLocalSimilarMatches(matchId: string): Promise<HistoricalScenarioSearchResponse> {
    return request<HistoricalScenarioSearchResponse>(`/api/matches/${matchId}/similar-matches`);
  },

  // --- Local / Simulation & Replay ---
  listMatches(): Promise<MatchSummaryResponse[]> {
    return request<MatchSummaryResponse[]>('/api/matches');
  },

  createMatch(payload: CreateMatchRequest): Promise<MatchDetailResponse> {
    return request<MatchDetailResponse>('/api/matches', {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },

  getMatch(matchId: string): Promise<MatchDetailResponse> {
    return request<MatchDetailResponse>(`/api/matches/${matchId}`);
  },

  getScore(matchId: string): Promise<MatchScoreResponse> {
    return request<MatchScoreResponse>(`/api/matches/${matchId}/score`);
  },

  getEvents(matchId: string): Promise<BallEventDto[]> {
    return request<BallEventDto[]>(`/api/matches/${matchId}/events`);
  },

  submitBallEvent(matchId: string, payload: SubmitBallEventRequest): Promise<BallEventSubmissionResponse> {
    return request<BallEventSubmissionResponse>(`/api/matches/${matchId}/events`, {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },

  importCricsheetJson(sourceName: string, cricsheetJson: string): Promise<ReplayStatusResponse> {
    return request<ReplayStatusResponse>('/api/replays/import', {
      method: 'POST',
      body: JSON.stringify({ sourceName, cricsheetJson }),
    });
  },

  importCricsheetFile(file: File): Promise<ReplayStatusResponse> {
    const formData = new FormData();
    formData.append('file', file);
    return request<ReplayStatusResponse>('/api/replays/import/file', {
      method: 'POST',
      body: formData,
    });
  },

  controlReplay(matchId: string, payload: ReplayControlRequest): Promise<ReplayStatusResponse> {
    return request<ReplayStatusResponse>(`/api/matches/${matchId}/replay`, {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },

  getReplayStatus(matchId: string): Promise<ReplayStatusResponse> {
    return request<ReplayStatusResponse>(`/api/matches/${matchId}/replay/status`);
  },
};
