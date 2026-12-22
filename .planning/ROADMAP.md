# Roadmap: CrickBro Stage 1.5 — Stabilization & Security Foundation

## Overview

Stage 1.5 stabilizes CrickBro after the Stage 1 architecture audit (`docs/STAGE_1_ARCHITECTURE_AUDIT.md`) so Stage 2 (canonical Cricsheet schema expansion + Python ML services integrated with Spring Boot) can build on a clean, bug-free, authenticated, and PostgreSQL-RLS-enforced foundation without discarding any Stage 1 cricket engine functionality or Flyway `V1`–`V4` history.

*(Phase Numbering Note: Native GSD integer IDs `Phase 1`–`Phase 5` map 1:1 to Stage `1.5.0`–`1.5.4` for full `gsd-tools.cjs` compatibility.)*

## Phases

- [x] **Phase 1: GSD Baseline & Packaging Hygiene (`Stage 1.5.0`)** - Classify and checkpoint existing Git working-tree changes with user approval, isolate `embedded-postgres` from runtime packaging, and align repository docs.
- [x] **Phase 2: Backend Correctness, Bounded Queries & DTO Hardening (`Stage 1.5.1`)** - Fix silent tactical prior enum mismatch, eliminate remaining full-archive Java scans & N+1 queries, fix dismissal/average/Test validation bugs, and close DTO `@Size` & observability gaps.
- [x] **Phase 3: Security Foundation & Supabase Auth / RLS (`Stage 1.5.2`)** - Implement Spring Security Supabase JWT Resource Server, separate shared canonical cricket data from user-owned records in additive Flyway `V5`, enforce `NOBYPASSRLS` runtime role + transaction-local `set_config` RLS, and restrict PostgREST schema access.
- [x] **Phase 4: Flutter Integration, Auth & Release Hardening (`Stage 1.5.3`)** - Remove silent demo error fallbacks, fix local scorecard parsing & controls, add Supabase Auth Bearer session flow & graceful `401` handling, preserve full scope with honest preview badges, and fix Android `INTERNET`/signing hygiene without unnecessary Material mass refactoring.
- [x] **Phase 5: Cross-Stack Testing & Stage 1.5 Exit Gate (`Stage 1.5.4`)** - Add HTTP `200`/`401`/`503` Flutter tests, contract tests, `NOBYPASSRLS` database verification, JaCoCo/LCOV coverage reporting, and CI verification before Stage 2 kickoff.

## Phase Details

### Phase 1: GSD Baseline & Packaging Hygiene (`Stage 1.5.0`)
**Goal**: Audit every modified (`32`) and untracked (`33` total: `12` non-`.planning/` + `21` `.planning/`) file cleanly without changing git staging/commits prematurely, commit only per user-approved groupings preserving `V1`–`V4`, and fix runtime `embedded-postgres` packaging leakage.
**Depends on**: Nothing (requires user approval of exact file-by-file commit grouping).
**Requirements**: [BASE-01, BASE-02, BASE-03]
**Success Criteria** (what must be TRUE):
  1. All `32` modified and `33` untracked files are accounted for file-by-file and committed only per user-approved groupings; zero files are discarded, reset, or auto-archived without approval.
  2. Production backend JAR built by `mvnw package` excludes `io.zonky.test:embedded-postgres` binaries unless explicitly enabled for test/dev local runs, while `mvnw test` still passes cleanly on `EmbeddedPostgres`.
  3. Documentation accurately reflects Flutter + Spring Boot + Python Stage 2 architecture.
**Plans**: 1 plan (with mandatory user-approval checkpoint)

Plans:
- [x] 01-01: Classify uncommitted Git baseline (`checkpoint:decision`), separate `embedded-postgres` from production runtime packaging, and sync project documentation.

### Phase 2: Backend Correctness, Bounded Queries & DTO Hardening (`Stage 1.5.1`)
**Goal**: Repair verified Stage 1 backend logic defects, bounded-query regressions, validation gaps, and logging correlation before introducing auth layers.
**Depends on**: Phase 1
**Requirements**: [BFIX-01, BFIX-02, BFIX-03, BFIX-04]
**Success Criteria** (what must be TRUE):
  1. Ingested canonical Cricsheet tactical events produce non-zero historical death-bowler priors in `BowlingAllocationPredictor`.
  2. `PlayerMatchupService`, `BowlingAllocationPredictor`, `HistoricalTacticalService`, and `PlayerDirectoryService` run bounded `O(1)` SQL-filtered requests per query, and `WinProbabilityEvaluator` executes bounded `O(1)` queries per batch of `B` matches (`O(M / B)` total rather than per-match N+1 scans).
  3. `DiscoveryService.getPlayerProfile` uses `DismissalType` predicates accurately and never reports total runs as batting average for unbeaten batters; `ScenarioQueryRequest` accepts Test 3rd/4th innings and `>50` overs.
  4. All public DTO string/list inputs enforce `@Size` bounds, provider over parsing handles edge formats safely, matchmaking sessions evict stale entries, and server logs format `correlationId`.
**Plans**: 2 plans

Plans:
- [x] 02-01: Unify tactical decision/phase constants & eliminate remaining full-archive scans / N+1 loops (testing bounded queries per batch cleanly).
- [x] 02-02: Fix `DiscoveryService` dismissal/average math, Test `ScenarioQueryRequest` limits, provider over parsing, missing DTO `@Size` bounds, session eviction, and MDC log formatting.

### Phase 3: Security Foundation & Supabase Auth / RLS (`Stage 1.5.2`)
**Goal**: Verify target Supabase JWT signing algorithm & pooling behavior (Tasks A–C), document legacy null-owner handling (Task D), enforce server-side Supabase JWT authentication with Swagger disabled in prod/Supabase profiles, default new user-created matches & replay imports to `PRIVATE` with explicit authenticated publishing, and protect user-owned tables plus `PRIVATE` matches and child tables (`innings`, `ball_events`, `replay_sessions`) with PostgreSQL RLS under pre-provisioned `NOBYPASSRLS` role `crickbro_app`, while keeping shared canonical cricket records readable.
**Depends on**: Phase 2 + pre-execution verification Tasks A, B, C, D.
**Requirements**: [SEC-01, SEC-02, RLS-01, RLS-02]
**Success Criteria** (what must be TRUE):
  1. Verified Supabase JWT (`ES256`/`RS256` JWKS with `kid` key-rotation refresh, `iss`, `aud = authenticated`, UUID `sub`) authenticates all mutating, user-owned, and private-match endpoints; invalid/expired/wrong-`aud`/missing JWT returns `401` JSON `ApiErrorResponse` and cross-user requests return `403`.
  2. Canonical shared cricket tables (`canonical_archive = true` matches, `PUBLIC` matches, players, matchups, tactical events) remain publicly readable (`GET`), while `PRIVATE` matches and child rows (`innings`, `ball_events`, `replay_sessions`) block direct and indirect access from non-owners/anonymous callers.
  3. Additive Flyway `V5` preserves `V1`–`V4` untouched and existing V3 data intact, maps canonical `user_profiles.id = sub`, grants DML to pre-provisioned `crickbro_app` (`NOSUPERUSER NOBYPASSRLS`) without embedding credentials in migrations, revokes direct PostgREST `anon`/`authenticated` schema access, enforces `FORCE ROW LEVEL SECURITY`, and proves User A/User B isolation, anonymous deny, child-table protection, `crickbro_app` privileges, and transaction-local `set_config` reset after commit AND rollback on the same physical connection.
