# CRICKBRO — STAGE 1 COMPREHENSIVE ARCHITECTURE AUDIT

**Audit Date:** 2026-12-10  
**Scope:** Full read-only technical audit of Stage 1 (`D:\CrickBro`) across Workstreams A–I and `/gsd-map-codebase` before Stage 2 planning.  
**Repository State at Audit Time:** Git `HEAD` at `d85dfe7` (`changed the frontend from react to flutter`), with **uncommitted working-tree changes across 32 tracked files** plus untracked root/migration/config/test files (`PRD.md`, `progress.txt`, `V4__stage1_query_indexes.sql`, `application-dev.yml`, `application-supabase.yml`, `PaginationHeaders.java`, `RequestCorrelationFilter.java`, and 4 integration tests). Audit artifacts added cleanly without modifying any application code, database schema, configuration, or `.env` files.

**Verification & Evidence Legend:**
- **VERIFIED:** Directly confirmed by source inspection or command execution during this audit.
- **PARTIALLY VERIFIED:** Partial code/test evidence observed; full live verification unavailable (e.g., remote Supabase or live CricketData API).
- **UNVERIFIED:** External behavior/credentials cannot be verified without live secrets or runtime environment.
- **NOT IMPLEMENTED:** Explicitly absent from the codebase.
- **PLANNED:** Documented in `PRD.md` or `docs/*.md`, but absent from code.

---

## Live Verification Snapshot (Executed 2026-12-10)

| Claim / Check | Historical Claim | Audit Observation | Status |
|---|---|---|---|
| Backend test suite (`.\mvnw.cmd test`) | `67/67` passing | Ran `67` tests across `22` classes (`Failures: 0, Errors: 0, Skipped: 0`, `33.232 s`) under OpenJDK `17.0.21.0.2` (`jdk17-fallback`) using Zonky `EmbeddedPostgres 14.15` (Docker daemon unavailable for Testcontainers). | **VERIFIED** |
| Flutter static analysis (`flutter analyze --no-pub`) | Not claimed | Exited `1` under `Flutter 3.50.2` / `Dart 3.14.2` with **`46` info issues** (`deprecated_member_use`: `'package:flutter/material.dart'` deprecated after `v3.47.0-0.0.pre`). Zero non-material warnings/errors. | **VERIFIED** |
| Flutter test suite (`flutter test --no-pub`) | `18/18` passing | Ran `18` tests across `8` test files (`+18: All tests passed!`, exit `0`). **All 5 widget test files mock HTTP `503`**, passing via silent mock fallbacks rather than real API integration. | **VERIFIED (Weakness)** |
| Live Supabase PostgreSQL connection | Connected, Flyway `v4` | `SupabaseAndHealthIntegrationTest` tests `application-supabase.yml` against local `EmbeddedPostgres`, not live remote Supabase. `.env` secrets not inspected per audit rules. | **UNVERIFIED (Live Remote)** |
| Live `/actuator/health`, `/api/matches`, `/api/reels` | HTTP `200` | Verified against `MockMvc` + `EmbeddedPostgres` integration tests (`SupabaseAndHealthIntegrationTest`, `MatchApiIntegrationTest`, `ValidationAndPaginationIntegrationTest`). Live running process not audited. | **PARTIALLY VERIFIED** |
| Test coverage reports (JaCoCo / LCOV) | Not claimed | Neither `backend/target/site/jacoco` nor `frontend/coverage` exists; neither build enforces coverage gates. | **NOT IMPLEMENTED** |

---

## Deliverable 1: Executive Summary

### Overall Architectural Condition
**Brittle prototype with a genuinely solid core cricket rules engine (`com.crickbro.domain.MatchEngine`), undermined by zero security/auth boundaries, incomplete Stage 1/analytics hardening, silent mock fallbacks in Flutter, and complete absence of ML/data-engineering infrastructure.**

Stage 1 mixes clean architectural islands (`MatchEngine`, `MatchService` pessimistic locking, `CricketDataCacheService` key redaction and rate-limit preservation, Flyway schema versioning `V1`–`V4`) with prototype shortcuts that will break immediately under multi-user load, large historical Cricsheet datasets, or production deployment.

### What Stage 1 Genuinely Accomplishes (**VERIFIED**)
1. **Deterministic Cricket State Engine (`com.crickbro.domain.MatchEngine`):** Clean, zero-Spring immutable domain engine supporting limited-overs (T20/ODI) and Test cricket rules (extras, strike rotation, declarations, follow-on eligibility, innings/tie/draw/win resolution), backed by unit & property tests (`MatchEngineTest`, `TestMatchEngineTest`, `MatchEnginePropertyTest`).
2. **Idempotent, Locked Local Match Persistence (`MatchService`, `V1`):** `PESSIMISTIC_WRITE` row locking (`findByIdForUpdate`) + DB-level `(match_id, idempotency_key)` uniqueness prevents duplicate ball scoring and replay race conditions (`ReplayAndConcurrencyIntegrationTest`).
3. **PostgreSQL & Flyway Validation Discipline (`application.yml`, `V1`–`V4`):** `ddl-auto: validate` and `open-in-view: false` are configured cleanly; `V4__stage1_query_indexes.sql` adds needed functional lowercase & composite indexes; local tests execute against real PostgreSQL DDL.
4. **Defensive External Provider Caching (`CricketDataOrgProvider`, `CricketDataCacheService`):** Preserves last-known good data on 429 rate limits/transient failures, returns explicit `UNCONFIGURED` empty states instead of fake live matches on missing keys, and redacts `apikey` secrets from error messages (`CricketDataCacheServiceTest`).
5. **Partial Stage 1 Operational Hardening (Uncommitted Working Tree):** Adds `X-Correlation-Id` filter, `PaginationHeaders` (`X-Page`, `X-Size`, `X-Total-Elements`, `X-Total-Pages`), `demo-data: false` default seeding gate, and `application-supabase.yml` SSL/schema defaults.

