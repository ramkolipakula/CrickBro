# CrickBro — System Architecture

## Architectural Style

CrickBro follows a **modular monolith** architecture using **Spring Boot 3.4.3** (Java 21 target / JDK 17 fallback profile) + **PostgreSQL 16 + Flyway** on the backend and **React 19 + TypeScript + Vite 6 + Tailwind CSS** on the frontend.

```text
+-------------------------------------------------------------------+
|                   React 19 + TypeScript Frontend                  |
|  Home / Live Fixtures / Match Centre / Intelligence / Scenarios   |
|  Historical Replay & Import / Simulation Lab / (Phases 2-4 UI)    |
+---------------------------------+---------------------------------+
                                  | REST (JSON) over /api/**
                                  | (Future Ph 3/4: WS + WebRTC media)
+---------------------------------v---------------------------------+
|                Spring Boot Modular Monolith (:8080)               |
|                                                                   |
|  [cricketdata]        CricketDataOrgProvider -> CricketDataCache  |
|  [domain]             Pure MatchEngine (T20, ODI, Test)           |
|  [service]            MatchService, CricsheetParser, ReplayService|
|  [historical]         PlayerMatchupService, HistoricalScenarioSvc |
|                       TacticalEventExtractor, HistoricalTactical  |
|  [intelligence]       BowlingQuotaCalc, BowlingAllocationPredictor|
|                       KeyOverAnalyzer, WinProbabilityService      |
|                       WinProbabilityEvaluator (Backtesting)       |
|  [persistence]        JPA Entities + Spring Data Repositories     |
+---------------------------------+---------------------------------+
                                  | JDBC + Flyway Migrations
+---------------------------------v---------------------------------+
|                PostgreSQL (Docker or EmbeddedPostgres)            |
|  matches, innings, ball_events, replay_sessions, players,         |
|  player_aliases, player_matchup_stats, historical_tactical_events |
+-------------------------------------------------------------------+
```

---

## Backend Module Boundaries

1. **`com.crickbro.domain` (Pure Domain Core)**
   - Zero Spring, HTTP, or JPA dependencies.
   - Deterministic `MatchEngine` processes `BallEvent`s and explicit match-level lifecycle transitions (`declareInnings`, `concludeAsDraw`, `enforceFollowOn`) across **T20**, **ODI**, and **Test (up to 4 innings)** formats.
   - `Overs` enforces exact integer legal-ball arithmetic (`17 legal balls = "2.5"`).

2. **`com.crickbro.cricketdata` (External Live Cricket Provider Isolation)**
   - Behind `CricketDataProvider` interface; `CricketDataOrgProvider` isolates CricAPI v1 JSON parsing and keeps `CRICKET_API_KEY` strictly server-side.
   - `CricketDataCacheService` manages TTL caches, scheduled refreshes, rate-limit detection, exponential backoff, and stale-cache preservation.

3. **`com.crickbro.service` (Application Workflows & Ingestion)**
   - `MatchService`: Pessimistic row-locked (`SELECT ... FOR UPDATE`) idempotent ball event recording and state reconstruction.
   - `CricsheetParser`: Multi-format (`T20`, `IT20`, `ODI`, `ODM`, `TEST`, `MDM`) Cricsheet v1.0/v1.1 parser extracting teams, venue, dates, competition, season, registry player IDs, outcomes, declarations, follow-on, extras breakdowns, fielders, and wickets.
   - `ReplayService` & `HistoricalIngestionService`: Single/batch/.zip Cricsheet import with SHA-256 duplicate detection, deterministic replay sessions, and rollup synchronization (`MatchAnalyticsSyncService`).

4. **`com.crickbro.historical` (Player Identity, Matchups, Tactical Precedents & Scenario Search)**
   - `PlayerDirectoryService`: Resolves Cricsheet registry IDs and name aliases into canonical `PlayerEntity` records.
   - `PlayerMatchupService`: Aggregates authentic batter-vs-bowler performance from persisted canonical matches with format, competition, season, and date-range filters.
   - `TacticalEventExtractor` & `HistoricalTacticalService`: Extracts structured over-by-over tactical states/outcomes and retrieves comparable historical captaincy/batting precedents.
   - `HistoricalScenarioService`: Format-aware nearest-neighbor situation matching across archived innings.

5. **`com.crickbro.intelligence` (Predictive & Analytical Engine)**
   - `BowlingQuotaCalculator`: Extracts format-aware `MatchSituation` (nullable overs/quotas for Test).
   - `BowlingAllocationPredictor`: Constrained combinatorial search over remaining overs incorporating quotas, no-consecutive-overs, bowler quality, batter-vs-bowler matchup adjustments, and historical allocation priors.
   - `KeyOverAnalyzer`: Evaluates remaining overs using format-specific run/wicket baselines, matchup context, and win-probability sensitivity.
   - `WinProbabilityService`: Format-specific DLS logistic model for T20/ODI and multi-innings win/draw/loss estimator for Test.
   - `WinProbabilityEvaluator`: Offline/on-demand backtesting pipeline generating match snapshots and computing Brier score, log loss, calibration deciles, ECE, and format/phase splits.

---

## Frontend Architecture

- **State & Caching:** React 19, TanStack Query (`QueryClientProvider`), Zustand (`useCrickBroStore` for user preferences & feed mode), React Router v7 lazy-loaded routes.
- **API Client (`src/api/client.ts`):** Typed REST wrapper against `/api/**`; never embeds external provider keys.
- **Truthfulness Rule:** Real API responses (including `UNCONFIGURED` or empty datasets) are displayed honestly. Demonstration/simulated data is only shown when explicitly requested via the `Simulated` feed mode toggle or clearly labeled `Sample Demonstration` preview, never silently substituting for live scores on a specific match route.

---

## Planned Extensions (Phases 2–4)

- **Phase 2 (AI Companion):** Server-side AI orchestration module `com.crickbro.ai` with strict tool execution against `MatchIntelligenceService`, `PlayerMatchupService`, `HistoricalScenarioService`, and `HistoricalTacticalService`.
- **Phase 3 (Live Streaming):** `com.crickbro.streaming` managing LiveKit room/token issuance, stream lifecycle, and PostgreSQL chat/moderation metadata (video/audio media stays on LiveKit SFU, never in PostgreSQL).
- **Phase 4 (Random Fan Connections):** `com.crickbro.matchmaking` using Spring WebSocket + Redis sorted/list queues + WebRTC SDP/ICE signaling + STUN/TURN configuration + block/report enforcement.