**Plans**: 2 plans

Plans:
- [x] 03-01: Flyway `V5` schema (`user_profiles`, ownership columns, `creator_follows`, `crickbro_app` `NOBYPASSRLS` role, PostgREST lockdown, `FORCE ROW LEVEL SECURITY`) + Spring transaction-local `set_config` propagator + DB role integration tests.
- [x] 03-02: Spring Security OAuth2 Resource Server JWT verification, strict `sub` authorization & endpoint security rules, error handling (`401`/`403`), and updating/extending backend integration test suite.

### Phase 4: Flutter Integration, Auth & Release Hardening (`Stage 1.5.3`)
**Goal**: Make Flutter strictly honest about API state and errors, connect Supabase Auth JWT flows, fix local match parsing and broken controls, and resolve Android release defects across small, independently verifiable plans.
**Depends on**: Phase 3
**Requirements**: [FLUT-01, FLUT-02, FLUT-03, FLUT-04]
**Success Criteria** (what must be TRUE):
  1. Real API/network failures on `Home`, `MatchCentre`, `InsightsTab`, `TeamProfile`, `Reels` comments/reports trigger visible error & retry UX (`DataFeedStatus.error`), never silent `SampleDataRepository` or fabricated metrics.
  2. Local matches (`MatchSummaryModel.fromLocalJson` / `fromLocalDetailJson`) render accurate batting teams (`battingFirstTeam`) and active crease players (`striker`/`nonStriker`/`currentBowler`); pagination headers drive multi-page fetches cleanly; `FixturesScreen` date offset and `SettingsScreen` controls act truthfully.
  3. Authenticated Supabase sign-in/sign-out persists session securely, sends `Authorization: Bearer <jwt>`, handles expired `401` cleanly, Android main manifest includes `INTERNET` permission + HTTPS/signing config, and `package:flutter/material.dart` remains safely intact without unnecessary mass edits.
**Plans**: 3 small independently verifiable plans

Plans:
- [x] 04-01: Remove silent demo fallbacks on real API failures (`AppState`, `InsightsTab`, `TeamProfileScreen`, `ReelStageCard`) and enforce honest Demo Preview vs Error UI distinction.
- [x] 04-02: Fix `fromLocalJson`/`fromLocalDetailJson`, pagination header support in `CrickbroApiService`, `FixturesScreen`/`SettingsScreen` controls, Android main `INTERNET` permission, and release signing hygiene.
- [x] 04-03: Integrate Supabase Auth session UI/token storage + `Bearer` attachment + graceful `401` handling + honest HTTP `200`/`401`/`503` widget test suites.

### Phase 5: Cross-Stack Testing & Stage 1.5 Exit Gate (`Stage 1.5.4`)
**Goal**: Verify full-stack stabilization, database RLS behavior, coverage metrics, and CI reproducibility as a hard exit gate before any Stage 2 data expansion or Python ML implementation begins.
**Depends on**: Phase 4
**Requirements**: [TEST-01, TEST-02]
**Success Criteria** (what must be TRUE):
  1. Backend `mvnw clean verify` runs all unit, integration, security, and `NOBYPASSRLS` RLS tests cleanly with JaCoCo report generated.
  2. Flutter analyzer (`flutter analyze --no-fatal-infos --no-pub`, respecting current SDK `material.dart` notice) and `flutter test --coverage --no-pub` pass with real `200`/`401`/`503` widget coverage and LCOV report.
  3. Automated CI workflow validates backend tests, Flutter tests/builds, OpenAPI contract checks, and `V1`–`V5` schema immutability from clean checkout.
**Plans**: 1 plan

Plans:
- [x] 05-01: Add JaCoCo + Flutter coverage instrumentation, cross-stack API/OpenAPI contract parity verification, CI workflow, and Stage 1.5 sign-off checklist.

---

# Roadmap: CrickBro Stage 2 — Canonical Data Expansion & Python ML Integration

## Overview

Stage 2 expands the canonical cricket archive (`V6` schema, Super Overs, teams/venues/competitions/seasons, dataset versioning) and introduces a reproducible Python ML service integrated with Spring Boot and Flutter, while preserving all Stage 1 `MatchEngine` deterministic calculations and Stage 1.5 `V5` RLS security boundaries.

## Stage 2 Phases

- [x] **Phase 6: Canonical Cricket Data Expansion (`Stage 2.0`)** - Extend PostgreSQL (`V6`) for teams, venues, competitions, seasons, Super Over innings identity, and dataset/ingestion versioning; update `CricsheetParser` and ingestion jobs with migration & multi-Super-Over tests.
- [x] **Phase 7: Python ML Infrastructure & Training (`Stage 2.1`)** - Build read-only PostgreSQL feature extraction, match-grouped chronological splits, automated leakage tests, Win Probability training & Stage 1 heuristic benchmarking (Brier, log loss, ECE by format), versioned artifact storage, and FastAPI inference with `INSUFFICIENT_DATA` guardrails. (Bowling Allocation gated on Win Probability evaluation.)
- [x] **Phase 8: Spring Boot ↔ Python ML Integration (`Stage 2.2`)** - Integrate `MlInferenceClient` with strict timeouts, circuit breaker, and heuristic fallback (for genuine service failures only, never converting `INSUFFICIENT_DATA`), preserving `modelSource`, `modelVersion`, and `fallbackUsed` metadata.
- [x] **Phase 9: Flutter Product Integration & Cross-Stack Verification (`Stage 2.3`)** - Wire Flutter intelligence views to honest ML/fallback/`INSUFFICIENT_DATA` states and execute a dedicated cross-stack verification gate (Java + Python + Flutter + RLS).

