---
last_mapped_commit: d85dfe79ccd1265188c3628551d31b2ea7c2bb71
last_mapped_at: 2026-12-10
---
# Testing Patterns

**Analysis Date:** 2026-12-10

## Test Framework

**Backend (`backend/`):**
- **Framework:** JUnit 5 (`spring-boot-starter-test`), AssertJ assertions, Mockito (`@ExtendWith(MockitoExtension.class)`), Spring `MockMvc` (`@AutoConfigureMockMvc`), `MockRestServiceServer`.
- **Database Test Harness:** `PostgresIntegrationTestSupport` (`backend/src/test/java/com/crickbro/support/PostgresIntegrationTestSupport.java`) tries Testcontainers `postgres:16-alpine` first (`isDockerAvailable()` with `DockerClientFactory`) and falls back transparently to `io.zonky.test.db.postgres.embedded.EmbeddedPostgres` (PostgreSQL `14.15`), disabling external `.env` / `../.env` imports (`crickbro.env-file`, `crickbro.parent-env-file`) so tests never touch live Supabase or secrets.
- **Verified Run (2026-12-10):** `.\mvnw.cmd test` ran `67` tests across `22` test classes (`Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS` in `33.232 s`), using Java `17.0.21.0.2` and `EmbeddedPostgres` `14.15`.

**Frontend (`frontend/`):**
- **Framework:** `flutter_test` SDK + `package:http/testing.dart` (`MockClient`).
- **Verified Run (2026-12-10):** `flutter test --no-pub` ran `18` tests across `8` test files (`+18: All tests passed!`, `exit code 0` in ~4s).
- **Static Analysis (2026-12-10):** `flutter analyze --no-pub` exited with code `1` (`46 issues found`, all `info`-level `package:flutter/material.dart` deprecation warnings under `Flutter 3.50.2`).

## Test File Organization

- **Backend (`22` test classes under `backend/src/test/java/com/crickbro/`):**
  - Integration / DB tests (`*IntegrationTest.java` + `SchemaMigrationTest.java`): 12 classes totaling 28 tests (`DemoSeedingIntegrationTest` [2], `ErrorHandlingIntegrationTest` [3], `FanEngagementAndAiIntegrationTest` [3], `HistoricalReplayIntegrationTest` [1], `HistoricalScenarioIntegrationTest` [1], `MatchApiIntegrationTest` [1], `PlayerMatchupAndTacticalIntegrationTest` [1], `ReplayAndConcurrencyIntegrationTest` [3], `SchemaMigrationTest` [1], `SupabaseAndHealthIntegrationTest` [4], `TargetedQueryPerformanceTest` [4], `ValidationAndPaginationIntegrationTest` [4]).
  - Unit / domain / mock tests: 10 classes totaling 39 tests (`CricketDataCacheServiceTest` [3], `CricketDataOrgProviderTest` [5], `MatchEnginePropertyTest` [3], `MatchEngineTest` [9], `TestMatchEngineTest` [4], `BallInsightServiceTest` [2], `MatchIntelligenceEngineTest` [6], `WinProbabilityEvaluationTest` [1], `CricsheetParserTest` [5], `MatchServiceTest` [1]).
- **Frontend (`8` test files under `frontend/test/`):**
  - Unit tests (`core/api_config_test.dart` [2], `core/cricket_math_test.dart` [4], `data/crickbro_api_service_test.dart` [3]).
  - Widget tests (`widget_test.dart` [1], `features/home_and_discovery_test.dart` [1], `features/match_centre_test.dart` [1], `features/reels_ai_streaming_test.dart` [3], `widgets/opening_and_nav_test.dart` [3]).

## Test Structure

- **Integration Tests:** Share an embedded PostgreSQL instance across Spring context tests cleanly via `PostgresIntegrationTestSupport` static initializer, testing Flyway migrations, Hibernate `ddl-auto: validate`, MockMvc REST endpoints, pagination headers, optimistic/pessimistic concurrency (`ReplayAndConcurrencyIntegrationTest`), and count assertions (`TargetedQueryPerformanceTest`).
- **Evaluation Harness:** `WinProbabilityEvaluationTest` runs `WinProbabilityEvaluator` against 4 tiny hand-authored JSON files (`backend/src/test/resources/datasets/eval/*.json`, ~12–26 deliveries each).

## Mocking

- **Backend:**
  - `CricketDataCacheServiceTest`: Mocks `CricketDataProvider` with Mockito.
  - `CricketDataOrgProviderTest`: Uses Spring `MockRestServiceServer` against static JSON fixtures (`fixtures/provider/*.json`) — real CricketData.org live HTTP responses are unverified against current schemas.
  - `MatchServiceTest`: Uses Mockito `@Mock` repositories for idempotency check.
- **Frontend (Critical Weakness):**
  - All 5 Flutter widget test files pass a `MockClient((_) async => http.Response('offline', 503))` to `ApiClient` (`widget_test.dart:19`, `home_and_discovery_test.dart:16`, `match_centre_test.dart:16`, `reels_ai_streaming_test.dart:17`). Because `AppState` swallows HTTP `503` errors and falls back silently to `SampleDataRepository`, widget tests pass while never rendering real backend JSON responses or UI error banners.

## Fixtures and Factories

- `backend/src/test/resources/fixtures/sample-cricsheet-t20.json` (26 deliveries, 2 overs/innings)
- `backend/src/test/resources/fixtures/provider/*.json` (`current_matches.json`, `matches_upcoming.json`, `match_scorecard.json`, `match_squad.json`, `match_bbb.json`)
- `backend/src/test/resources/datasets/eval/eval_*.json` (4 miniature synthetic matches)

## Coverage

- **Unavailable:** Neither backend (`pom.xml` has no `jacoco-maven-plugin`; `backend/target/site/jacoco` absent) nor frontend (`frontend/coverage` absent) generates or enforces code coverage reports.

## Test Types

- **Unit Tests:** Strong coverage of core scoring state machine (`MatchEngineTest`, `TestMatchEngineTest`, `MatchEnginePropertyTest`), Cricsheet JSON parsing (`CricsheetParserTest`), and Dart cricket math (`cricket_math_test.dart`).
- **Integration Tests:** Real PostgreSQL Flyway + Hibernate validation, local match/replay lifecycle, validation boundaries, pagination headers, and batch import dedup.
- **Missing Test Types:** Live Supabase TLS/schema connection test in CI, real Cricsheet Super Over / >6 batter-run / large-dataset ingestion stress tests, security/auth/RBAC tests, contract tests between actual Spring JSON outputs and Flutter models, real HTTP-200 Flutter widget integration tests, and error-banner Flutter widget tests.

## Common Patterns

- Property-like invariant checks (`MatchEnginePropertyTest`) assert monotonic score/legal-ball invariants across simulated ball sequences.
- Integration tests import JSON fixtures via `/api/replays/import` or `/api/historical/import/batch` inside each test without resetting sequence state globally, relying on unique UUIDs per test.

---

*Testing patterns analysis: 2026-12-10*
