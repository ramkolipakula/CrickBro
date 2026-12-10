---
last_mapped_commit: d85dfe79ccd1265188c3628551d31b2ea7c2bb71
last_mapped_at: 2026-12-10
---
# Architecture

**Analysis Date:** 2026-12-10

## System Overview

CrickBro is structured as a split two-tier monolith (`backend/` Spring Boot REST + PostgreSQL; `frontend/` Flutter multi-platform app), accompanied by an unreferenced directory of Vite/React UI prototypes (`frontend design/`). All persistent state flows through Spring Boot JPA repositories to PostgreSQL (`V1`–`V4` Flyway migrations), while live match telemetry and social fan matchmaking rely on single-instance in-memory state (`CricketDataCacheService` and `StreamingMatchmakingService`). There is no authentication gateway, background worker cluster, or external ML runtime.

```
[Flutter Client (Provider + GoRouter + Http)]
   |-- HTTP/JSON (/api/**, no auth headers) --> [Spring Boot 3.4.3 REST API]
   |                                                |-- @Scheduled / RestClient --> [CricketData.org API]
   |                                                |-- JDBC / HikariCP / Flyway --> [PostgreSQL / Supabase]
   |                                                '-- ConcurrentHashMap -------> [In-Memory Cache & Fan Sessions]
   '-- Fallback on error / offline -----------> [SampleDataRepository (Hardcoded Demo Data)]
```

## Component Responsibilities

- **Domain Match Engine (`com.crickbro.domain`):** Deterministic, immutable state-machine (`MatchEngine`, `MatchState`, `InningsState`) enforcing limited-overs and Test cricket rules (extras, strike rotation, declarations, follow-on, dismissals, outcomes).
- **Local Match & Replay Orchestration (`com.crickbro.service`):** Transactional match lifecycle with pessimistic DB locking (`findByIdForUpdate`), idempotent delivery persistence (`MatchService`), Cricsheet JSON normalization (`CricsheetParser`), and scheduled/step-by-step replay execution (`ReplayService`).
- **Live Provider Adapter (`com.crickbro.cricketdata`):** External provider interface (`CricketDataProvider`), CricketData.org client (`CricketDataOrgProvider`), and scheduled in-memory TTL cache with rate-limit preservation (`CricketDataCacheService`).
- **Historical Archive & Player Directory (`com.crickbro.historical`):** Synchronous single/batch Cricsheet import (`HistoricalIngestionService`), canonical player identity/alias resolution (`PlayerDirectoryService`), precomputed batter-vs-bowler matchup rollups (`PlayerMatchupService`), tactical decision extraction (`TacticalEventExtractor`), and in-Java scenario/tactical search (`HistoricalScenarioService`, `HistoricalTacticalService`).
- **Cricket Intelligence (`com.crickbro.intelligence`):** Heuristic win probability model (`WinProbabilityService`), over-by-over bowling allocation predictor (`BowlingAllocationPredictor`), key-over swing analyzer (`KeyOverAnalyzer`), ball-level explanation & partnership builder (`BallInsightService`), and small-fixture evaluation runner (`WinProbabilityEvaluator`).
- **Fan Engagement & Discovery (`com.crickbro.social`, `.ai`, `.discovery`, `.streaming`):** Reels CRUD/engagement, grounded-template AI companion chat, team/player search profiles, and in-memory simulated fan matchmaking.
- **Flutter Frontend (`frontend/lib/`):** `AppState` (`ChangeNotifier`) drives 4 shell tabs (`Home`, `Reels`, `AI Chat`, `Streaming`) plus detail routes via `GoRouter`, silently substituting `SampleDataRepository` fixtures on HTTP failure.

## Pattern Overview

- **Event-Sourced Projection inside Relational DB (`MatchService` + `MatchEngine`):** Instead of trusting mutable counter columns alone, `MatchService` locks the `matches` row (`PESSIMISTIC_WRITE`), reads ordered `ball_events` from DB, replays them through `MatchEngine.replay(...)`, validates the incoming ball/declaration/draw, inserts the event idempotently, and persists snapshot totals back to `matches` and `innings`.
- **Dual-Source Adapter Pattern (`MatchIntelligenceService` / `HistoricalScenarioService`):** Live matches come from `CricketDataCacheService` using string provider IDs, whereas local/Cricsheet matches come from `MatchService` using UUIDs; two parallel endpoint families (`/api/live-matches/{matchId}/...` vs `/api/matches/{matchId}/...`) feed common `MatchSituation` records.
- **UI State Container with Optimistic/Offline Masking (`AppState`):** Flutter centralizes nearly all network state in one 753-line `ChangeNotifier` (`AppState`), performing fire-and-forget HTTP requests wrapped in silent `catch (_) {}` fallbacks.