## Stage 2 Phase Details

### Phase 6: Canonical Cricket Data Expansion (`Stage 2.0`)
**Goal**: Expand canonical PostgreSQL schema (`V6`) and Cricsheet ingestion to support teams, venues, competitions, seasons, multiple Super Over rounds, and dataset versioning without altering Stage 1 `MatchEngine` regulation-scoring invariants.
**Depends on**: Phase 5 (Stage 1.5 Exit Gate)
**Success Criteria** (what must be TRUE):
  1. `V6` migration adds `teams`, `venues`, `competitions`, `seasons`, `dataset_versions`, and `ingestion_jobs` with `V5`-compatible RLS policies and least-privilege `crickbro_app` grants.
  2. Super Over innings and ball events use an explicit `is_super_over` + `super_over_round` identity model (with composite uniqueness) that preserves `innings_number BETWEEN 1 AND 4` for regulation innings and passes migration compatibility tests.
  3. `CricsheetParser` parses multiple Super Over rounds and normalized metadata; `MatchEngine` regulation-scoring tests remain 100% green.
**Plans**: 2 plans
- [x] 06-01: Flyway `V6` canonical schema, Super Over identity model, RLS policies, and migration compatibility tests.
- [x] 06-02: `CricsheetParser` multi-Super-Over & metadata support + idempotent `IngestionJobService` with coverage metadata.

### Phase 7: Python ML Infrastructure & Training (`Stage 2.1`)
**Goal**: Build a reproducible Python ML pipeline (`ml/`) with Win Probability as the first production model, strict point-in-time features, automated leakage tests, Stage 1 heuristic benchmarking, and versioned artifact storage.
**Depends on**: Phase 6
**Success Criteria** (what must be TRUE):
  1. Python training connects via a read-only PostgreSQL role, uses match-grouped chronological train/val/test splits, and passes automated future-data leakage tests.
  2. Minimum dataset and coverage thresholds are enforced before training or inference; insufficient coverage returns `INSUFFICIENT_DATA`.
  3. Win Probability model beats or matches Stage 1 `WinProbabilityEvaluator` heuristic on Brier score, log loss, and ECE segmented by format (T20/ODI/Test); metadata/checksums/metrics are persisted in PostgreSQL (`ml_model_versions`, `ml_evaluations`) and artifacts in versioned storage.
  4. Bowling Allocation ML deliverable is explicitly gated on Win Probability passing evaluation.
**Plans**: 3 plans
- [x] 07-01: Python `ml/` project setup, read-only DB access, point-in-time feature store, chronological splits, and leakage tests.
- [x] 07-02: Win Probability training, Stage 1 baseline comparison (Brier/log-loss/ECE by format), and versioned artifact/metadata persistence.
- [x] 07-03: FastAPI inference service (`/predict/win-probability`), `INSUFFICIENT_DATA` guardrails, and Bowling Allocation gate definition.

### Phase 8: Spring Boot ↔ Python ML Integration (`Stage 2.2`)
**Goal**: Connect Spring Boot to Python ML inference with strict API contracts, timeouts, circuit-breaker fallback, and honest metadata propagation.
**Depends on**: Phase 7
**Success Criteria** (what must be TRUE):
  1. `MlInferenceClient` distinguishes Python service failures (timeout/5xx) from `INSUFFICIENT_DATA` responses; heuristic fallback is used only for genuine service failures when heuristic data is valid, and `INSUFFICIENT_DATA` is never silently converted into a fabricated prediction.
  2. `IntelligenceController` responses preserve `modelSource`, `modelVersion`, and `fallbackUsed` metadata, and `MatchEngine` deterministic calculations remain untouched.
  3. Timeout, circuit-breaker, and contract tests pass.
**Plans**: 2 plans
- [x] 08-01: `MlInferenceClient`, timeout/circuit-breaker configuration, and honest fallback wiring in `MatchIntelligenceService`.
- [x] 08-02: Prediction persistence (`ml_predictions`), `modelSource`/`modelVersion`/`fallbackUsed` API contracts, and integration/contract tests.

### Phase 9: Flutter Product Integration & Cross-Stack Verification (`Stage 2.3`)
**Goal**: Surface real ML predictions in Flutter with honest source/calibration indicators, and run a dedicated cross-stack verification gate.
**Depends on**: Phase 8
**Success Criteria** (what must be TRUE):
  1. Flutter intelligence views (`InsightsTab`, `WhyThisBallMattersCard`, `MomentumChart`, `MatchPreviewScreen`) display probability, `modelSource`, and calibration/confidence indicators only when backed by actual evaluation, preserving loading/empty/error/`INSUFFICIENT_DATA` states.
  2. Cross-stack verification gate passes: Spring Boot `mvnw clean verify`, Python `pytest` (including leakage & contract tests), Flutter `flutter analyze --no-fatal-infos` + `flutter test --coverage`, and RLS/read-only role checks.
**Plans**: 2 plans
- [x] 09-01: Flutter ML prediction wiring, `modelSource`/calibration UI, and widget tests for `PYTHON_ML` / `HEURISTIC_FALLBACK` / `INSUFFICIENT_DATA`.
- [x] 09-02: Cross-stack Stage 2 verification gate (Java + Python + Flutter + RLS + CI).

## Progress

| Phase | Plans Complete | Status | Completed |
|---|---|---|---|
| 1. GSD Baseline & Packaging Hygiene (`Stage 1.5.0`) | 1/1 | Complete | 2026-12-10 |
| 2. Backend Correctness, Bounded Queries & DTO Hardening (`Stage 1.5.1`) | 2/2 | Complete | 2026-12-10 |
| 3. Security Foundation & Supabase Auth / RLS (`Stage 1.5.2`) | 2/2 | Complete | 2026-12-10 |
| 4. Flutter Integration, Auth & Release Hardening (`Stage 1.5.3`) | 3/3 | Complete | 2026-12-10 |
| 5. Cross-Stack Testing & Stage 1.5 Exit Gate (`Stage 1.5.4`) | 1/1 | Complete | 2026-12-10 |
| 6. Canonical Cricket Data Expansion (`Stage 2.0`) | 2/2 | Complete (Conditional Pass) | 2026-12-12 |
| 7. Python ML Infrastructure & Training (`Stage 2.1`) | 3/3 | Complete (Conditional Pass) | 2026-12-12 |
| 8. Spring Boot ↔ Python ML Integration (`Stage 2.2`) | 2/2 | Complete (Conditional Pass) | 2026-12-12 |
| 9. Flutter Product Integration & Verification (`Stage 2.3`) | 2/2 | Complete (Conditional Pass) | 2026-12-12 |

