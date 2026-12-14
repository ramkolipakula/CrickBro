# Phase 13 Verification — Complete (`13-01`..`13-04`, `Stage 3.3`)

**Date:** 2026-12-14  
**Plans Executed:** `13-01-PLAN.md`, `13-02-PLAN.md`, `13-03-PLAN.md`, `13-04-PLAN.md`  
**Baseline HEAD:** `badbd6cb449ee57eab0d69a0a2b6556f31caf870` (`Phase 12 Complete`)  
**Status:** **PASS** (`13-01`..`13-04` implemented & verified; `133/133` backend, `76/76` Flutter, web build, `flutter analyze`, and `git diff --check` all exit `0`)

---

## 1. Preserved Invariants

1. **`MatchEngine` (`backend/src/main/java/com/crickbro/domain/`):** Untouched (`0` changes).
2. **Flyway Migrations (`V1`–`V9`):** Untouched (`0` changes, `0` new migrations).
3. **ML Feature Toggle:** `crickbro.ml.enabled` remains `false`.

---

## 2. Audit Remediation Verified

- **`M-1` (`PartnershipAnalyticsService.java`):** Archive SQL CTE (`ordered_balls` -> `stand_tagged` -> `stands`) detects `RETIRED_HURT` pair transitions via `LAG(...)` without incrementing `wicket_num`, isolates `(match_id, innings_number, is_super_over, super_over_round)`, computes `averagePartnershipBalls` from `AVG(legal_balls)`, and returns `null` (not hardcoded `0.0`) when `totalStands == 0`.
- **`M-2` (`AdvancedAnalyticsIntegrationTest.java`):** Verifies authenticated private-match owner `200 OK`, authenticated non-owner `403 Forbidden`, anonymous `403 Forbidden`, and direct `crickbro_app` (`NOBYPASSRLS`) RLS isolation (`0` rows visible to non-owner).
- **`L-1` (`PhaseAnalyticsService.java`):** Eliminated the extra count query via `(SELECT COUNT(*) FROM bounded_matches) AS bounded_matches_count` in the main CTE and populated `battingVsBowling` when team scope is active.
- **`L-2` (`BallInsightService.java`):** Delegates `extractPartnerships(...)` to `PartnershipAnalyticsService.reconstructInningsPartnerships(...)`.
- **`13-02` Remediation (`VenueAnalyticsService.java` & `ModelCalibrationService.java`):**
  - **Equal-per-match calibration weighting:** Each distinct `match_id` with `k` eligible snapshots assigns weight `1/k` per snapshot so high-frequency matches cannot dominate Brier score, log loss, ECE, or calibration bins; raw snapshot-weighted metrics are reported separately.
  - **WIN-only `decidedMatches`:** `VenueAnalyticsService` counts only `outcome_type = 'WIN'` in `decidedMatches` and surfaces `completedNonDecidedMatches` (`TIE + DRAW`) separately so ties/draws never push a venue across the `5` or `15` thresholds.
  - **Excluded snapshot reporting:** `ModelCalibrationReport.exclusionBreakdown` reports `totalExamined`, `eligibleSnapshots`, `distinctMatches`, `excludedSnapshots`, and mutually exclusive exclusion counts (`missingProbability`, `invalidProbability`, `unsupportedOutcome`, `missingActualResult`).
  - **Missing prediction-time integrity:** `V1`–`V9` `matches` schema has no `result_finalized_at` / `completed_at` timestamp; `ModelCalibrationReport` explicitly sets `status = "NOT_VERIFIABLE"`, `predictionTimingVerified = false`, and `predictionTimingStatus = "NOT_VERIFIABLE"` when thresholds are met.

---

## 3. Verification Results

| Check | Command | Passed | Failed | Skipped | Exit Code |
|---|---|---:|---:|---:|---:|
| `13-01` Focused Tests | `cd backend; .\mvnw.cmd test "-Dtest=PhaseAndPartnershipUnitTest,AdvancedAnalyticsIntegrationTest"` | 6 | 0 | 0 | 0 |
| `13-02` Focused Tests | `cd backend; .\mvnw.cmd test "-Dtest=VenueAnalyticsIntegrationTest,ModelCalibrationIntegrationTest"` | 2 | 0 | 0 | 0 |
| Full Backend Verify | `cd backend; .\mvnw.cmd clean verify` | 133 | 0 | 0 | 0 |
| Flutter Analyze | `cd frontend; C:\src\flutter\bin\flutter.bat analyze --no-fatal-infos --no-fatal-warnings --no-pub` | - | 0 errors | - | 0 |
| Flutter `13-04` + Partnership Focused Tests | `cd frontend; C:\src\flutter\bin\flutter.bat test --no-pub test/calibration_dashboard_widget_test.dart test/phase_partnership_widget_test.dart` | 6 | 0 | 0 | 0 |
| Full Flutter Test Suite | `cd frontend; C:\src\flutter\bin\flutter.bat test --no-pub --coverage` | 76 | 0 | 0 | 0 |
| Flutter Web Build | `cd frontend; C:\src\flutter\bin\flutter.bat build web --no-pub` | - | - | - | 0 |
| Patch Hygiene | `git diff --check` | - | 0 | - | 0 |

---

## 4. Plan `13-04` Cross-Stack Exit Gate & Remaining Production Limitations

- **Calibration Dashboard (`ModelCalibrationScreen`, `/intelligence/calibration`):** Surfaces `NOT_VERIFIABLE` status and `predictionTimingNote` prominently, displays `EQUAL_PER_MATCH` weighting separately from snapshot-weighted Brier/log loss, renders `PredictionCoverageModel`, `ExclusionBreakdownModel`, calibration bins with denominators, and keeps the optional deterministic heuristic backtest strictly separate (`Include Deterministic Heuristic Backtest`).
- **Archive Partnership Pagination:** Added `"Next page"` interaction test in `phase_partnership_widget_test.dart` verifying `page=1` query dispatch and page-2 rendering.
- **Unresolved Production Limitations:**
  1. `V1`–`V9` `matches` schema has no authoritative result-finalization timestamp (`NOT_VERIFIABLE` persisted prediction timing).
  2. Live remote Supabase (`crickbro_app` `NOBYPASSRLS`, JWKS, pooling) was not executed in this offline run (verified locally via `EmbeddedPostgres`).