### What Stage 1 Does NOT Accomplish (**NOT IMPLEMENTED / DEFECTIVE**)
1. **Zero Authentication, Authorization, or Tenant Isolation:** No Spring Security, no JWT verification, no Supabase Auth, no PostgreSQL RLS. Caller supplies arbitrary `clientId` (`'crickbro-flutter-client'`), and DB tables embed `'Arjun Kapoor'` singleton defaults (`V3:81-91`) plus global `following_creator` flags (`V3:18`).
2. **No Honest Backend Error Surfacing in Flutter:** Every primary dashboard, match centre, historical matchup, reels comment, team profile, and notification failure in Flutter catches HTTP/network errors and silently displays hardcoded `SampleDataRepository` fixtures or fabricated metrics, making `DataFeedStatus.error` unreachable dead code.
3. **No Scalable Analytics Query Layer (O(Archive) Memory Scans + Silent Bug):** `PlayerMatchupService`, `HistoricalTacticalService`, and `WinProbabilityEvaluator` scan entire canonical match archives or run N+1 per-match queries in Java memory. Furthermore, **tactical prior integration is silently dead** due to mismatched string constants between `TacticalEventExtractor` (`"DEATH_BOWLER_DEPLOYED"`) and `BowlingAllocationPredictor` (`"STRIKE_BOWLER_DEATH"`).
4. **No Cricsheet Full-Archive Normalization or Super Over Support:** Raw JSON is discarded (`payload_sha256` non-unique); `super_over: true` innings are skipped (`CricsheetParser.java:113-118`); 7+ batter runs fail constraints (`V1:38`, `MatchEngine.java:430`); and `teams`, `venues`, `competitions`, and `seasons` are unnormalized free-text strings.
5. **Zero Machine Learning Pipeline:** No Python runtime, dataset splitters, leakage guards, feature store, model artifact versioning, or prediction storage exists. `WinProbabilityService` is a hand-tuned logistic formula evaluated against 4 synthetic mini-JSON files (~12–26 balls each).

### Most Significant Technical Risks
1. **Unauthenticated Public Mutation APIs & Missing RLS (`CRITICAL`):** All `/api/**` mutations (`POST /api/matches`, `/api/replays/import`, `/api/reels`, `/api/preferences`, `/api/ai/chat`) execute unauthenticated and unowned; default schema `public` in `application.yml:36` without RLS risks full Data API exposure on Supabase.
2. **Production UX Deception & Unverified API Contract (`CRITICAL`):** Flutter widget tests mock `503` failures and pass via `SampleDataRepository`, masking broken local-match scorecards (`fromLocalJson`), dead screens (`FixturesScreen`, `MatchPreviewScreen`, `SeriesHubScreen`, `PointsTableScreen`), and unimplemented voice/video controls.
3. **Full-Archive Scans & Dead Tactical Priors (`HIGH`):** Analytics latency collapses as canonical archive grows beyond test toy sizes, while tactical allocation priors silently return `0.0`.
4. **Incomplete Cricket Data Model Blocking Stage 2 Ingestion (`HIGH`):** Skipping Super Overs, rejecting `>6` batter runs, discarding raw Cricsheet JSON, missing `teams`/`venues`/`competitions` normalization, and missing async batch job orchestration will force breaking schema/ingestion rewrites if Stage 2 begins before fixing boundaries.
5. **Android Release Broken & Fat-JAR Bloat (`HIGH`):** `AndroidManifest.xml` (main) omits `INTERNET` permission; `build.gradle.kts` signs release with debug keys; `embedded-postgres` sits in `compile` scope.

### Verdict: Can Stage 2 Safely Begin?
**NO — NOT READY FOR STAGE 2 AS-IS.**  
Stage 2 (large-scale Cricsheet ingestion, analytics engine, ML pipelines, auth/personalization) MUST NOT begin directly on top of the current uncommitted Stage 1 state without first completing a **Stage 1.5 Stabilization & Architecture Prerequisites Gate**:
1. Commit/freeze Stage 1 baseline cleanly and delete/archive stale React docs & `frontend design/` noise (or align docs to reality).
2. Add Spring Security + Supabase JWT validation + PostgreSQL `users`/ownership + RLS design before building any user-facing Stage 2 features.
3. Repair the database & Cricsheet domain boundary (`V5+`: unique `cricsheet_match_id`/`payload_sha256`, raw payload storage, `teams`/`venues`/`competitions`, Super Overs, `>6` batter runs, `ON DELETE` FKs) **before** ingesting bulk Cricsheet data so historical data does not need expensive backfill migrations.
4. Fix the silent tactical-prior bug, replace full-archive Java scans with SQL aggregations, remove silent Flutter mock fallbacks on real API routes, and strip `embedded-postgres` from runtime `compile` scope.

---

## Deliverable 2: Architecture Map

### Current Component Inventory & Boundaries

```mermaid
flowchart TB
    subgraph Client["Flutter Multi-Platform Client (frontend/lib)"]
        Router["GoRouter (app_router.dart)\n4 Shell Tabs + 17 Push Routes"]
        State["AppState (ChangeNotifier, 753 LoC)\nclientId='crickbro-flutter-client'"]
        Screens["Feature Screens\nHome | MatchCentre | Reels | AiChat | Streaming | Discovery"]
        ApiSvc["CrickbroApiService + ApiClient\n(http package, no Auth headers,\nno pagination header reads)"]
        Mocks["SampleDataRepository (939 LoC)\n+ Hardcoded Screen Fixtures"]
    end

    subgraph API["Spring Boot 3.4.3 Backend (backend/src/main/java/com/crickbro)"]
        Filter["RequestCorrelationFilter\n+ WebConfig (CORS)\n+ GlobalExceptionHandler"]
        Controllers["8 REST Controllers (/api/**)\nNo Spring Security / No JWT"]
        Domain["com.crickbro.domain\nMatchEngine (Pure Java, 757 LoC)\nMatchState / InningsState / Overs"]
        MatchSvc["MatchService + ReplayService\n(Pessimistic Lock + 2-Thread Scheduler)"]
        CacheSvc["CricketDataCacheService + Provider\n(In-Memory AtomicRef + Map Cache)"]
        HistSvc["HistoricalIngestionService + CricsheetParser\nPlayerDirectory / Matchup / Tactical"]
        IntelSvc["WinProbabilityService (Heuristic)\nBowlingAllocationPredictor (Broken Prior)\nKeyOverAnalyzer + BallInsightService"]
        FanSvc["ReelsService | AiCompanionService (Template)\nDiscoveryService | StreamingMatchmaking (In-Mem)"]
    end

    subgraph External["External & Persistence"]
        PG[("PostgreSQL / Supabase PG\nFlyway V1..V4 (13 Tables)\nNo RLS, No Teams/Venues/ML Tables")]
        CricAPI["CricketData.org v1\n(RestClient ?apikey=...)"]
        MissingML["MISSING STAGE 2 INFRA\n- Auth/JWT Verification\n- Async Ingestion Queue/Storage\n- Python ML & Feature Store\n- Redis / LiveKit TURN / LLM"]
    end

    Router --> Screens --> State
    State --> ApiSvc
    State -. "Silent Catch Fallback" .-> Mocks
    ApiSvc -- "REST JSON (Unauthenticated)" --> Filter --> Controllers
    Controllers --> MatchSvc --> Domain
    Controllers --> CacheSvc --> CricAPI
    Controllers --> HistSvc --> PG
    Controllers --> IntelSvc --> HistSvc
    Controllers --> FanSvc --> PG
    MatchSvc --> PG
    FanSvc -. "Simulated Peer & URLs" .-> MissingML
```