## Layers

1. **HTTP Boundary (`com.crickbro.api`, controllers in feature packages, `RequestCorrelationFilter`, `PaginationHeaders`, `GlobalExceptionHandler`):** Bean Validation, RFC/structured `ApiErrorResponse`, header-based pagination (`X-Page`, `X-Size`, `X-Total-Elements`, `X-Total-Pages`).
2. **Application Services (`service`, `historical`, `intelligence`, `social`, `ai`, `discovery`, `streaming`, `cricketdata`):** `@Service` / `@Transactional` orchestration; however, domain/analytics logic is frequently interleaved directly with JPA repositories and hardcoded demo strings inside services.
3. **Pure Domain (`com.crickbro.domain`):** Zero Spring/JPA dependencies inside `MatchEngine`, `MatchState`, `InningsState`, `BallEvent`, `Overs`. (Tested via `DomainConfig` wiring `MatchEngine` bean.)
4. **Persistence (`com.crickbro.persistence` + repository interfaces in `ai`, `discovery`, `social`):** Spring Data JPA entities mapped onto Flyway `V1`–`V4` tables with `open-in-view: false`.

## Data Flow

**1. Live Match Intelligence Flow:**
1. `@Scheduled` methods in `CricketDataCacheService` poll `CricketDataOrgProvider` (if `CRICKET_API_KEY` configured) and populate in-memory snapshots.
2. Flutter `HomeScreen` calls `GET /api/live-matches/dashboard` -> `AppState.refreshHomeDashboard()`.
3. Flutter `MatchCentreScreen` calls `GET /api/live-matches/{id}`, `GET /api/live-matches/{id}/intelligence`, and `GET /api/live-matches/{id}/ball-insights`.
4. `BallInsightService` builds `MatchSituation`, invokes `WinProbabilityService` (logistic heuristic), `BowlingAllocationPredictor` (quota permutation search), and `KeyOverAnalyzer`, and calls `PlayerMatchupService.summarizeActivePair()` per batter-bowler pair.

**2. Cricsheet Ingestion & Tactical Extraction Flow:**
1. Caller uploads JSON(s) to `POST /api/historical/import/batch` (`HistoricalController`).
2. `HistoricalIngestionService` hashes payload (`SHA-256`), checks `matches.payload_sha256` for deduplication, calls `CricsheetParser`, resolves/creates `PlayerEntity` + `PlayerAliasEntity` records, saves `MatchEntity` + `BallEventEntity` rows, then calls `MatchAnalyticsSyncService`.
3. `MatchAnalyticsSyncService` computes `player_matchup_stats` (per match/innings/pair) and `historical_tactical_events` via `TacticalEventExtractor`, persisting replay state through `MatchEngine`.

## Key Abstractions

- `MatchEngine` (`backend/src/main/java/com/crickbro/domain/MatchEngine.java`) - Authoritative cricket scoring rules and immutable state reconstruction.
- `CricketDataProvider` (`backend/src/main/java/com/crickbro/cricketdata/CricketDataProvider.java`) - Clean external telemetry boundary decoupling CricketData.org DTOs from `NormalizedMatchModels`.
- `MatchSituation` (`backend/src/main/java/com/crickbro/intelligence/IntelligenceModels.java:51-73`) - Unified live vs local match state snapshot consumed by all analytics engines.
- `CrickbroApiService` (`frontend/lib/data/services/crickbro_api_service.dart`) - Typed Dart client mapping Spring Boot JSON responses into immutable models.

## Entry Points