*(Note: Stage 2 received a **CONDITIONAL PASS** in `stage2_audit_report.md` at `daeae4b`; live Supabase verification, real Cricsheet archive ingestion, and real Win Probability model training/promotion remain external operational prerequisites, and `crickbro.ml.enabled` remains `false`.)*

---

# Roadmap: CrickBro Stage 3 — Complete Cricket Analytics Product

## Overview

Stage 3 evolves CrickBro from a verified deterministic scoring & ML-ready foundation into a complete end-to-end cricket analytics product across interactive Match Centre & scoring, Historical Cricket Explorer, Player/Team/Series intelligence, Advanced Phase/Venue/Calibration analytics, Grounded AI Assistant & personalization, and Production Readiness.

- **Minimum Viable Stage 3 Scope (MVP / P0):** Phases **10, 11, 12, and 15** (plus P0 items in each).
- **Important Product Capabilities (P1):** Phases **13 and 14** (plus P1 items in Phases 10–12).
- **Stage 2 Operational Guardrail:** `crickbro.ml.enabled` remains `false` during Stage 3 development; heuristic intelligence serves predictions until a real Cricsheet model is trained and promoted.

## Stage 3 Phases

- [x] **Phase 10: Interactive Match Centre, Local Scoring & Truthful Preview (`Stage 3.0`)** — *P0*
- [x] **Phase 11: Historical Cricket Explorer & In-App Cricsheet Ingestion (`Stage 3.1`)** — *P0/P1* *(Committed `2fd5824` & verified with `V9` RLS)*
- [x] **Phase 12: Player & Team Intelligence, Matchups & Series Hub (`Stage 3.2`)** — *P0/P1* *(Plans `12-01`..`12-04` complete & verified; uncommitted pending review)*
- [x] **Phase 13: Advanced Cricket Analytics — Phases, Venues, Partnerships & Model Calibration (`Stage 3.3`)** — *P1* *(Committed `b3b3d63` & verified)*
- [x] **Phase 14: Grounded AI Cricket Assistant & Personalized User Experience (`Stage 3.4`)** — *P1* *(Plans `14-01`..`14-04` complete & verified; uncommitted awaiting review)*
- [x] **Phase 15: Production Readiness, Observability & Stage 3 Verification Gate (`Stage 3.5`)** — *P0/P1* *(Plans `15-01`..`15-04` complete; Stage 3 Exit Gate: **CONDITIONAL PASS**; uncommitted awaiting review)*

---

## Stage 3 Phase Details

### Phase 10: Interactive Match Centre, Local Scoring & Truthful Preview (`Stage 3.0`)
- **Priority:** P0 (MVP) | **Requirements:** [MC-01, MC-02, MC-03, MC-04, MC-05]
- **Business Objective:** Unlock the existing Stage 1 `MatchEngine`, `ReplayService`, and `HistoricalTacticalService` capabilities directly in Flutter and eliminate hardcoded `MatchPreviewScreen` fixtures.
- **User-Facing Outcome:** Authenticated users can create local `T20`/`ODI`/`TEST` matches, score deliveries live ball-by-ball, trigger Test declarations/follow-ons/draws, control match replays, view historical tactical precedents in `InsightsTab`, and see real team-form/venue-backed match previews (or honest `INSUFFICIENT_DATA`).
- **Backend Requirements:**
  - Add `GET /api/matches/{id}/preview` and `GET /api/live-matches/{id}/preview` (`MatchPreviewService` computing recent form, H2H, venue summary from `V6` + cache, returning `hasArchiveData` / `INSUFFICIENT_DATA` without fabricated percentages).
  - Reuse existing `MatchController`, `ReplayController`, and `HistoricalController` (`/tactical-precedents`) without modifying `MatchEngine`.
- **Flutter Requirements:**
  - Create Match dialog/screen (`POST /api/matches`), Live Scoring console (`POST /api/matches/{id}/events` with `X-Idempotency-Key` + Test actions), Replay control bar (`/api/replays/**`), Tactical Precedents card in `InsightsTab`, honest `MatchPreviewScreen`, and honest coordinate-availability labeling on `WagonWheelPainter`.
- **Database Requirements:** None (uses `V1`–`V8`).
- **ML Requirements:** None (`crickbro.ml.enabled=false`; uses heuristic intelligence).
- **API Contracts:** `GET /api/matches/{id}/preview`, `GET /api/live-matches/{id}/preview`, existing `POST /api/matches`, `POST /api/matches/{id}/events`, `/api/replays/**`, `GET /api/*-matches/{id}/tactical-precedents`.
- **Security Implications:** Match creation, ball scoring, Test lifecycle mutations, and replay mutations require valid Supabase JWT (`401` when unauthenticated, `403` for non-owners on `PRIVATE` matches under `V5` RLS).
- **Dependencies:** Phase 9 (Stage 2 baseline).
- **Plans:**
  - [x] `10-01`: Backend `MatchPreview` endpoint + Flutter Match Creation, Ball-by-Ball Scoring & Test Controls
  - [x] `10-02`: Flutter Replay Control Bar, Tactical Precedents UI, Truthful `MatchPreviewScreen` & WagonWheel Guard
- **Testing:**
  - *Unit:* `MatchPreviewServiceTest` (with/without archive matches), Flutter `MatchPreviewModel` & `ScoringState` unit tests.
  - *Integration:* `MatchPreviewControllerIntegrationTest` (`PUBLIC`/`PRIVATE` RLS + `401`/`403` checks).
  - *Widget:* `match_scoring_widget_test.dart`, `match_preview_widget_test.dart` (`200` real data, `INSUFFICIENT_DATA`, `401` auth prompt, `503` retry).
- **Acceptance Criteria & DoD:** Zero hardcoded `'W W L W W'`/`'58% / 42%'` in `MatchPreviewScreen`; authenticated end-to-end match creation → ball scoring → scorecard/intelligence refresh passes; `mvnw clean verify` and `flutter test` 100% green.

---

### Phase 11: Historical Cricket Explorer & In-App Cricsheet Ingestion (`Stage 3.1`)
- **Priority:** P0 (`HIST-01`, `HIST-02`) / P1 (`HIST-03`) | **Requirements:** [HIST-01, HIST-02, HIST-03]
- **Business Objective:** Make the `V6` canonical cricket archive searchable, browsable, and inspectable by end users and data operators.
- **User-Facing Outcome:** Users can browse and filter historical matches by format, team, venue, competition, season, date range, and Super Over status, open any match in `MatchCentreScreen`, and (when authenticated) upload Cricsheet `.json`/`.zip` archives and monitor dataset coverage.
- **Backend Requirements:**
  - `GET /api/historical/matches` (paginated via `PaginationHeaders`, SQL-filtered across `V6` `matches`, `teams`, `venues`, `competitions`, `seasons` with `PUBLIC`/`canonical_archive` visibility filter).
  - `GET /api/historical/datasets` returning `dataset_versions` + `ingestion_jobs` summaries (authenticated for `ingestion_jobs` per `V8` RLS).