### Data Flow Summary & Missing Components
- **Live Match Flow:** `@Scheduled` polling -> `CricketDataOrgProvider` -> `CricketDataCacheService` memory -> `GET /api/live-matches/*` -> `MatchIntelligenceService` -> Flutter `AppState`. Breaks across >1 JVM instance and fails cleanly only while unconfigured; fails silently in Flutter UI.
- **Local / Cricsheet Replay Flow:** JSON upload (`<= 5MB` sync) -> `CricsheetParser` (skips Super Overs, discards raw JSON) -> `MatchEntity` + `BallEventEntity` + `ReplaySessionEntity` -> `ReplayService` (`ScheduledExecutorService`, single-JVM map) + `MatchEngine` validation -> `MatchAnalyticsSyncService` -> `player_matchup_stats` & `historical_tactical_events`.
- **Missing Infrastructure Components (**NOT IMPLEMENTED**):** Authentication & JWT middleware, Supabase Auth & RLS bridge, Redis distributed cache/session/WebSocket pub-sub, object storage (S3/Supabase Storage) for raw Cricsheet bundles & real Reel videos, async ingestion worker + job status table, Python ML training/serving stack, LLM provider integration, LiveKit/WebRTC server, CI/CD & observability stack.

---

## Deliverable 3: Database Audit

### Existing Schema & Migration History (**VERIFIED**)
Managed cleanly via Flyway (`spring.jpa.hibernate.ddl-auto: validate`, `spring.jpa.open-in-view: false` in `application.yml:31-33`):

| Migration | Additions / Alterations | Key Constraints & Indexes |
|---|---|---|
| `V1__init_schema.sql` | Core tables: `matches`, `innings`, `ball_events`, `replay_sessions` | `uq_innings_match_number`, `uq_ball_events_match_idempotency`, `uq_ball_events_match_innings_seq`, `batter_runs BETWEEN 0 AND 6`, `innings_number IN (1, 2)` |
| `V2__cricket_intelligence_phase1.sql` | Adds `players`, `player_aliases`, `player_matchup_stats`, `historical_tactical_events`; alters `matches` (`format`, `competition`, `season`, `match_date`, `cricsheet_match_id`, `payload_sha256`, `canonical_archive`, `days_scheduled`, `follow_on_enforced`), expands `innings_number BETWEEN 1 AND 4` and `overs_per_innings BETWEEN 1 AND 100`, links `ball_events.*_player_id` | Non-unique indexes `idx_matches_payload_sha256`, `idx_matches_canonical`; unique `uq_player_alias_norm`, `uq_matchup_match_inn_pair`, `uq_tactical_match_inn_over`. **Player FKs omit `ON DELETE`.** |
| `V3__fan_engagement_and_ai.sql` | Adds `reels`, `reel_comments`, `reel_user_states`, `ai_conversations`, `ai_messages`, `fan_connect_reports`, `user_preferences` | `uq_reel_user_state(reel_id, client_id)`. Singles defaults `'Arjun Kapoor'` / `'arjun.k@email.com'` (`V3:81-91`); global `reels.following_creator BOOLEAN` (`V3:18`). |
| `V4__stage1_query_indexes.sql` | 9 B-tree/functional indexes | Functional `LOWER(batter)`, `LOWER(bowler)`, `LOWER(dismissed_batter)` on `ball_events`; `idx_matches_canonical_date_created`, `idx_reels_created_at`, `idx_ai_conversations_updated_at`. |

### Critical Schema & Supabase Limitations
1. **No Super Over / Irregular Innings Support (`HIGH`):** `V2:65-80,103,133` hardcode `CHECK (innings_number BETWEEN 1 AND 4)` with no `innings_type` / `is_super_over` column or `super_over_round`. Tied matches decided by Super Over cannot be stored accurately.
2. **Batter Runs Check Rejects Valid Cricket Events (`MEDIUM`):** `V1:38` `CHECK (batter_runs BETWEEN 0 AND 6)` rejects valid 7+ runs (e.g., 3 ran + 4 overthrows credited to batter in Cricsheet).
3. **Missing Unique Constraints for Idempotent Cricsheet Ingestion (`HIGH`):** `matches.payload_sha256` has only a regular index (`V2:57`), not `UNIQUE`; `matches.cricsheet_match_id` lacks any `UNIQUE` index (`ReplayService.java:121` and `HistoricalIngestionService.java:154` always insert `null`!). Race condition on concurrent imports can duplicate canonical matches.
4. **No Normalized Entity Tables for Cricket Dimensions (`HIGH`):** `team_a`, `team_b`, `venue`, `competition`, and `season` are unnormalized plain `VARCHAR` strings (`V1:3-5`, `V2:41-47`). Team renames/abbreviations (`Delhi Daredevils` vs `Delhi Capitals`, `Rising Pune Supergiant`/`s`), venues (`M Chinnaswamy` vs `M.Chinnaswamy`), and series/tournaments have zero canonical FK identity resolution (`teams`, `venues`, `competitions`, `seasons`, `match_officials`, `match_squads` are **NOT IMPLEMENTED**).
5. **Relational Integrity Gaps on Player FKs (`MEDIUM`):** `V2:83-86` (`ball_events.batter_player_id`, etc.) and `V2:104-105` (`player_matchup_stats`) reference `players(id)` without `ON DELETE SET NULL` or `ON DELETE RESTRICT`, blocking alias merges or player cleanup.
6. **Raw Payload Discarded (`HIGH`):** Only `payload_sha256` (`V2:48`) is persisted; full Cricsheet JSON is discarded, making downstream parser upgrades (`meta`, `toss`, `officials`, `player_of_match`, `missing`, `eliminator`, `balls_per_over`, `powerplays`, `replacements`) impossible without re-uploading source archives.
7. **Supabase Schema, Pooler & RLS Misalignment (`CRITICAL`):** Zero `ALTER TABLE ... ENABLE ROW LEVEL SECURITY` DDL exists. Default `CRICKBRO_DB_SCHEMA=public` (`application.yml:36`) exposes all 13 tables in Supabase's PostgREST-exposed `public` schema if misconfigured; `application-supabase.yml` creates/uses `crickbro` schema cleanly, yet relies on privileged DB user (`postgres.<ref>` in `.env.example`) without setting `prepareThreshold=0` in `dataSourceProperties` when using PgBouncer port `6543`, and without any `users`/`profiles` link to Supabase `auth.users`.
8. **Missing ML & Pipeline Metadata Tables (`NOT IMPLEMENTED`):** No `ingestion_jobs`, `ingestion_file_logs`, `ml_feature_snapshots`, `ml_model_versions`, or `predictions` tables exist.
9. **Migration Rollback Strategy (`MEDIUM`):** Forward-only Flyway Community migrations without down-scripts or pre-migration snapshot hooks (`V1`–`V4` use destructive `DROP CONSTRAINT` on updates without backup strategy documented).

