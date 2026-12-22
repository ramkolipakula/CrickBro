---
phase: 19-player-performance-forecasting-and-tournament-intelligence
plan: 02
subsystem: spring-boot-and-flutter-intelligence
tags: [player-forecasting, tournament-intelligence, stage1-fallback, flutter-ui, regression-remediation]
requires:
  - Phase 19-01 Python ML FastAPI endpoints and schemas
provides:
  - Timeout-bounded, circuit-breaker-protected MlInferenceClient support for /predict/player-forecast and /predict/tournament-intelligence
  - Independent BATTING/BOWLING PlayerForecastService with >= 10 innings / >= 60 balls gates and STAGE1_DETERMINISTIC_FALLBACK
  - TournamentIntelligenceService preserving STAGE1_DETERMINISTIC_STANDINGS and gated ML_MODEL / UNAVAILABLE / INSUFFICIENT_DATA projections
  - IntelligenceController endpoints with X-Model-Source and X-Model-Version headers plus SecurityConfig permit/auth rules
  - Flutter PlayerForecastCard, TournamentIntelligenceView, API client methods, and widget tests in frontend/
  - Backend regression fixes across SeriesHubIntegrationTest, HistoricalIngestionHardeningTest, HistoricalIngestionLifecycleTest, and Phase16PostgresIntegrationTest
affects:
  - Phase 20 Model Registry, Drift Monitoring, Rollback & Grounded AI (pending)
tech-stack:
  added: []
  patterns:
    - Strict distinction across ML_MODEL, STAGE1_DETERMINISTIC_FALLBACK, STAGE1_DETERMINISTIC_STANDINGS, INSUFFICIENT_DATA, and UNAVAILABLE
    - On-demand Flutter forecast/projection triggers preserving existing screen initial-load behavior
    - Idempotent PostgreSQL role cleanup in EmbeddedPostgres integration tests
key-files:
  created:
    - backend/src/main/java/com/crickbro/intelligence/PlayerForecastService.java
    - backend/src/main/java/com/crickbro/intelligence/TournamentIntelligenceService.java
    - backend/src/test/java/com/crickbro/intelligence/PlayerForecastServiceTest.java
    - backend/src/test/java/com/crickbro/intelligence/TournamentIntelligenceServiceTest.java
    - frontend/lib/features/intelligence/player_forecast_card.dart
    - frontend/lib/features/intelligence/tournament_intelligence_view.dart
    - frontend/test/features/intelligence/player_forecast_card_test.dart
    - frontend/test/features/intelligence/tournament_intelligence_view_test.dart
  modified:
    - backend/src/main/java/com/crickbro/intelligence/MlInferenceClient.java
    - backend/src/main/java/com/crickbro/intelligence/IntelligenceController.java
    - backend/src/main/java/com/crickbro/security/SecurityConfig.java
    - backend/src/test/java/com/crickbro/intelligence/IntelligenceContractTest.java
    - backend/src/test/java/com/crickbro/discovery/SeriesHubIntegrationTest.java
    - backend/src/test/java/com/crickbro/historical/HistoricalIngestionHardeningTest.java
    - backend/src/test/java/com/crickbro/historical/HistoricalIngestionLifecycleTest.java
    - backend/src/test/java/com/crickbro/historical/Phase16PostgresIntegrationTest.java
    - frontend/lib/data/models/intelligence_models.dart
    - frontend/lib/data/services/crickbro_api_service.dart
    - frontend/lib/features/discovery/player_profile_screen.dart
    - frontend/lib/features/discovery/points_table_screen.dart
    - .planning/ROADMAP.md
    - .planning/STATE.md
key-decisions:
  - "Implemented Flutter Phase 19-02 widgets under frontend/ (the repository's actual Flutter root) rather than flutter_app/."
  - "Preserved crickbro.ml.enabled=false and CRICKBRO_TOURNAMENT_SIM_ENABLED=false; Stage 1 averages and standings remain authoritative."
  - "Aligned SeriesHubIntegrationTest, HistoricalIngestionHardeningTest, HistoricalIngestionLifecycleTest, and Phase16PostgresIntegrationTest with Phase 16's curated-format, rejection-audit dataset_versions, and EmbeddedPostgres role-cleanup contracts without weakening guarantees."
duration: 1 session
completed: 2026-12-15
---

# Phase 19-02: Spring Boot Integration, Stage 1 Fallbacks & Flutter Presentation Summary

**Integrated player performance forecasting and tournament intelligence into Spring Boot (`MlInferenceClient`, `PlayerForecastService`, `TournamentIntelligenceService`, `IntelligenceController`, `SecurityConfig`) and Flutter (`frontend/`), and resolved four pre-existing Phase 16 backend regression test failures — achieving `180/180` backend `mvnw clean verify`, `101/101` Flutter tests, and `60/60` Python ML tests on synthetic/mocked fixtures with `crickbro.ml.enabled=false`.**