- **Flutter Requirements:**
  - Evolve `ArchiveExplorerScreen` with tabbed Match Browser (filter chips + pagination + tap to `MatchCentreScreen`) and existing Scenario Similarity Search, plus authenticated Cricsheet Import & Dataset Status sheet/screen.
- **Database Requirements:** Additive Flyway **`V9__stage3_phase11_remediation.sql`** (`ingestion_jobs.last_heartbeat_at` + `idx_ingestion_jobs_status_heartbeat`, and tightened `visibility = 'PUBLIC'` / owner RLS replacing `canonical_archive = true` bypasses across `matches`, `innings`, `ball_events`, `replay_sessions`, `ml_predictions`); uses `V6` indexes; `V1`–`V8` remain untouched.
- **ML Requirements:** None.
- **API Contracts:** `GET /api/historical/matches`, `GET /api/historical/datasets`, `GET /api/historical/ingestion-jobs`, `GET /api/historical/ingestion-jobs/{jobId}`, existing `GET /api/historical/facets`, `POST /api/historical/import/batch`, additive `superOvers` on `GET /api/matches/{id}`.
- **Security Implications:** `GET /api/historical/matches` enforces `canonical_archive = true AND visibility = 'PUBLIC' AND source <> 'MANUAL'`; `POST /api/historical/import/batch` and `GET /api/historical/ingestion-jobs/**` enforce JWT authentication (`401`), operator authorization (`403`), zip traversal/zip-bomb caps, and rate limiting (`429`) under `V8` + `V9` RLS.
- **Dependencies:** Phase 10 (opens historical matches into enhanced `MatchCentreScreen`).
- **Plans:**
  - [x] `11-01`: Hardened Cricsheet Ingestion, Zip/Upload Security, Rate Limiting & Dataset/Job Tracking APIs
  - [x] `11-02`: Paginated SQL Historical Match Browser, SQL Archive Facets & Read-Only Super Over Scorecards
  - [x] `11-03`: Flutter `ArchiveExplorerScreen` (Match Browser, Scenarios, Import & Datasets), Multipart Client & Super Over Scorecard UI
- **Testing:**
  - *Unit & Negative Integration:* `HistoricalIngestionHardeningTest` (malformed JSON, zip traversal/bombs, duplicates, partial failure + retry, `401`/`403`/`429`, `V8` RLS), `HistoricalIngestionLifecycleTest` (deterministic heartbeat lease, `SKIP LOCKED` stale reconciliation, conditional status guards), `HistoricalMatchExplorerIntegrationTest` (filters, pagination headers, 4-combination `M-04` public/private/noncanonical/manual isolation across explorer & intelligence paths, `V9` `crickbro_app` RLS, Super Over detail parity).
  - *Widget:* `archive_explorer_widget_test.dart`, `ingestion_widget_test.dart` (empty archive, paginated results, `401`/`403`/`429`/`503` + retry, Super Over scorecard).
- **Acceptance Criteria & DoD:** Bounded SQL pagination (`X-Page`/`X-Size` headers), zero `PRIVATE` match leakage, end-to-end match browse → `MatchCentreScreen` verified.

---

### Phase 12: Player & Team Intelligence, Matchups & Series Hub (`Stage 3.2`)
- **Priority:** P0 (`INTEL-01..03`) / P1 (`INTEL-04..05`) | **Requirements:** [INTEL-01, INTEL-02, INTEL-03, INTEL-04, INTEL-05]
- **Business Objective:** Deliver truthful, format-aware player, team, matchup, and series/standings intelligence backed by `V6` canonical data.
- **User-Facing Outcome:** Users see honest error/retry states on `PlayerProfileScreen`, format/season-split player & team stats, interactive Batter-vs-Bowler matchup breakdowns, side-by-side Player & Team comparisons, and real `SeriesHubScreen` / `PointsTableScreen` driven by `V6` competitions/seasons.
- **Backend Requirements:**
  - Extend `DiscoveryService` (`PlayerProfileDto`, `TeamProfileDto`) with `byFormat` (`T20`/`ODI`/`TEST`) and `bySeason` breakdowns via bounded SQL aggregations (no full-table `ball_events` memory loads).
  - Add `GET /api/discovery/compare/players`, `GET /api/discovery/compare/teams`, `GET /api/discovery/series`, and `GET /api/discovery/series/{id}/standings` (computing P/W/L/T/NR/NRR/Pts from `V6` `competitions`/`seasons`/`matches`).
- **Flutter Requirements:**
  - Fix `PlayerProfileScreen` `catch (_)` fallback → honest error + retry; add format/season tabs; build Batter-vs-Bowler Matchup Explorer (`/api/historical/matchups`); build Player & Team Comparison screens; replace hardcoded `SeriesHubScreen` and `PointsTableScreen` with real API + honest empty state.
- **Database Requirements:** None (uses `V6` `teams`, `competitions`, `seasons`, `matches`).
- **ML Requirements:** None.
- **API Contracts:** `GET /api/discovery/players/{name}`, `GET /api/discovery/teams/{name}`, `GET /api/discovery/compare/players`, `GET /api/discovery/compare/teams`, `GET /api/discovery/series`, `GET /api/discovery/series/{id}/standings`.
- **Security Implications:** All public historical aggregations filter strictly on `canonical_archive = TRUE AND visibility = 'PUBLIC' AND source <> 'MANUAL'` so `PRIVATE` user matches and `MANUAL` matches never leak into public player/team/comparison/series stats, while preserving owner-only access to private matches.
- **Dependencies:** Phase 11 (canonical archive browsing & `V6` facets).
- **Plans:**
  - [x] `12-01` (Wave 1): Backend Player/Team Career, Format/Season Splits & Comparison Intelligence + `DiscoveryIntelligenceIntegrationTest`
  - [x] `12-02` (Wave 1): Backend Series Hub, ICC NRR Standings (`SeriesStandingsCalculator`) & Matchup Hardening + `SeriesHubIntegrationTest`
  - [x] `12-03` (Wave 2): Flutter `PlayerProfileScreen`, `TeamProfileScreen`, `MatchupExplorerScreen` & `ComparisonScreen` + Widget Tests
  - [x] `12-04` (Wave 3): Flutter `SeriesHubScreen`, `PointsTableScreen` & Cross-Stack Regression Gate