---

## Deliverable 4: Backend Audit

### Architectural Strengths (**VERIFIED**)
- `com.crickbro.domain` is cleanly isolated from Spring/JPA; `MatchEngine` enforces strict legal-ball accounting, wicket transitions, strikes, overs base-6 arithmetic, and Test match rules (`MatchServiceTest`, `MatchEngineTest`, `TestMatchEngineTest`).
- `MatchService` uses `@Transactional` + `PESSIMISTIC_WRITE` locks cleanly (`findByIdForUpdate`) before replaying `BallEvent` streams (`MatchService.java`).
- `GlobalExceptionHandler` provides uniform `ApiErrorResponse` JSON (`timestamp`, `status`, `error`, `message`, `path`) across validation, domain, data integrity, and provider faults without leaking raw stack traces (`GlobalExceptionHandler.java`).
- `RequestCorrelationFilter` binds validated `X-Correlation-Id` headers to MDC, and `PaginationHeaders` provides uniform list pagination headers (`X-Page`, `X-Size`, `X-Total-Elements`, `X-Total-Pages`).

### Architectural Weaknesses & Verified Bugs
1. **Silent String-Mismatch Bug Disables Tactical Allocation Priors (`HIGH`):**
   - `TacticalEventExtractor.java:311-355` persists `matchPhase` (`"NEW_BALL"`, `"MIDDLE_OVERS"`, `"POWERPLAY"`, `"DEATH"`) and `decisionCategory` (`"DEATH_BOWLER_DEPLOYED"`, `"PART_TIME_OR_DEPTH_BOWLER"`, etc.).
   - `BowlingAllocationPredictor.java:335-347` queries `tacticalEventRepository.findByFormatOrderByMatchDateDesc(...)` and checks `"STRIKE_BOWLER_DEATH"`, `"DEATH_BOWLING_OPTION"`, and `"TEST_MIDDLE"`.
   - `HistoricalTacticalService.java:336-347` (`humanizeCategory`) checks `"OPENING_NEW_BALL"`, `"MIDDLE_OVERS_CONTROL"`, `"STRIKE_BOWLER_DEATH"`.
   - **Consequence:** Tactical priors from ingested archives never match (`strikeBowlerDeathShare == 0.0` always), while still executing unbounded format-level table scans on every `/intelligence` request!
2. **Full-Archive Memory Amplification & N+1 Queries (`HIGH`):**
   - `PlayerMatchupService.analyzeMatchup()` (`120-138`): fetches ALL `canonicalArchive=true` matches, then fetches ALL `player_matchup_stats` rows for those matches via `findByMatchIdIn(...)`, then filters by batter/bowler in Java. Furthermore, `BowlingAllocationPredictor` (`297`), `KeyOverAnalyzer` (`109`), and `HistoricalTacticalService` (`191`) invoke `summarizeActivePair` inside loops!
   - `HistoricalTacticalService.searchInternal()` (`120-150`): loads all canonical matches and all `historical_tactical_events` into memory before scoring.
   - `WinProbabilityEvaluator.evaluateArchive()` (`88-115`): runs N+1 `innings` and `ball_events` queries per canonical match.
   - `PlayerDirectoryService.searchPlayers()` (`148-168`): runs `LIKE '%term%'` (defeating B-tree index `idx_players_normalized_name`) and slices pages in Java.
3. **Domain & Stat Calculation Bugs (`MEDIUM`):**
   - `DiscoveryService.java:206`: computes `avg = outs > 0 ? ... : runs`, returning total runs as batting average when dismissed `0` times (`null` / N/A is standard cricket convention).
   - `DiscoveryService.java:197-201`: re-implements bowler wicket filtering manually instead of using `DismissalType.isCreditedToBowler()`, mistakenly crediting `RETIRED_OUT` and `OBSTRUCTING_THE_FIELD` to bowlers.
   - `HistoricalModels.ScenarioQueryRequest` (`HistoricalModels.java:17-18`): `@Max(2)` innings and `@Max(50)` overs reject Test matches even though `V2` and `MatchEngine` support 4 innings.
   - `CricketDataOrgProvider.java:368`: throws `NumberFormatException` if `o` string isn't numeric; `187-198` collapses extras/dismissal metadata; `576-583` guesses crease batters from first 2 non-out scorecard entries.
4. **Validation & Contract Gaps (`MEDIUM`):**
   - `AiChatRequest`, `CreateReelRequest`, `CreateCommentRequest`, `SendFanMessageRequest`, and `ImportCricsheetRequest.sourceName` lack `@Size` upper bounds (`AiCompanionService.java:297-305`, `ReelsService.java:412-429`, `StreamingMatchmakingService.java:222-227`, `ReplayDtos.java:35-56`).
   - `UserPreferenceDto` (`DiscoveryService.java:488-498`) omits `@Size` on list collections (`favoriteTeams`, `favoritePlayers`).
   - `MatchController.declareInnings` / `concludeAsDraw` pass actions via raw `@RequestParam` instead of validated request bodies.
   - `DiscoveryService.search()` hardcodes `.limit(15)` with no pagination (`DiscoveryService.java:122-145`).
   - DTO records live inside service classes (`ReelsService`, `AiCompanionService`, `DiscoveryService`, `StreamingMatchmakingService`) rather than `api.dto`.
5. **Unscalable Stateful Singletons & Packaging Debt (`HIGH`):**
   - `ReplayService.scheduledFutures` + 2-thread scheduler (`ReplayService.java`), `StreamingMatchmakingService.sessions` (`ConcurrentHashMap`, un-evicted in-memory chat + simulated `'Rahul M. · IND'` bot replies & 4 hardcoded clips), and `CricketDataCacheService` prevent multi-instance horizontal scaling.
   - `io.zonky.test:embedded-postgres` in `compile` scope (`backend/pom.xml:77-80`) bloats production JARs and risks activating embedded DB if `dev` profile leaks.
   - Multipart limit `5MB` (`application.yml:11-14`) blocks real Cricsheet batch uploads; MDC `correlationId` is populated by `RequestCorrelationFilter` but not printed in default Spring Boot log format.

---

## Deliverable 5: Flutter Audit

### Architecture & Integration Readiness (**NOT READY FOR REAL BACKEND DEPLOYMENT**)
- **Structure (`50` `.dart` files across `core/`, `data/`, `state/`, `features/`, `widgets/`):** Clean visual theme (`CrickColors`, `CrickSpacing` in `crick_theme.dart`), crisp custom painters (`WagonWheelPainter`, `MomentumTrendChart`), and clean `GoRouter` routing (`app_router.dart`).
- **Centralized Bottleneck (`AppState`):** `frontend/lib/state/app_state.dart` (753 lines) aggregates dashboard, match centre, tactical intelligence, reels feed, AI chat threads, fan matchmaking, notifications, and preferences into one `ChangeNotifier` calling `notifyListeners()` broadly.

