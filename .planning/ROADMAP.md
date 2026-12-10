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

## Progress

| Phase | Plans Complete | Status | Completed |
|---|---|---|---|
| 1. GSD Baseline & Packaging Hygiene (`Stage 1.5.0`) | 1/1 | Complete | 2026-12-10 |
| 2. Backend Correctness, Bounded Queries & DTO Hardening (`Stage 1.5.1`) | 2/2 | Complete | 2026-12-10 |
| 3. Security Foundation & Supabase Auth / RLS (`Stage 1.5.2`) | 2/2 | Complete | 2026-12-10 |
| 4. Flutter Integration, Auth & Release Hardening (`Stage 1.5.3`) | 3/3 | Complete | 2026-12-10 |
| 5. Cross-Stack Testing & Stage 1.5 Exit Gate (`Stage 1.5.4`) | 1/1 | Complete | 2026-12-10 |