- **Testing:**
  - *Unit:* `SeriesStandingsCalculatorTest` (ICC all-out NRR, tie/draw/NR, Super Over exclusion, Test `N/A`).
  - *Integration:* `DiscoveryIntelligenceIntegrationTest`, `SeriesHubIntegrationTest`, `TargetedQueryPerformanceTest` (format/season splits, `M-04` `PRIVATE`/`MANUAL` isolation under `crickbro_app` `NOBYPASSRLS`, bounded query assertions, `400`/`404`/`429` guards).
  - *Widget:* `player_profile_widget_test.dart`, `team_profile_widget_test.dart`, `matchup_explorer_widget_test.dart`, `comparison_widget_test.dart`, `series_hub_widget_test.dart`.
- **Acceptance Criteria & DoD:** Zero hardcoded `'Border-Gavaskar Trophy'` or `'ICC Champions Trophy'` fixtures; `PlayerProfileScreen` never masks `503` with sample data; season-scoped H2H (`M-1`), ID-safe leaderboards (`L-1`), async sequence guards (`L-2`), and pagination/autocomplete/swap tests (`L-3`) verified (`124/124` backend, `10/10` Python ML, `68/68` Flutter + web build).

---

### Phase 13: Advanced Cricket Analytics — Phases, Venues, Partnerships & Model Calibration (`Stage 3.3`)
- **Priority:** P1 | **Requirements:** [ADV-01, ADV-02, ADV-03, ADV-04]
- **Business Objective:** Surface deep tactical cricket analytics (phase splits, venue profiles, partnership/scoring patterns) and transparent ML/heuristic calibration metrics.
- **User-Facing Outcome:** Users can inspect Powerplay/Middle/Death efficiency, venue chase biases and par scores, innings partnership & scoring-zone breakdowns, and live model calibration (Brier, log loss, ECE, `crickbro.ml.enabled` status).
- **Backend Requirements:**
  - `PhaseAnalyticsService` (`GET /api/analytics/phases` by match, team, or player using `TacticalConstants` `POWERPLAY`/`MIDDLE`/`DEATH`).
  - `VenueAnalyticsService` (`GET /api/historical/venues`, `GET /api/historical/venues/{id}/analytics` using `V6` `venues`).
  - `PartnershipAnalyticsService` (`GET /api/matches/{id}/partnerships` & `GET /api/live-matches/{id}/partnerships`).
- **Flutter Requirements:**
  - Phase-breakdown charts in `MatchCentreScreen` / `TeamProfileScreen`, `VenueProfileScreen`, enhanced Partnership breakdown view, and **Model Calibration & Evaluation** screen wired to `GET /api/intelligence/win-probability/evaluation` and `GET /api/intelligence/ml/evaluations`.
- **Database Requirements:** None (uses `V6` `venues` + indexed `ball_events`).
- **ML Requirements:** Read-only surfacing of `ml_model_versions` / `ml_evaluations` + Stage 1 heuristic evaluation; `crickbro.ml.enabled` remains `false`.
- **API Contracts:** `GET /api/analytics/phases`, `GET /api/matches/{matchId}/phases`, `GET /api/live-matches/{matchId}/phases`, `GET /api/analytics/partnerships`, `GET /api/matches/{matchId}/partnerships`, `GET /api/live-matches/{matchId}/partnerships`, `GET /api/historical/venues`, `GET /api/historical/venues/{venueKey}/analytics`, `GET /api/intelligence/calibration`.
- **Security Implications:** Respect match visibility (`PUBLIC`/`canonical_archive`/owner) on match-level phase & partnership endpoints; all archive analytics enforce `canonical_archive = TRUE AND visibility = 'PUBLIC' AND UPPER(COALESCE(source, '')) <> 'MANUAL'` under `V9` `crickbro_app` `NOBYPASSRLS`.
- **Dependencies:** Phase 12 (Team/Player profiles & `V6` aggregations).
- **Plans:**
  - [x] `13-01` (Wave 1): Backend Match Phase Analytics (`PhaseAnalyticsService`) & Partnership Analytics (`PartnershipAnalyticsService`) + `PhaseAndPartnershipUnitTest` + `AdvancedAnalyticsIntegrationTest`
  - [x] `13-02` (Wave 1): Backend Venue Intelligence (`VenueAnalyticsService`) & Model Calibration (`ModelCalibrationService`) + `VenueAnalyticsIntegrationTest` + `ModelCalibrationIntegrationTest`
  - [x] `13-03` (Wave 2): Flutter Phase, Partnership & Venue Intelligence UI (`VenueProfileScreen`, `PhaseAndPartnershipExplorerScreen`, `InsightsTab`) + Widget Tests
  - [x] `13-04` (Wave 3): Flutter Model Calibration Dashboard (`ModelCalibrationScreen`) & Cross-Stack Exit Gate (`13-VERIFICATION.md`)
- **Testing:**
  - *Unit:* `PhaseAnalyticsServiceTest`, `VenueAnalyticsServiceTest`.
  - *Integration:* `AdvancedAnalyticsIntegrationTest` (T20/ODI phase boundaries, venue aggregation).
  - *Widget:* `calibration_dashboard_widget_test.dart`, `venue_analytics_widget_test.dart`.
- **Acceptance Criteria & DoD:** All phase/venue/partnership stats report exact `sampleSize` and `dataSource`; calibration dashboard accurately reflects `crickbro.ml.enabled=false` when no model is promoted.

---

### Phase 14: Grounded AI Cricket Assistant & Personalized User Experience (`Stage 3.4`)
- **Priority:** P1 | **Requirements:** [AI-01, AI-02, UX-01, UX-02, UX-03]
- **Business Objective:** Make the `GROUNDED_ENGINE` AI assistant genuinely useful across players, teams, venues, and matches with strict evidence citations, and persist user saves, follows, preferences, and notifications under `V10` RLS.
- **User-Facing Outcome:** Users can ask natural-language questions about players, teams, venues, matchups, and matches with verifiable source citations; save/bookmark matches and follow players persistently; manage notifications; and customize their Home dashboard via searchable `SettingsScreen` favorites.
- **Backend Requirements:**
  - Expand `AiCompanionService` (`GROUNDED_ENGINE`) routing to `DiscoveryService`, `VenueAnalyticsService`, and `HistoricalMatch` search; attach structured `citations` (`source`, `sampleSize`) and explicit unavailable/error messages (no silent `catch`).
  - `UserEngagementService` for `saved_matches`, `saved_players`, and `user_notifications` (`GET/POST/DELETE`, `PATCH /read-all`).