### Critical Frontend Truthfulness & Integration Flaws
1. **Systemic Silent Mock Fallbacks Mask Real Failures (`CRITICAL`):**
   - `AppState.refreshHomeDashboard` (`112-123`) catches all backend failures and swaps in `SampleDataRepository.sampleMatches()` with `DataFeedStatus.offlineSample` — making `DataFeedStatus.error` (`14`) unreachable dead code (`FeedStatusBanner` never renders real errors).
   - `AppState.loadMatchCentre` (`171-181`) catches errors on *real* match IDs and overwrites state with `SampleDataRepository.sampleMatchCentre(matchId)` + `sampleIntelligence()`, and `_fallbackBallInsight` (`162`) fabricates `50%/50%` probabilities and `+1.8/-0.9/-7.5` deltas.
   - `InsightsTab` (`insights_tab.dart:67-113`) swallows matchup/similar-match errors on real match IDs and fabricates `18 runs / 14 balls / SR 128.57` plus `'India vs Australia (2023)'`; initializes dropdowns to `'Virat Kohli'` vs `'Adam Zampa'` when batter/bowler lists are empty.
   - `TeamProfileScreen` (`team_profile_screen.dart:35-50,109`) swallows errors and displays hardcoded `wins: 28, losses: 7, noResult: 2` and `['W','W','L','W','W']`.
   - `ReelStageCard` (`reel_viewer_screen.dart:157,584-631`) swallows comment fetch/post failures behind fake `'Meera Nair'`/`'Devansh Patel'` comments and shows `'Report recorded'` even when HTTP fails. `toggleLikeReel`, `toggleSaveReel`, `shareReel`, `updatePreferences`, and `reportOrBlockFanPeer` silently swallow exceptions.
2. **Broken Local Match Parser (`HIGH`):** `MatchCentreModel.fromLocalJson` / `fromLocalDetailJson` (`match_models.dart:149,590`) assigns innings team using `i.isOdd ? teamA : teamB` (wrong when `teamB` bats first or on follow-on), picks first two non-out batters instead of `striker`/`nonStriker`, and picks `bowling.last` instead of the active mid-over bowler.
3. **Mocked / Non-Functional Screens & Controls (`HIGH`):**
   - `FixturesScreen` (`22-93`): day selector arrows mutate `_dayOffset` label text only; fixture filtering ignores `_dayOffset`.
   - `MatchPreviewScreen`: hardcoded `58%/42%` win prob, `'W W L W W'`, and local-only `_reminderSet`.
   - `SeriesHubScreen` & `PointsTableScreen`: 100% hardcoded static mock tournaments (`Border-Gavaskar Trophy`, `ICC Champions Trophy`).
   - `AiChatScreen` & `ChatConversationScreen`: mic button shows simulated `'Listening...'` / `'Use sample voice'`; speaker button is empty callback `() {}` (`chat_conversation_screen.dart:39`).
   - `PlayerProfileScreen`: `'Follow player'` button toggles local state only (`186-189`).
   - `SettingsScreen`: profile card chevron is non-interactive (`23-61`), favorite pickers hardcode 6 teams / 5 players.
   - `ReelStageCard`: video playback is a `Timer.periodic` progress bar over static bundled JPEG assets (`assets/images/*.jpg`).
   - **Pagination Ignored:** `CrickbroApiService` ignores backend `X-Page`/`X-Total-*` headers and never requests `page > 0`.
   - **Missing Routes:** Zero Flutter UI exists for creating local matches, scoring balls, Test declarations/draw, uploading Cricsheet files, `TacticalPrecedents`, or `WinProbabilityEvaluator` calibration view.
4. **Release Build & Analyzer Failures (`HIGH`):**
   - `frontend/android/app/src/main/AndroidManifest.xml` omits `android.permission.INTERNET` (present only in `debug/AndroidManifest.xml`), plus default `http://10.0.2.2:8080` is cleartext HTTP (blocked by Android 9+ without network security config/HTTPS).
   - `frontend/android/app/build.gradle.kts:36` signs release builds with debug keys; `shared_preferences: ^2.3.3` in `pubspec.yaml` is completely unused; `flutter analyze` fails (`46` deprecation infos on Flutter `3.50.2`).

---

## Deliverable 6: Cricket Data and ML Readiness

### Cricsheet Ingestion & Cricket Modeling Assessment
- **Implemented (`VERIFIED`):** `CricsheetParser` parses Cricsheet JSON `info` (format, overs, season, event, first date, teams, venue, outcome, `registry.people`) and non-super-over `innings[].overs[].deliveries[]` (batter, non_striker, bowler, runs, extras, wickets, fielders), preserving idempotent ball sequence & SHA-256 hash.
- **Blocking Gaps for Production Cricket Archives:**
  1. **Super Overs & Tiebreakers:** `CricsheetParser.java:113-118` skips `super_over: true` innings, and `V1`–`V4` restrict `innings_number` to `1..4`. Super Over outcomes (`info.outcome.eliminator`), bowl-outs, and boundary-count ties are lost.
  2. **Dropped Cricsheet Metadata:** Ignores `info.balls_per_over` (critical for 8-ball historical eras/The Hundred), `info.dates` beyond index 0 (multi-day dates lost), `info.toss`, `info.player_of_match`, `info.officials`, `info.gender`, `info.team_type`, `info.missing`, `meta.data_version`/`revision`, innings `powerplays`, `absent_hurt`, `penalty_runs`, and `replacements` (concussion/impact subs).
  3. **Rare Scoring Laws:** `batter_runs BETWEEN 0 AND 6` rejects 7+ overthrow runs; Cricsheet `wides`/`noballs` with concurrent bye/leg-bye attribution need careful verification vs `ExtraType` single-enum constraint (`BallEvent` stores only one `ExtraType` per delivery!).
  4. **Entity Normalization:** Teams, venues, and competitions have no canonical master tables or alias tables (`teams` + `team_aliases`, `venues` + `venue_aliases`, `competitions`). Only `players` + `player_aliases` exist (`V2`).
  5. **Raw Source Preservation (`VERIFIED ABSENT`):** Discarding raw JSON on ingest prevents lossless schema upgrades or bug repros across thousands of historical matches. Raw gzip/JSONB or compressed object storage keyed by `(cricsheet_match_id, payload_sha256)` is strongly needed.
  6. **Ingestion Throughput:** Synchronous HTTP multipart bounded at `5MB` cannot ingest ~20,000+ Cricsheet matches; needs async background worker + batch/streaming ingestion + idempotent job tracking.