## What Was Implemented

1. **Spring Boot ML Client & Services ([MlInferenceClient.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/intelligence/MlInferenceClient.java), [PlayerForecastService.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/intelligence/PlayerForecastService.java), [TournamentIntelligenceService.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/intelligence/TournamentIntelligenceService.java)):**
   - Added timeout-bounded, circuit-breaker-protected `predictPlayerForecast(...)` and `predictTournamentIntelligence(...)` methods (with optional Bearer token `crickbro.ml.tournament-sim-auth-token` and `X-Correlation-Id` propagation).
   - `PlayerForecastService` enforces independent `BATTING` (`>= 10` innings, `>= 60` balls) and `BOWLING` (`>= 10` innings, `>= 60` legal balls) eligibility per format (`T20`, `ODI`, `TEST`), rejects ambiguous players with `INSUFFICIENT_DATA`, returns `STAGE1_DETERMINISTIC_FALLBACK` when `crickbro.ml.enabled=false` or ML fails, and fails closed on `NO_PROMOTED_MODEL`.
   - `TournamentIntelligenceService` serves current deterministic standings (`STAGE1_DETERMINISTIC_STANDINGS`) from `SeriesIntelligenceService` / `SeriesStandingsCalculator` and marks probabilistic qualification projections `UNAVAILABLE` when ML is disabled/unavailable or `INSUFFICIENT_DATA` when competition rules or remaining fixtures are missing.
2. **Controllers & Security ([IntelligenceController.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/intelligence/IntelligenceController.java), [SecurityConfig.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/security/SecurityConfig.java)):**
   - Exposed `GET /api/intelligence/player-forecast` and `GET /api/intelligence/tournament/{seriesId}` (with `X-Model-Source` and `X-Model-Version` headers) as read-only public endpoints, and authenticated `POST /api/intelligence/tournament/simulate`.
3. **Flutter Presentation (`frontend/`):**
   - Added `PlayerForecastModel`, `TournamentIntelligenceModel`, `TournamentQualificationProjectionModel`, `TournamentLeaderProjectionModel` in [intelligence_models.dart](file:///d:/CrickBro/frontend/lib/data/models/intelligence_models.dart) and API calls in [crickbro_api_service.dart](file:///d:/CrickBro/frontend/lib/data/services/crickbro_api_service.dart).
   - Built [player_forecast_card.dart](file:///d:/CrickBro/frontend/lib/features/intelligence/player_forecast_card.dart) and [tournament_intelligence_view.dart](file:///d:/CrickBro/frontend/lib/features/intelligence/tournament_intelligence_view.dart) with loading, error + retry, `INSUFFICIENT_DATA`, `UNAVAILABLE`, `STAGE1_DETERMINISTIC_FALLBACK`, `STAGE1_DETERMINISTIC_STANDINGS`, and `ML_MODEL` uncertainty-band UI, wired on demand into `PlayerProfileScreen` and `PointsTableScreen`.
4. **Backend Regression Test Fixes:**
   - [SeriesHubIntegrationTest.java](file:///d:/CrickBro/backend/src/test/java/com/crickbro/discovery/SeriesHubIntegrationTest.java): Attached the `TEST` match directly to the `V6` mixed-format competition/season because Phase 16 curated ingestion excludes `TEST` (`IPL`/`T20I`/`ODI` only), preserving mixed-format standings assertions.
   - [HistoricalIngestionHardeningTest.java](file:///d:/CrickBro/backend/src/test/java/com/crickbro/historical/HistoricalIngestionHardeningTest.java) & [HistoricalIngestionLifecycleTest.java](file:///d:/CrickBro/backend/src/test/java/com/crickbro/historical/HistoricalIngestionLifecycleTest.java): Updated obsolete `dataset_version_id == null` expectations on failed batches to assert Phase 16's `cricsheet-rej-*` audit row (`matches_count=0`, `reconciledMatchIds=[]`, `jobStatus=FAILED`, denominator invariants, zero canonical matches published).
   - [Phase16PostgresIntegrationTest.java](file:///d:/CrickBro/backend/src/test/java/com/crickbro/historical/Phase16PostgresIntegrationTest.java): Added idempotent `finally` cleanup dropping `crickbro_ml_ro` so `ProductionSecurityPreflightTest` no longer sees leaked role state across shared `EmbeddedPostgres` runs.

## Scope & Operational Guardrails

- **Synthetic/Mocked Verification Only:** All tests used synthetic fixtures or mocked HTTP servers; no real Cricsheet archive training, no model promotion, no live Supabase validation, and no deployment occurred.
- **Preserved Guardrails:** `crickbro.ml.enabled=false`, `CRICKBRO_TOURNAMENT_SIM_ENABLED=false`, `MatchEngine.java` unchanged, Flyway `V1`–`V10` unchanged (no `V11`), Phase 20 not started.