- **Database Requirements:**
  - Additive Flyway **`V10__stage3_user_saved_and_notifications.sql`** creating `saved_matches`, `saved_players`, `user_notifications` with `owner_user_id UUID NOT NULL REFERENCES user_profiles(id) ON DELETE CASCADE`, `GRANT SELECT, INSERT, UPDATE, DELETE TO crickbro_app`, and `ENABLE` + `FORCE ROW LEVEL SECURITY` (`owner_user_id = current_app_user_id()`). (`V1`–`V9` immutable.)
- **Flutter Requirements:**
  - Remove/honestly gate mocked voice STT/TTS buttons in `AiChatScreen` / `ChatConversationScreen`; display AI source citations; wire persistent Follow/Save on `PlayerProfileScreen` & `MatchCentreScreen`; wire `NotificationsScreen` `Mark all read` to backend; add personalized Home dashboard section and searchable canonical team/player pickers in `SettingsScreen` (fixing dead chevron).
- **ML Requirements:** None (`P2` external LLM remains deferred).
- **API Contracts:** `POST /api/ai/chat` (extended with `citations`), `GET/POST/DELETE /api/users/saved-matches`, `GET/POST/DELETE /api/users/saved-players`, `GET/PATCH /api/discovery/notifications`.
- **Security Implications:** All `V10` user tables require verified Supabase JWT (`401` anonymous) and enforce strict `owner_user_id = current_app_user_id()` under `NOBYPASSRLS` `crickbro_app` (`403`/empty on cross-user access).
- **Dependencies:** Phases 12 & 13 (Player, Team, and Venue services for AI grounding).
- **Testing:**
  - *Unit:* `AiCompanionGroundingTest` (verifies zero fabricated stats on unknown entities).
  - *Integration:* `V10RlsIsolationIntegrationTest` (User A vs User B under `crickbro_app` `NOBYPASSRLS`), `AiCompanionIntegrationTest`.
  - *Widget:* `ai_chat_widget_test.dart`, `personalization_widget_test.dart`.
- **Acceptance Criteria & DoD:** Zero mocked voice buttons; `V10` RLS isolation verified across two users; `PlayerProfileScreen` follow state persists across restarts.

---

### Phase 15: Production Readiness, Observability & Stage 3 Verification Gate (`Stage 3.5`)
- **Priority:** P0/P1 | **Requirements:** [PROD-01, PROD-02, PROD-03, PROD-04]
- **Business Objective:** Harden CrickBro for production deployment, verify operational readiness, and execute the Stage 3 cross-stack exit gate.
- **User-Facing Outcome:** Reliable, rate-limited APIs, graceful degradation under load, and reproducible deployment/operations for the full Flutter + Spring Boot + PostgreSQL/Supabase + Python ML stack.
- **Backend Requirements:**
  - Rate limiting / abuse guardrails on public search, matchup, AI chat, and batch-import endpoints (`429 Too Many Requests` with `ApiErrorResponse`).
  - SQL query timeout guardrails (`spring.jpa.properties.jakarta.persistence.query.timeout`).
  - Propagate `X-Correlation-Id` from `RequestCorrelationFilter` to `MlInferenceClient` and expose `/actuator/health` readiness including ML dependency status (honest `DOWN`/`DISABLED` when `crickbro.ml.enabled=false`).
- **Flutter Requirements:**
  - Handle `429 Too Many Requests` cleanly with retry-after messaging in `ApiClient` / `state_feedback.dart`.
- **Database & Operations Requirements:**
  - Live Supabase preflight verification script (`docs/SUPABASE_PREFLIGHT.md` + SQL/CLI check script for `crickbro_app` `NOBYPASSRLS`, `crickbro_ml_ro`, JWKS `ES256`/`RS256`, pooling mode `5432` vs `6543` `prepareThreshold=0`).
  - Updated `docker-compose.yml` + `docs/DEPLOYMENT_RUNBOOK.md` (backup/recovery, rollback, Stage 2→3 ML activation checklist keeping `crickbro.ml.enabled=false`).
- **ML Requirements:** `crickbro.ml.enabled` remains `false`; verify `/health` contract & `X-Correlation-Id` logging in FastAPI `app.py` (no model training/promotion in this phase).
- **API Contracts:** `429` `ApiErrorResponse`, `/actuator/health`, `X-Correlation-Id` header.
- **Security Implications:** Rate limiting prevents DoS on heavy archive/search queries; preflight script verifies `NOBYPASSRLS` and PostgREST lockdown before live cutover.
- **Dependencies:** Phases 10–14 (`15-01` & `15-02` run in Wave 1; `15-03` depends on `15-01` & `15-02` in Wave 2; `15-04` depends on `15-01`..`15-03` in Wave 3).
- **Plans:**
  - [x] `15-01` (Wave 1): Production Security & Supabase Preflight (`docs/SUPABASE_PREFLIGHT.md`, `scripts/supabase_preflight.sql`, `scripts/supabase_preflight.ps1`, query/statement timeout safety, `ProductionSecurityPreflightTest` + `HIGH-01`..`LOW-02` remediation)
  - [x] `15-02` (Wave 1): Observability, Reliability & Operational Health (`MlInferenceClient` + FastAPI `X-Correlation-Id`, `MlHealthIndicator`, AI chat `429` rate limiting, Flutter `Retry-After` handling, `docs/DEPLOYMENT_RUNBOOK.md`, `ObservabilityAndRateLimitTest`)
  - [x] `15-03` (Wave 2, depends on `15-01`, `15-02`): Cross-Stack Release Candidate Verification (`mvnw clean verify`, `pytest -v`, `flutter analyze`/`test --coverage`/`build web`, CI parity, `15-03-VERIFICATION.md`)
  - [x] `15-04` (Wave 3, depends on `15-01`..`15-03`): Stage 3 Exit Gate (24-requirement traceability, 4-gate evaluation, `15-04-VERIFICATION.md` separating Stage 3 dev completion from live deployment & ML promotion)