### ML Architecture Readiness (**NOT IMPLEMENTED**)
- **Current Reality:** Zero ML models, zero training scripts, zero Python runtime, zero feature extraction pipeline, and zero model artifacts exist.
  - `WinProbabilityService.java` uses static hand-coded logistic formulas over resource utilization, wickets, run-rate pressure, and `BowlerQuotaCalculator` heuristic quality scores.
  - `WinProbabilityEvaluator` evaluates those heuristics across **4 tiny JSON files** in `backend/src/test/resources/datasets/eval/` (~12–26 balls each) — producing statistically meaningless metrics if mistaken for model validation.
  - `BowlingAllocationPredictor` suffers from the `TacticalEventExtractor` string-constant mismatch bug described in Deliverable 4, disabling historical empirical priors completely.
- **Required Stage 2+ ML Architecture:**
  1. **Offline Data & Feature Layer:** Partitioned historical deliveries + canonical match/venue/team tables feeding point-in-time feature generation (strictly using prior-date matches and causal ball-by-ball state to prevent data leakage).
  2. **Chronological & Match-Grouped Split Discipline:** Train/val/test split grouped strictly by `match_id` and ordered chronologically by `match_date` (never ball-level random splits).
  3. **Python Training & Calibration Pipeline:** Gradient-boosted/calibrated probability models (e.g., LightGBM/XGBoost + isotonic/Platt calibration for win probability; hierarchical player projection models) logging Brier score, log-loss, reliability diagrams, and schema versions.
  4. **Artifact Registry & Serving Contract:** Database `ml_model_versions` + `predictions` tables, dedicated Python inference microservice (FastAPI/ONNX/gRPC) behind Spring Boot orchestration with graceful heuristic fallback, drift monitoring, and versioned explanation payloads.

---

## Deliverable 7: Security Assessment

| ID | Severity | Finding | Evidence | Impact |
|---|---|---|---|---|
| SEC-01 | **CRITICAL** | Unauthenticated public read/write APIs across entire backend | `backend/pom.xml` (no `spring-boot-starter-security`); all 8 controllers under `/api/**` unguarded | Any anonymous client can mutate matches, import fake Cricsheet matches, spam/report reels, read/write AI chats, and overwrite preferences. |
| SEC-02 | **CRITICAL** | Forged `clientId` identity + absent Supabase Auth / JWT validation | `frontend/lib/state/app_state.dart:23` (`'crickbro-flutter-client'`); `ReelsController`, `DiscoveryController`, `StreamingController` accept arbitrary `?clientId=` | Complete lack of user authentication/authorization; any caller impersonates any `clientId`; `ai_conversations` lacks even `client_id` scoping. |
| SEC-03 | **CRITICAL** | Zero Row-Level Security (RLS) in migrations & over-privileged DB role | `V1`–`V4` contain zero `ENABLE ROW LEVEL SECURITY` / `CREATE POLICY`; `application.yml:36` defaults schema `public`; `.env.example` uses `postgres.<ref>` | If deployed to Supabase with `CRICKBRO_DB_SCHEMA=public`, PostgREST exposes all tables without RLS protection; backend admin creds bypass RLS anyway. |
| SEC-04 | **HIGH** | Missing `@Size` length bounds on user-submitted text & list fields | `AiCompanionService.java:297-305`, `ReelsService.java:412-429`, `StreamingMatchmakingService.java:222-227`, `DiscoveryService.java:488-498`, `ReplayDtos.java:35-56` | Enables payload DoS / DB bloat via multi-megabyte `prompt`, `caption`, `body`, `sourceName`, or oversized preference lists. |
| SEC-05 | **HIGH** | Android release build lacks `INTERNET` permission, HTTPS enforcement, and release keystore | `frontend/android/app/src/main/AndroidManifest.xml`, `build.gradle.kts:36`, `api_config.dart:25` (`http://10.0.2.2:8080`) | Release builds break networking or send unencrypted traffic on cleartext HTTP if configured to remote HTTP URLs, signed by debug certificate. |
| SEC-06 | **MEDIUM** | API key sent in upstream HTTP query string | `CricketDataOrgProvider.java:240-243` (`?apikey=...`) | Mitigated in local logs/notices via `redactApiKey()` / `sanitizeProviderMessage()`, but exposed in upstream proxy/ISP logs (inherent to upstream provider design; verify header alternative if supported). |
| SEC-07 | **MEDIUM** | Global CORS wildcard pattern + `"*"` allowed headers | `WebConfig.java:18-23`, `application.yml:48` | Safe only while `CRICKBRO_CORS_ORIGINS` stays restricted to localhost; dangerous if broadened to `*` once cookies/auth headers are added without tightening `allowCredentials` / headers. |
| SEC-08 | **LOW** | `embedded-postgres` in `compile` scope + permissive `X-Correlation-Id` echo | `backend/pom.xml:77-80`; `RequestCorrelationFilter.java:21-33` | Unnecessary native DB binaries inside production JAR; header regex safe (`^[A-Za-z0-9._:-]{1,128}$`). |

---

## Deliverable 8: Technical Debt Register