- **Backend Main:** `com.crickbro.CrickBroApplication.main` (`@EnableScheduling` enabled at `CrickBroApplication.java:7`)
- **Frontend Main:** `frontend/lib/main.dart` (`main()` instantiates `AppState(api: CrickbroApiService(ApiClient()))` and fires `appState.initialize()` unawaited before `runApp`)
- **HTTP Base Routes:** `/api/matches/**`, `/api/replays/**`, `/api/live-matches/**`, `/api/historical/**`, `/api/intelligence/**`, `/api/reels/**`, `/api/creators/**`, `/api/ai/**`, `/api/discovery/**`, `/api/preferences`, `/api/streaming/**`, `/actuator/health`, `/swagger-ui.html`
- **Flutter Routes (`app_router.dart`):** `/`, `/home`, `/reels`, `/ai-chat`, `/streaming`, `/match/:matchId`, `/match-preview/:matchId`, `/player/:name`, `/team/:name`, `/search`, `/notifications`, `/settings`, `/fixtures`, `/series-hub`, `/points-table`, `/ask-ai`, `/ai-answer`, `/chat-conversation`, `/stream-player`, `/highlights`, `/archive`

## Architectural Constraints

- `spring.jpa.open-in-view: false` enforces fetching all needed relational associations inside service transaction boundaries (`application.yml:33`).
- `V1`–`V4` enforce `innings_number BETWEEN 1 AND 4` without distinguishing Super Overs (`CricsheetParser` skips `super_over: true` innings at `CricsheetParser.java:113-118`).
- Stateful single-node assumptions: `CricketDataCacheService`, `ReplayService.scheduledFutures` (`ConcurrentHashMap` + 2-thread scheduler), and `StreamingMatchmakingService.sessions` (`ConcurrentHashMap`) break horizontal scaling across multiple backend replicas.

## Anti-Patterns

- **Silent Error Suppression Behind Demo Data (Frontend):** `AppState` and `InsightsTab`/`TeamProfileScreen`/`ReelStageCard` catch backend exceptions and substitute `SampleDataRepository` or fabricated numbers (`frontend/lib/state/app_state.dart:112-123, 171-181`, `insights_tab.dart:67-113`), rendering `DataFeedStatus.error` unreachable and misleading users on real match IDs.
- **Full-Table / Full-Format Scans in Application Memory (Backend):** `PlayerMatchupService.analyzeMatchup()` loads all canonical matches then loads all `player_matchup_stats` rows for those matches before filtering pairs in Java (`PlayerMatchupService.java:120-138`); `HistoricalTacticalService` and `WinProbabilityEvaluator` similarly scan entire canonical archives per request.
- **String-Constant Divergence Breaking Analytics Silently:** `TacticalEventExtractor.java:339-355` persists `"DEATH_BOWLER_DEPLOYED"` / `"MIDDLE_OVERS"` while `BowlingAllocationPredictor.java:335-347` queries obsolete strings `"STRIKE_BOWLER_DEATH"` / `"TEST_MIDDLE"`, causing historical tactical priors (`strikeBowlerDeathShare`) to silently evaluate to `0.0`.
- **Single-Tenant Global Schema Flags:** `reels.following_creator` (`V3:18`) and `user_preferences` singleton defaults (`'Arjun Kapoor'`) bake demo/single-user state into database tables.

## Error Handling

- **Backend:** Centralized `@RestControllerAdvice` (`GlobalExceptionHandler.java`) maps domain/validation/persistence exceptions to `{timestamp, status, error, message, path}` via `ApiErrorResponse`. Provider URL secrets are scrubbed by regex before surfacing `502`/`429`/`503`. Unhandled exceptions log stack traces and return generic `500` `"Unexpected internal error"`.
- **Frontend:** `ApiClient` throws `ApiException(statusCode, message)` on non-2xx or transport errors, but callers (`AppState`, feature widgets) mostly catch and discard them instead of propagating actionable UI error states.

## Cross-Cutting Concerns

- **CORS:** Global `/api/**` pattern configured via `crickbro.cors.allowed-origins` (`WebConfig.java:18-23`), permitting localhost patterns by default with `"*"` headers.
- **Correlation:** `RequestCorrelationFilter` attaches `X-Correlation-Id` header and `correlationId` MDC entry (not printed by default console log format).
- **Transactions:** `@Transactional` read/write boundaries used across `MatchService`, `ReplayService`, `HistoricalIngestionService`, `ReelsService`, `AiCompanionService`; `MatchService` uses `PESSIMISTIC_WRITE` (`MatchRepository.findByIdForUpdate`) to serialize concurrent ball scoring and replay ticks per match.
- **Security:** **Missing.** Zero authentication, zero authorization, zero CSRF/session/JWT validation, and zero Supabase RLS policies.

---

*Architecture analysis: 2026-12-10*