- **Testing:**
  - *Unit & Integration:* `ProductionSecurityPreflightTest`, `ObservabilityAndRateLimitTest`, `V1`–`V10` Flyway + `NOBYPASSRLS` full suite, `ml/tests/test_inference_api.py` correlation-ID test, `frontend/test/api_client_observability_test.dart`.
  - *Cross-Stack Exit Gate:* `cd backend; .\mvnw.cmd clean verify`, `cd ml; py -m pytest -v`, `cd frontend; C:\src\flutter\bin\flutter.bat analyze --no-fatal-infos --no-fatal-warnings --no-pub`, `cd frontend; C:\src\flutter\bin\flutter.bat test --coverage --no-pub`, `cd frontend; C:\src\flutter\bin\flutter.bat build web --no-pub`, and `.github/workflows/ci.yml` parity.
- **Acceptance Criteria & DoD:** All cross-stack suites 100% green, Stage 3 exit checklist signed off (`PASS` / `CONDITIONAL PASS` / `FAIL` separating Stage 3 dev completion from live deployment), `crickbro.ml.enabled=false` preserved until operational ML promotion.

---

# Roadmap: CrickBro Stage 4 — Advanced Cricket Intelligence & Predictive Analytics (v4.0 — DEVELOPMENT COMPLETE — CONDITIONAL PASS)

*(See `.planning/STAGE4-PLANNING-SUMMARY.md` for full dependency map, risk register, and architectural questions.)*

## Stage 4 Phases (`Stage 4.0`–`4.5`)

- [x] **Phase 16: Real Cricsheet Bulk Ingestion & Data Quality Gate (`Stage 4.0`)** - Bulk Cricsheet archive ingestion, ball-by-ball `MatchEngine` reconciliation, excluded/duplicate/unsupported event tracking, and zero-hidden-mismatch quality gate (Committed `9389ae1`).
- [x] **Phase 17: Win Probability ML Training, Calibration & Promotion Gate (`Stage 4.1`)** - Chronological match-grouped training (`17-01` & `17-02` complete & verified on synthetic fixtures: `33/33` Python ML, `15/15` backend; real-data training & `crickbro.ml.enabled` promotion blocked on curated Cricsheet bulk ingestion & explicit approval; multi-format `ModelStore` deferred to Phase 20).
- [x] **Phase 18: Bowling Allocation & Tactical Prediction Intelligence (`Stage 4.2`)** - Tactical bowler-over allocation model & matchup recommendations (depends on Phase 16; independent of Phase 17), compared against Stage 1 `BowlingAllocationPredictor` priors with uncertainty & fallback (`18-01` & `18-02` complete & audited `PASS` on synthetic fixtures; `18-VERIFICATION.md` recorded; `crickbro.ml.enabled=false`).
- [x] **Phase 19: Player Performance Forecasting & Tournament Intelligence (`Stage 4.3`)** - Out-of-sample player form/venue forecasting with explicit horizons & minimum evidence (`< 10` innings -> `INSUFFICIENT_DATA`) + NRR/qualification simulator (depends on Phase 16; independent of Phases 17 & 18; **`19-01` & `19-02` complete with `CONDITIONAL PASS` on synthetic/mocked fixtures: `180/180` backend `mvnw clean verify`, `101/101` Flutter, `60/60` Python ML; `19-VERIFICATION.md` recorded; `crickbro.ml.enabled=false`, `CRICKBRO_TOURNAMENT_SIM_ENABLED=false`, no real Cricsheet training or model promotion; Phase 20 pending**).
- [x] **Phase 20: Model Registry, Drift Monitoring, Rollback & Grounded AI (`Stage 4.4`)** - Multi-slot `ModelSlotKey` registry + SHA-256 integrity (`20-A`), `N >= 100` PSI (`> 0.20` non-fatal investigation) drift monitoring (`20-B`), cache invalidation + `< 5s` measurable rollback & failure recovery (`20-C`), and Grounded AI provenance/fail-closed guards (`20-D`) (depends on Phases 17–19; **`20-01` & `20-02` complete with `CONDITIONAL PASS`: `191/191` backend `mvnw clean verify`, `76/76` Python ML, `103/103` Flutter + web build; `20-VERIFICATION.md` recorded; `crickbro.ml.enabled=false`, no `V11`**).
- [x] **Phase 21: Stage 4 Cross-Stack Verification & Exit Gate (`Stage 4.5`)** - Requirement-to-test traceability matrix, full-stack regression (`mvnw clean verify` `191/191`, `pytest` `76/76`, `flutter test --coverage` `103/103` & `build web`), `< 5s` rollback checks (`84.90 ms` Python / `53 ms` Spring), security/RLS & `MatchEngine`/`V1`–`V10` immutability checks (**Complete with `CONDITIONAL PASS` — `21-VERIFICATION.md`; live Supabase, real Cricsheet bulk ingestion/training, and model promotion remain external operational prerequisites**).

---

# Roadmap: CrickBro Stage 5 — Production Readiness (`v5.0` — IN PROGRESS)

*(See `.planning/STAGE5-PLANNING-SUMMARY.md` and `.planning/STAGE5-ARCHITECTURE-AND-RISKS.md` for full dependency map, 12-domain assessment, and 10-gate release matrix.)*

## Stage 5 Phases (`Stage 5.0`–`5.6`)

- [x] **Phase 22: Production Architecture and Infrastructure (`Stage 5.0`)** - Development complete with **`CONDITIONAL PASS`** (not production-ready): CIDR-based `TrustedProxyForwardedHeaderFilter`, `CricketDataCoordinationStore` SPI + default-off polling + bounded cache, Dockerfiles (`uvicorn --workers 1`, non-root, external Supabase), runtime `kReleaseMode` Flutter validation, and `release-build.yml` (`202/202` backend, `76/76` Python ML, `108/108` Flutter + release web build, `uvicorn` `/health` OK, `0` `embedded-postgres` in runtime JAR; Docker, Trivy, and Gitleaks unverified locally; real distributed coordination backend remains an operational requirement — `22-VERIFICATION.md`).
- [ ] **Phase 23: Supabase Production Readiness and Security (`Stage 5.1`)** - Planned (`23-01-PLAN.md` — awaiting execution authorization).
- [ ] **Phase 24: Real Cricsheet Ingestion and Reconciliation (`Stage 5.2`)** - Planned (`24-01-PLAN.md`).
- [ ] **Phase 25: Real-Data ML Training and Promotion (`Stage 5.3`)** - Planned (`25-01-PLAN.md`).
- [ ] **Phase 26: Production Security, Performance and Resilience (`Stage 5.4`)** - Planned (`26-01-PLAN.md`).
- [ ] **Phase 27: Staging Deployment and Operational Acceptance (`Stage 5.5`)** - Planned (`27-01-PLAN.md`).
- [ ] **Phase 28: Production Release Readiness and Go/No-Go (`Stage 5.6`)** - Planned (`28-01-PLAN.md`).