| ID | Severity | Component | Finding | Evidence | Consequence | Recommendation | Stage |
|---|---|---|---|---|---|---|---|
| TD-01 | **Critical** | Security / Auth | Zero authentication, JWT validation, or authorization boundaries | `backend/pom.xml`, all `@RestController`s, `V1`–`V4` | Complete open exposure of all data & mutation endpoints | Introduce Spring Security + Supabase Auth JWT filter + `users` table & ownership checks | Stage 1.5 / Pre-Stage 2 |
| TD-02 | **Critical** | Supabase / DB Security | Zero RLS policies; default schema `public` in `application.yml` | `application.yml:36`, `V1`–`V4` SQL files | PostgREST API exposure if default `public` schema used in Supabase | Lock `crickbro` schema, revoke anon/authenticated PostgREST access or enforce RLS + least-privilege DB roles | Stage 1.5 / Pre-Stage 2 |
| TD-03 | **Critical** | Flutter Error Integrity | Silent catch-to-`SampleDataRepository` & fabricated metrics across UI | `app_state.dart:112-123,171-181`, `insights_tab.dart:67-113`, `team_profile_screen.dart:35-50`, `reel_viewer_screen.dart:157,584-631` | Masks broken APIs as "live" data; `DataFeedStatus.error` unreachable | Remove silent demo fallbacks on API errors; show honest error/retry UI; allow demo mode only when explicitly toggled | Stage 1.5 |
| TD-04 | **Critical** | ML Readiness | Zero ML infrastructure; evaluation uses 4 toy JSON files | `WinProbabilityService.java`, `WinProbabilityEvaluator.java`, `datasets/eval/*.json` | Platform cannot fulfill core predictive/fantasy analytics goals | Build Stage 2 Python offline pipeline, time-split validation, artifact registry, and inference API | Stage 2 |
| TD-05 | **High** | Intelligence / Tactical | String-constant mismatch breaks tactical priors (`0.0` always) | `TacticalEventExtractor.java:311-355` vs `BowlingAllocationPredictor.java:335-347` vs `HistoricalTacticalService.java:336-347` | Historical tactical calibration silently disabled while doing full scans | Unify enum/constants across extractor, predictor, and query service + add regression integration test | Stage 1.5 |
| TD-06 | **High** | Analytics Queries | Full canonical archive & N+1 scans on every matchup/tactical/eval request | `PlayerMatchupService.java:120-138`, `HistoricalTacticalService.java:120-150,191`, `WinProbabilityEvaluator.java:88-115` | Memory pressure and catastrophic latency under >500 archived matches | Replace with SQL aggregate queries (`GROUP BY`, filtered `WHERE`), eliminate nested pair loops, and cache rollups | Stage 1.5 / Stage 2 |
| TD-07 | **High** | Cricsheet Schema | Super Overs skipped, >6 runs banned, raw JSON discarded, non-unique SHA/IDs | `V1:38`, `V2:57,65-86`, `CricsheetParser.java:113-118`, `ReplayService.java:121`, `HistoricalIngestionService.java:154` | Cannot store full historical Cricsheet corpus cleanly without re-ingestion | Add `V5` schema fixes (`is_super_over`, relax batter runs, `UNIQUE(payload_sha256)`, `teams`/`venues`/`competitions`, raw payload store) before ingestion | Stage 2 (Phase 1) |
| TD-08 | **High** | Ingestion Scalability | Synchronous 5MB multipart HTTP Cricsheet import | `application.yml:11-14`, `HistoricalController.java:61`, `HistoricalIngestionService.java` | Timeouts / OOM on bulk Cricsheet dumps (thousands of JSONs) | Add `ingestion_jobs` table + async streaming/worker pipeline or CLI/batch loader | Stage 2 (Phase 1) |
| TD-09 | **High** | Horizontal Scalability | Stateful in-memory maps (`CricketDataCacheService`, `ReplayService`, `StreamingMatchmakingService`) | `ReplayService.java`, `StreamingMatchmakingService.java`, `CricketDataCacheService.java` | Data loss on restart; split-brain across multiple instances | Externalize live cache & matchmaking state to Redis; persist replay cursor cleanly | Stage 2 |
| TD-10 | **High** | Flutter Local Engine Adapter | Wrong batting team assumption (`i.isOdd`), broken striker/bowler heuristic | `frontend/lib/data/models/match_models.dart:149,590` | Local match scorecard/header renders wrong team/crease batters | Expose authoritative `innings1Team`/`striker`/`nonStriker`/`currentBowler` fields in backend DTOs & consume directly | Stage 1.5 |
| TD-11 | **High** | Flutter Feature Completeness | Dead/mocked screens (`FixturesScreen` filter, `SeriesHub`, `PointsTable`, `MatchPreview`, Voice/Video/Reels) | `fixtures_screen.dart:22-93`, `series_hub_screen.dart`, `points_table_screen.dart`, `ai_chat_screen.dart:79-100`, `reel_viewer_screen.dart` | UI promises non-existent features and ignores pagination headers | Label planned placeholders clearly, wire pagination, implement real voice/media or defer out of Stage 1 | Stage 1.5 / Stage 2 |
| TD-12 | **High** | Schema Multi-Tenancy | Singleton `'Arjun Kapoor'` prefs & global `reels.following_creator` flag | `V3:18,81-91`, `ReelsService.java:290-295`, `DiscoveryService.java:357-365` | Multi-user follow/profile corruption | Move `following_creator` into per-user join table (`creator_follows`), remove demo seeding in production path | Stage 2 (Auth) |
| TD-13 | **Medium** | Validation & Contracts | Unbounded `@Size` on `AiChatRequest`, `CreateReelRequest`, `CreateCommentRequest`, `SendFanMessageRequest`, `sourceName` | `AiCompanionService.java:297`, `ReelsService.java:412,424`, `StreamingMatchmakingService.java:222`, `ReplayDtos.java:35` | Giant text payload abuse | Add `@Size` bounds across all DTO fields and list sizes; move feature DTOs out of services into `api.dto` | Stage 1.5 |
| TD-14 | **Medium** | Cricket Stats Bugs | Unbeaten avg returns `runs`; `RETIRED_OUT`/`OBSTRUCTING_THE_FIELD` credited to bowler; Scenario validator `@Max(2)` rejects Tests | `DiscoveryService.java:197-206`, `HistoricalModels.java:17-18` | Inaccurate player career stats; Test scenario queries return 400 | Delegate dismissal attribution to `DismissalType.isCreditedToBowler()`, return `null`/unbeaten avg cleanly, allow `innings 1..4` | Stage 1.5 |
| TD-15 | **Medium** | Search Performance | `PlayerDirectoryService.searchPlayers` uses `LIKE '%norm%'` + in-memory page slice | `PlayerDirectoryService.java:148-168` | Full table scan bypassing `idx_players_normalized_name` | Add `pg_trgm` GIN index & DB `Pageable` projection or prefix index | Stage 2 |
| TD-16 | **Medium** | Build & Packaging | `embedded-postgres` in `compile` scope; debug signing & missing `INTERNET` in Android main manifest; `shared_preferences` unused | `backend/pom.xml:77-80`, `AndroidManifest.xml`, `build.gradle.kts:36`, `pubspec.yaml:15` | Bloated JAR, broken release APK networking, dead dep | Move `embedded-postgres` to `test`/`dev` profile only; add `INTERNET` & release signing; remove unused dep | Stage 1.5 |
| TD-17 | **Medium** | Analyzer & Test Quality | `flutter analyze` fails (`46` Material deprecation infos); all Flutter widget tests mock `503`; no coverage reporting; Testcontainers fell back without Docker | `flutter analyze`, `frontend/test/**`, `pom.xml` | Blind spots for HTTP `200`/error state UI and coverage regressions | Fix Flutter SDK constraint/imports, add HTTP `200` + explicit error-banner widget tests, add JaCoCo/LCOV + CI | Stage 1.5 |
| TD-18 | **Medium** | Doc & Repo Hygiene | Uncommitted 32-file working tree; stale React docs; 40+ orphaned files in `frontend design/` | `README.md`, `docs/ARCHITECTURE.md`, `frontend design/`, `git status` | Severe developer onboarding confusion | Commit/stabilize clean baseline, update docs to Flutter reality, archive `frontend design/` | Stage 1.5 |
| TD-19 | **Low** | Observability | MDC `correlationId` not rendered in default console logs; no Micrometer/Prometheus endpoint | `RequestCorrelationFilter.java`, `application.yml:68-80` | Correlation IDs invisible in server logs during debugging | Add `%X{correlationId}` to logging pattern and expose metrics securely behind internal/auth network | Stage 2 |

---

## Deliverable 9: Stage 2 Readiness Assessment

| # | Workstream / Capability | Assessment | Rationale & Concrete Prerequisites |
|---|---|---|---|
| 1 | **Authentication** | **NOT READY** | Zero Spring Security, zero JWT verification, zero Supabase Auth/RLS, singleton `'Arjun Kapoor'` DDL defaults, and `'crickbro-flutter-client'` hardcoding. Requires full auth architecture before user-facing Stage 2 work. |
| 2 | **Database Expansion** | **READY WITH PREREQUISITES** | Solid Flyway (`V1`–`V4`) + Hibernate `validate` foundation, **but** requires pre-ingestion `V5` fixes: `teams`/`venues`/`competitions`, Super Overs, `batter_runs` range, unique SHA/IDs, `ON DELETE` FKs, raw Cricsheet payload storage, `users`/RLS, and PgBouncer `prepareThreshold=0` clarity. |
| 3 | **Cricsheet Ingestion** | **NOT READY** | Current synchronous 5MB multipart parser skips Super Overs, rejects >6 batter runs, drops half of `info`/`meta`/`powerplays` fields, discards raw JSON, and relies on non-unique indexes. Requires async job framework + parser upgrades. |
| 4 | **Cricket Data Normalization** | **READY WITH PREREQUISITES** | `PlayerEntity` + `PlayerAliasEntity` + `CricsheetParser` form a good starting pattern, but team/venue/series canonical tables + multi-extra-per-ball handling (`wide + runs/overthrows`, concussion subs) must be modeled before ingestion. |
| 5 | **Analytics Engine** | **READY WITH PREREQUISITES** | Domain rules (`MatchEngine`, `BallInsightService`, `BowlingQuotaCalculator`) are clean, **but** tactical priors are broken by a string mismatch (`TD-05`) and matchup/tactical/evaluator services execute full-archive scans (`TD-06`). Fix SQL aggregations and string constants first. |
| 6 | **ML Infrastructure** | **NOT READY** | Zero Python environment, zero feature pipeline, zero time/match-grouped splitting, zero model registry, and evaluation tests run on 4 miniature synthetic JSONs. Entire ML subsystem must be greenfield designed and built. |
| 7 | **Flutter Integration** | **NOT READY** | Silent `SampleDataRepository` fallbacks hide API errors, local scorecard parser corrupts team/crease identity, pagination is ignored, `flutter analyze` fails on SDK `3.50.2`, Android release lacks `INTERNET` permission, and several screens are purely static mocks. |
| 8 | **Security** | **NOT READY** | Unauthenticated mutation APIs, zero RLS, forged `clientId` params, incomplete DTO `@Size` validation, and privileged DB pool credentials. Highest-priority blocker before external/beta users. |
| 9 | **Testing** | **READY WITH PREREQUISITES** | Solid 67-test JUnit + `EmbeddedPostgres` backbone (`MatchEngine`, `CricsheetParser`, `Replay`), **but** zero JaCoCo/LCOV coverage metrics, zero CI pipeline, zero real-API/error-path Flutter widget tests (all mock `503`), and zero load/auth tests. |
| 10 | **Deployment** | **NOT READY** | No `Dockerfile`, no CI/CD workflow, `embedded-postgres` in `compile` scope, Android debug-signed release without `INTERNET`, in-memory state breaking multi-replica deployment, and no log correlation pattern / metrics. |

---

## Deliverable 10: Recommended Stage 2 Sequencing

```mermaid
flowchart LR
    S0["Stage 1.5: Baseline Stabilization\n- Review/commit dirty tree, prune/archive 'frontend design/'\n- Fix tactical prior string mismatch & Discovery bugs\n- Move embedded-postgres out of compile scope\n- Add missing @Size DTO bounds & Android INTERNET"]
    S1["Step 1: Auth & Tenant Security Foundation\n- Spring Security + Supabase JWT\n- V5 users/profiles, creator_follows & PostgreSQL RLS\n- Remove 'Arjun Kapoor' & single-clientId hardcoding"]
    S2["Step 2: Canonical Cricket Schema & Raw Archive (V6)\n- Add teams, venues, competitions, seasons, squads\n- Super Overs, >6 runs, UNIQUE payload_sha256\n- Raw payload storage + ingestion_jobs table"]
    S3["Step 3: Async Cricsheet Ingestion Pipeline\n- Streaming/worker importer + parser upgrades\n- Backfill Cricsheet corpus cleanly once"]
    S4["Step 4: SQL-Backed Analytics Read Models\n- Push matchup/tactical/scenario scans to PostgreSQL SQL\n- pg_trgm player search & Redis caching"]
    S5["Step 5: Offline ML Pipeline & Evaluation\n- Python feature generation & chronological match splits\n- Train/calibrate Win Prob & Player models (ml_model_versions)"]
    S6["Step 6: Real-Time Inference, AI & Media Services\n- Prediction inference service + calibrated fallbacks\n- Real LLM companion & LiveKit/CDN (or remove mock UX)"]
    S7["Step 7: Honest Flutter Integration & CI/CD Release\n- Remove silent demo fallbacks; wire auth, pagination & fixes\n- HTTP 200 & error widget tests + Docker/GitHub Actions"]

    S0 --> S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7
    S0 -. "Honest Error UI & Local Adapter Fix" .-> S7
```

**Why this sequence minimizes rework:**
1. **Stage 1.5 Stabilization (`S0`)** immediately eliminates silent bugs (`BowlingAllocationPredictor`, `fromLocalJson`, missing `@Size`, Android `INTERNET`, `embedded-postgres` scope bloat) and settles the 32-file uncommitted diff cleanly before expanding the codebase.
2. **Auth + RLS (`S1`) before data expansion** guarantees every user-scoped entity (`ai_conversations`, `user_preferences`, `reels`, future fantasy teams/predictions) carries `user_id` ownership and RLS policies from day one instead of retrofitting multi-tenancy onto populated tables.
3. **Canonical Cricket Schema (`S2`) before Cricsheet ingestion (`S3`)** avoids ingesting thousands of historical matches twice—capturing raw payloads, Super Overs, unique constraints, and normalized team/venue/competition dimensions cleanly on first ingest.
4. **SQL Read Models (`S4`) before ML (`S5`)** prevents Python/API feature extraction from triggering full-table Java scans on production archives.
5. **Offline ML + Chronological Evaluation (`S5`) before Inference/UI (`S6`–`S7`)** ensures Stage 2 exposes genuinely calibrated models rather than wrapping heuristics in ML branding.
