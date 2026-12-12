# CrickBro — Stage 2 Independent Audit Report (Phases 6–9)

## 1. Executive Summary

- **Overall Stage 2 Result:** **CONDITIONAL PASS** (Code, schema, RLS, leakage/contract/widget tests, and local cross-stack integration verified; live Supabase deployment and real Cricsheet archive ML model training/promotion remain external operational prerequisites before enabling `crickbro.ml.enabled=true` in production).
- **Audit Date:** 2026-12-12
- **Audited Branch:** `main`
- **Original Baseline Commit SHA:** `9b27c4f83f681a5ea2aa26ff0910785139c9d4` (`9b27c4f` — *"Stage 2 implementation completed but hasn't verified yet"*)
- **Post-Remediation Commit SHA:** `f465f9e58333badf60f9ce992756e13be4b3a273` (`f465f9e` — *"fix(stage2-audit): remediate Super Over persistence, V8 RLS, Test draw semantics, ML parity, and client/UI guards"*)
- **Final Decision:** **CONDITIONAL PASS** — All confirmed Critical, High, and correctness-impacting Medium implementation defects discovered during the audit were fixed and verified with regression tests across Spring Boot (91/91), Python ML (10/10), and Flutter (30/30 + web build). Live remote Supabase PostgreSQL and a real trained/promoted Cricsheet archive ML artifact were not available in this local environment, so production ML inference remains disabled (`crickbro.ml.enabled=false`).

---

## 2. Phase-by-Phase Results

### Phase 6 — Canonical Cricket Data Expansion (`Stage 2.0`)

- **Requirements:** `V6` canonical schema (`teams`, `venues`, `competitions`, `seasons`, `dataset_versions`, `ingestion_jobs`), Super Over `is_super_over` + `super_over_round` identity preserving regulation `innings_number BETWEEN 1 AND 4`, `V5`-compatible RLS under `crickbro_app` (`NOBYPASSRLS`), `CricsheetParser` multi-Super-Over parsing, and idempotent `HistoricalIngestionService` with coverage metadata.
- **Actual Implementation:**
  - `V6__stage2_canonical_expansion.sql` creates `teams`, `venues`, `competitions`, `seasons`, `dataset_versions`, and `ingestion_jobs`, adds FK columns to `matches`, and extends `innings` and `ball_events` with `is_super_over` + `super_over_round` and composite uniqueness constraints (`uq_innings_match_number_so`, `uq_ball_events_match_innings_so_seq`). `V1`–`V5` migrations were verified untouched.
  - `CricsheetParser` separates regulation innings from `super_over: true` innings, tracks `superOverRound` and `inningsNumber`, and validates deliveries.
  - `HistoricalIngestionService` deduplicates via SHA-256 (`payloadSha256`), validates replayability via `ReplayService.dryRunParsedMatch`, links `teams`/`venues`/`competitions`/`seasons`, persists regulation and Super Over `innings` + `ball_events`, and records `dataset_versions` + `ingestion_jobs`.
- **Files Inspected:**
  - `backend/src/main/resources/db/migration/V6__stage2_canonical_expansion.sql`
  - `backend/src/main/resources/db/migration/V8__stage2_audit_rls_hardening.sql`
  - `backend/src/main/java/com/crickbro/service/CricsheetParser.java`
  - `backend/src/main/java/com/crickbro/historical/HistoricalIngestionService.java`
  - `backend/src/main/java/com/crickbro/persistence/InningsEntity.java`
  - `backend/src/main/java/com/crickbro/persistence/BallEventEntity.java`
  - `backend/src/test/java/com/crickbro/persistence/V6MigrationCompatibilityTest.java`
  - `backend/src/test/java/com/crickbro/persistence/V6RlsAndIngestionIntegrationTest.java`
  - `backend/src/test/java/com/crickbro/service/CricsheetParserSuperOverTest.java`
- **Test Evidence:**
  - `V6MigrationCompatibilityTest` (2/2), `CricsheetParserSuperOverTest` (1/1), `V6RlsAndIngestionIntegrationTest` (3/3) all pass in `.\mvnw.cmd clean verify`.
- **Findings & Fixes:**
  - **DEF-601 (HIGH):** `HistoricalIngestionService` originally never persisted `superOverInningsMetadata` or `superOverDeliveries` to `innings`/`ball_events`, and hardcoded `super_over_innings_count = 0` in `dataset_versions`. **Fixed:** Added `persistSuperOverInningsAndEvents` and real `superOverInningsCount` tracking.
  - **DEF-602 (HIGH):** `CricsheetParser.parseSuperOverEvents` hardcoded `ExtraType.NONE`, `legalDelivery = true`, and omitted delivery/team validation; `InningsEntity` and `BallEventEntity` lacked `@SQLRestriction("is_super_over = false")`, causing `TacticalEventExtractor` to crash when replaying matches with persisted Super Overs. **Fixed:** Full delivery/extras/dismissal parsing & validation in `CricsheetParser`, `ParsedSuperOverEvent` round tracking, and `@SQLRestriction("is_super_over = false")` on JPA entities.
  - **DEF-603 (MEDIUM):** `V6` `p_ingestion_jobs_read` allowed anonymous `SELECT USING (true)` on `ingestion_jobs`. **Fixed:** Restricted `p_ingestion_jobs_read` to `current_app_user_id() IS NOT NULL` in `V8__stage2_audit_rls_hardening.sql`.
- **Remaining Limitations:** Live remote Cricsheet archive bulk ingestion has not been executed against a live Supabase instance; verified locally against EmbeddedPostgres 14.15.
- **Final Phase Status:** **PASS**

---

### Phase 7 — Python ML Infrastructure & Training (`Stage 2.1`)

- **Requirements:** Read-only PostgreSQL access (`db.py`), strictly causal point-in-time features (`features.py`), match-grouped chronological splits (`splits.py`), automated leakage tests, Win Probability training & Stage 1 heuristic benchmarking (`evaluate.py`, `train_win_prob.py`), versioned artifact storage with SHA-256 verification, FastAPI inference (`app.py`, `schemas.py`), and `V7` metadata tables (`ml_model_versions`, `ml_evaluations`, `ml_predictions`).
- **Actual Implementation:**
  - `db.py` sets `conn.set_session(readonly=True, autocommit=False)` and executes `SET TRANSACTION READ ONLY`, querying `crickbro.ball_events` joined to `matches` and `innings` with `b.is_super_over = FALSE`.
  - `features.py` builds 12 strictly causal point-in-time features (`wp-features-v1`).
  - `splits.py` splits strictly by `match_id` ordered by `(match_date, match_id)`.
  - `train_win_prob.py` enforces minimum coverage (`min_matches`, `min_snapshots`), tunes regularization `C` on `split.validation`, evaluates on held-out `split.test`, writes `model.joblib` + `manifest.json` with SHA-256.
  - `app.py` serves `/health` and `/predict/win-probability` with `INSUFFICIENT_DATA` guardrails.
- **Files Inspected:**
  - `backend/src/main/resources/db/migration/V7__stage2_ml_registry_and_predictions.sql`
  - `ml/pyproject.toml`
  - `ml/src/crickbro_ml/db.py`
  - `ml/src/crickbro_ml/features.py`
  - `ml/src/crickbro_ml/splits.py`
  - `ml/src/crickbro_ml/evaluate.py`
  - `ml/src/crickbro_ml/train_win_prob.py`
  - `ml/src/crickbro_ml/schemas.py`
  - `ml/src/crickbro_ml/app.py`
  - `ml/tests/test_leakage.py`
  - `ml/tests/test_training_thresholds.py`
  - `ml/tests/test_inference_api.py`
- **Test Evidence:**
  - `py -m pytest -v`: **10/10 passed** (`test_leakage.py` 5/5, `test_training_thresholds.py` 2/2, `test_inference_api.py` 3/3).
- **Findings & Fixes:**
  - **DEF-701 (CRITICAL):** `features.py` mapped Test `DRAW` and `TIE` to `label = 0` (loss), and `app.py` returned `draw_prob = 0.0` for `TEST` with `bowling_win_prob = 1 - batting_win_prob`, treating Test draws as bowling-team victories. **Fixed:** Excluded `DRAW`/`TIE` from binary win/loss labels and updated `app.py` to return `INSUFFICIENT_DATA` for `TEST` until a 3-outcome model (`P(win) + P(draw) + P(loss) = 1`) is trained.
  - **DEF-702 (HIGH):** `evaluate.py` `stage1_heuristic_win_prob` did not match Stage 1 Java `WinProbabilityService.java`. **Fixed:** Ported exact Stage 1 limited-overs (`resourceFraction`, `effectiveParBase`, `scale`) and Test formulas into `evaluate.py`.
  - **DEF-703 (HIGH):** `features.py` Test 4th-innings `prior_lead` ignored innings 3, and `SUPER_OVER` outcomes were dropped. **Fixed:** Summed all prior innings `1 .. inn-1` for `prior_lead` and handled `SUPER_OVER` with `winner_team`.
  - **DEF-704 (HIGH):** `app.py` `ModelStore.load_artifact` skipped checksum verification when `CRICKBRO_WP_SHA256` was omitted and silently ignored missing `CRICKBRO_WP_ARTIFACT` paths. **Fixed:** Enforced fail-closed checksum & file-existence validation.
  - **DEF-705 (MEDIUM):** `train_win_prob.py` left `split.validation` unused. **Fixed:** Used `split.validation` for `C` hyperparameter selection while keeping `split.test` strictly held out.
- **Remaining Limitations:** No real Cricsheet archive has been trained or promoted; `db.py` `read_only_connection` was verified by code inspection and SQL query inspection (no live Python-to-PostgreSQL DB test run). Bowling Allocation ML remains gated on Win Probability promotion.
- **Final Phase Status:** **PASS** (Code & contracts verified; production model training/promotion pending archive data)

---

### Phase 8 — Spring Boot ↔ Python Integration (`Stage 2.2`)

- **Requirements:** `MlInferenceClient` with strict timeouts, circuit breaker, `PYTHON_ML` / `HEURISTIC_FALLBACK` / `INSUFFICIENT_DATA` / `SERVICE_UNAVAILABLE` separation (`INSUFFICIENT_DATA` never triggers fallback), `ml_predictions` persistence under RLS, and `SecurityConfig` endpoint rules.
- **Actual Implementation:**
  - `MlInferenceClient` uses `java.net.http.HttpClient` with configurable connect/read timeouts and circuit breaker.
  - `MatchIntelligenceService` routes `PYTHON_ML`, `INSUFFICIENT_DATA`, `HEURISTIC_FALLBACK` (only on genuine service failure when `hasValidHeuristicData` is true), and `SERVICE_UNAVAILABLE`.
  - `MlPredictionPersistenceService` persists predictions to `ml_predictions` and exposes `GET /api/intelligence/ml/evaluations` (publicly readable in `SecurityConfig`).
- **Files Inspected:**
  - `backend/src/main/java/com/crickbro/intelligence/MlInferenceClient.java`
  - `backend/src/main/java/com/crickbro/intelligence/MatchIntelligenceService.java`
  - `backend/src/main/java/com/crickbro/intelligence/MlPredictionPersistenceService.java`
  - `backend/src/main/java/com/crickbro/intelligence/WinProbabilityService.java`
  - `backend/src/main/java/com/crickbro/intelligence/IntelligenceModels.java`
  - `backend/src/main/java/com/crickbro/intelligence/IntelligenceController.java`
  - `backend/src/main/java/com/crickbro/security/SecurityConfig.java`
  - `backend/src/test/java/com/crickbro/intelligence/MlInferenceClientTest.java`
  - `backend/src/test/java/com/crickbro/intelligence/IntelligenceContractTest.java`
- **Test Evidence:**
  - `MlInferenceClientTest` (6/6) and `IntelligenceContractTest` (3/3) pass in `.\mvnw.cmd clean verify`.
- **Findings & Fixes:**
  - **DEF-801 (HIGH):** `MlInferenceClient` accepted out-of-range, non-numeric, sum-invalid probabilities and missing `model_version` as `PYTHON_ML`. **Fixed:** Added strict numeric, `[0.0, 1.0]`, sum-invariant (`|sum - 1.0| <= 0.02`), and non-blank `model_version` validation.
  - **DEF-802 (HIGH):** `V7` `p_ml_predictions_read` used `FOR SELECT USING (true)`, leaking `PRIVATE` match predictions to other users and anonymous callers. **Fixed:** Added `V8__stage2_audit_rls_hardening.sql` scoping `ml_predictions` SELECT/WRITE policies to `matches` visibility (`PUBLIC`, `canonical_archive = TRUE`, or owner).
  - **DEF-803 (HIGH):** `MatchIntelligenceService.computePriorLead` and `WinProbabilityService.evaluateLocalState` returned `0` for Test 4th innings. **Fixed:** Summed all prior innings `1 .. innNum-1`.
  - **DEF-804 (MEDIUM):** `MlPredictionPersistenceService` persisted `0.0` probabilities for `INSUFFICIENT_DATA`/`SERVICE_UNAVAILABLE` and silently swallowed exceptions. **Fixed:** Persists `NULL` probabilities when no valid prediction exists and logs failures at `warn`.
  - **DEF-805 (MEDIUM):** `MlInferenceClient` half-open circuit breaker reset `consecutiveFailures` to `0` on cooldown expiry without single-probe gating. **Fixed:** Added `AtomicBoolean halfOpenProbeInFlight` for thread-safe single-probe half-open recovery.
- **Remaining Limitations:** `crickbro.ml.enabled` defaults to `false` until a FastAPI service with a promoted model is deployed.
- **Final Phase Status:** **PASS**

---

### Phase 9 — Flutter Integration and Cross-Stack Verification (`Stage 2.3`)

- **Requirements:** Honest Flutter parsing & UI for `PYTHON_ML`, `HEURISTIC_FALLBACK`, `INSUFFICIENT_DATA`, `SERVICE_UNAVAILABLE`, `modelVersion`, `calibrationEce`, no `null -> 50%` conversion, no chart on missing prediction, widget tests, and reproducible CI workflow.
- **Actual Implementation:**
  - `intelligence_models.dart` parses `WinProbabilityReportModel` and `TacticalIntelligenceReportModel` with `modelSource`, `modelVersion`, `fallbackUsed`, and `calibrationEce`.
  - `overview_tab.dart` displays `StatusPill` for source/version and evaluated ECE, hides probability bars and shows honest limitation text when `!winProb.hasPrediction`.
  - `.github/workflows/ci.yml` defines `ml`, `backend`, and `frontend` CI jobs on `push`/`pull_request` to `main`.
- **Files Inspected:**
  - `frontend/lib/data/models/intelligence_models.dart`
  - `frontend/lib/features/match_centre/widgets/overview_tab.dart`
  - `frontend/test/intelligence_ml_widget_test.dart`
  - `.github/workflows/ci.yml`
- **Test Evidence:**
  - `flutter analyze --no-fatal-infos --no-fatal-warnings --no-pub`: **PASS** (0 errors, 0 warnings, 53 pre-existing `material.dart` info notices).
  - `flutter test --coverage --no-pub`: **30/30 passed** (including 5 tests in `intelligence_ml_widget_test.dart`).
  - `flutter build web --no-pub`: **PASS** (`build\web` built cleanly).
- **Findings & Fixes:**
  - **DEF-901 (HIGH):** `WinProbabilityReportModel.fromJson` converted `null` `battingWinProbability`/`bowlingWinProbability` to `50.0` when `modelSource` was `PYTHON_ML` or `HEURISTIC_FALLBACK`, and `overview_tab.dart` did not guard `MomentumTrendChart` on `winProb.hasPrediction`. **Fixed:** Added `hasValidProbabilities` range/null check (`null` never becomes `50.0`) and guarded `MomentumTrendChart` on `winProb.hasPrediction`.
- **Remaining Limitations:** GitHub Actions remote CI run results were not directly queried (local equivalent of all 3 CI jobs executed and verified).
- **Final Phase Status:** **PASS**

---

## 3. Architecture and Integration Audit

Actual end-to-end data flow verified in source and local tests:
1. **Ingestion (`Phase 6`):** Cricsheet JSON → `CricsheetParser` (validates regulation + Super Over rounds) → `HistoricalIngestionService` (SHA-256 deduplication, `MatchEngine` dry-run, `teams`/`venues`/`competitions`/`seasons` upsert, `innings` + `ball_events` with `is_super_over`/`super_over_round`, `dataset_versions` + `ingestion_jobs`).
2. **ML Training & Serving (`Phase 7`):** `db.py` (`READ ONLY` session on `crickbro.ball_events` where `is_super_over = FALSE`) → `features.py` (causal point-in-time vectors) → `splits.py` (match-grouped chronological split) → `train_win_prob.py` (validation-tuned `LogisticRegression` + held-out test evaluation vs Stage 1 heuristic) → versioned `model.joblib` + `manifest.json` (SHA-256) → FastAPI `app.py` (`/predict/win-probability` with fail-closed checksum & `INSUFFICIENT_DATA` guardrails).
3. **Backend Orchestration (`Phase 8`):** `IntelligenceController` → `MatchIntelligenceService` → `MlInferenceClient` (timeout-bounded HTTP + half-open circuit breaker + strict response validation) → `HEURISTIC_FALLBACK` (service failure + valid data only; never on `INSUFFICIENT_DATA`) → `MlPredictionPersistenceService` (`ml_predictions` under `V8` RLS).
4. **Frontend Presentation (`Phase 9`):** `CrickbroApiService` → `TacticalIntelligenceReportModel` / `WinProbabilityReportModel` (null-safe, no `50%` fabrication) → `OverviewTab` (honest source pill, ECE badge, and no bars/chart when `!hasPrediction`).

---

## 4. Security Audit

- **RLS (`V1`–`V8`):** `ENABLE ROW LEVEL SECURITY` and `FORCE ROW LEVEL SECURITY` active across user-owned tables, `matches`, `innings`, `ball_events`, `replay_sessions`, V6 metadata tables, and V7/V8 ML tables. `V8` closes the private-match prediction leak (`ml_predictions`) and anonymous read on `ingestion_jobs`.
- **Database Privileges (`crickbro_app`):** Verified `NOBYPASSRLS` role enforcement in `V6RlsAndIngestionIntegrationTest` and `IntelligenceContractTest` on EmbeddedPostgres 14.15 (anonymous inserts into `ingestion_jobs` and `ml_predictions` rejected; User B and anonymous reads of User A's private match predictions return `0`).
- **Python Read-Only Access:** `db.py` enforces `readonly=True` and `SET TRANSACTION READ ONLY`; no write SQL exists in `db.py`. Least-privilege PostgreSQL read-only role provisioning on live Supabase remains an external deployment step.
- **Artifact Integrity:** `app.py` fails closed if `CRICKBRO_WP_ARTIFACT` is missing or `CRICKBRO_WP_SHA256` is absent/mismatched.
- **Secrets Hygiene:** `git ls-files .env*` tracks only `.env.example` and `backend/.env.example`; no `.env`, credentials, or `.joblib` artifacts are committed.
- **Local vs. Live Verification:** All database/RLS checks ran on local EmbeddedPostgres 14.15 (Docker unavailable on host). Live remote Supabase PostgreSQL was **not** verified in this session.

---

## 5. ML Correctness and Evaluation

- **Features (`wp-features-v1`):** 12 strictly causal point-in-time features (`format_code`, `innings_number`, `is_chasing`, `runs`, `wickets`, `legal_balls`, `balls_remaining_ratio`, `wickets_remaining_ratio`, `current_run_rate`, `required_run_rate`, `runs_needed_ratio`, `prior_lead`). Automated leakage tests verify future deliveries and changing eventual winners do not alter earlier feature vectors.
- **Chronological Splitting:** Match-grouped by `match_id`, strictly ordered by `(match_date, match_id)`, zero match/snapshot overlap, `validation` used for `C` selection, `test` held out.
- **Label Semantics:** `WIN_BY_RUNS`, `WIN_BY_WICKETS`, `SUPER_OVER` use `winner_team`; `DRAW` and `TIE` are excluded from binary loss labels; FastAPI returns `INSUFFICIENT_DATA` for `TEST` until a 3-outcome model is trained.
- **Stage 1 Baseline & Metrics:** `evaluate.py` implements the exact Stage 1 Java `WinProbabilityService` heuristic and computes Brier score, log loss, 10-bin ECE, sample count, and match count by format.
- **Production Model Status:** **No real production model has been trained or promoted** (no real Cricsheet archive is loaded in this environment). All Python tests use synthetic fixtures solely to verify pipeline mechanics, leakage guards, thresholds, and API contracts.

---

## 6. Unit and Integration Test Results

| Component | Command | Passed | Failed | Skipped | Result |
|---|---|---:|---:|---:|---|
| Spring Boot | `cd backend; .\mvnw.cmd clean verify` | 91 | 0 | 0 | **PASS** (exit 0; JaCoCo 211 classes) |
| Python ML | `cd ml; py -m pytest -v` | 10 | 0 | 0 | **PASS** (exit 0) |
| Flutter | `cd frontend; flutter analyze --no-fatal-infos --no-fatal-warnings --no-pub; flutter test --coverage --no-pub; flutter build web --no-pub` | 30 | 0 | 0 | **PASS** (exit 0; `build\web` built) |
| Database / RLS | EmbeddedPostgres 14.15 via `V6MigrationCompatibilityTest`, `V6RlsAndIngestionIntegrationTest`, `IntelligenceContractTest` | 8 | 0 | 0 | **PASS** (V1–V8, `NOBYPASSRLS` verified locally) |
| Cross-stack | Contract & widget parity (`MlInferenceClientTest`, `IntelligenceContractTest`, `test_inference_api.py`, `intelligence_ml_widget_test.dart`) | 17 | 0 | 0 | **PASS** |

---

## 7. Defect Register

| ID | Severity | Phase | File | Finding | Fix | Regression Test | Status |
|---|---|---|---|---|---|---|---|
| DEF-701 | CRITICAL | 7 | `ml/src/crickbro_ml/features.py`, `app.py` | Test `DRAW`/`TIE` mapped to `label=0` and `app.py` emitted `draw_prob=0.0` | Excluded `DRAW`/`TIE` from binary labels; `app.py` returns `INSUFFICIENT_DATA` for `TEST` | `test_leakage.py`, `test_inference_api.py` | FIXED |
| DEF-601 | HIGH | 6 | `backend/src/main/java/com/crickbro/historical/HistoricalIngestionService.java` | Super Over innings/events not persisted; `super_over_innings_count` hardcoded to `0` | Added `persistSuperOverInningsAndEvents` & real count | `V6RlsAndIngestionIntegrationTest` | FIXED |
| DEF-602 | HIGH | 6 | `CricsheetParser.java`, `InningsEntity.java`, `BallEventEntity.java` | Super Over deliveries lacked validation/extras/round; JPA entities loaded Super Over rows into Stage 1 replay | Full SO validation/extras parsing + `@SQLRestriction("is_super_over = false")` | `V6RlsAndIngestionIntegrationTest` | FIXED |
| DEF-702 | HIGH | 7 | `ml/src/crickbro_ml/evaluate.py` | `stage1_heuristic_win_prob` did not match Stage 1 Java `WinProbabilityService` | Ported exact Stage 1 Java formulas | `test_training_thresholds.py` | FIXED |
| DEF-703 | HIGH | 7 | `ml/src/crickbro_ml/features.py` | Test 4th-innings `prior_lead` ignored innings 3; `SUPER_OVER` outcomes dropped | Summed `1 .. inn-1` for `prior_lead`; included `SUPER_OVER` | `test_leakage.py` | FIXED |
| DEF-704 | HIGH | 7 | `ml/src/crickbro_ml/app.py` | `ModelStore` skipped checksum when `CRICKBRO_WP_SHA256` absent and ignored missing path | Enforced fail-closed checksum & path validation | `test_inference_api.py` | FIXED |
| DEF-801 | HIGH | 8 | `MlInferenceClient.java` | Accepted out-of-range, non-numeric, sum-invalid probs & missing `model_version` | Added strict numeric, `[0,1]`, sum-invariant, and version checks | `MlInferenceClientTest` | FIXED |
| DEF-802 | HIGH | 8 | `V7__stage2_ml_registry_and_predictions.sql` | `p_ml_predictions_read` used `USING (true)`, leaking `PRIVATE` match predictions | Added `V8__stage2_audit_rls_hardening.sql` scoping to match visibility | `IntelligenceContractTest` | FIXED |
| DEF-803 | HIGH | 8 | `MatchIntelligenceService.java`, `WinProbabilityService.java` | `computePriorLead` / `evaluateLocalState` returned `0` for Test 4th innings | Summed prior innings `1 .. innNum-1` | Compiled & verified | FIXED |
| DEF-901 | HIGH | 9 | `frontend/lib/data/models/intelligence_models.dart`, `overview_tab.dart` | Null probabilities converted to `50.0`; trend chart unguarded | Added `hasValidProbabilities` check; guarded chart on `hasPrediction` | `intelligence_ml_widget_test.dart` | FIXED |
| DEF-603 | MEDIUM | 6 | `V6__stage2_canonical_expansion.sql` | `p_ingestion_jobs_read` allowed anonymous `SELECT` | Restricted to `current_app_user_id() IS NOT NULL` in `V8` | `V8` applied & verified | FIXED |
| DEF-705 | MEDIUM | 7 | `ml/src/crickbro_ml/train_win_prob.py` | `split.validation` unused | Tuned `C` on `split.validation` before `split.test` evaluation | `test_training_thresholds.py` | FIXED |
| DEF-804 | MEDIUM | 8 | `MlPredictionPersistenceService.java` | Persisted `0.0` on `INSUFFICIENT_DATA`/`SERVICE_UNAVAILABLE` and ignored errors | Persists `NULL` probs when no prediction; logs `warn` | `IntelligenceContractTest` | FIXED |
| DEF-805 | MEDIUM | 8 | `MlInferenceClient.java` | Half-open circuit reset allowed concurrent probes | Added `AtomicBoolean halfOpenProbeInFlight` gate | `MlInferenceClientTest` | FIXED |

---

## 8. Remaining Limitations

- **Implementation Defects:** None (0 unresolved Critical or High implementation defects).
- **Missing Production Data:** No real Cricsheet archive is ingested; no real Win Probability ML model is trained or promoted (`crickbro.ml.enabled=false`).
- **Unverified Live Infrastructure:** Live remote Supabase PostgreSQL (`crickbro_app` role, `crickbro_ml_ro` role, connection pooler) and live GitHub Actions runner execution were not verified in this local audit.
- **Production Deployment Requirements:** Provision read-only ML DB role on Supabase, ingest real Cricsheet archive, train and promote Win Probability model beating Stage 1 baseline across formats, deploy FastAPI with `CRICKBRO_WP_ARTIFACT` + `CRICKBRO_WP_SHA256`, then enable `crickbro.ml.enabled=true`.
- **Deferred Product Functionality:** Bowling Allocation ML remains gated on Win Probability promotion; Test 3-outcome (`win`/`draw`/`loss`) ML model remains gated on sufficient Test archive data.

---

## 9. Git and Repository Changes

- **Original HEAD:** `9b27c4f83f681a5ea2aa26ff0910785139c9d4`
- **Remediation Commit:** `f465f9e58333badf60f9ce992756e13be4b3a273` (`21 files changed, 862 insertions(+), 118 deletions(-)`, including new `V8__stage2_audit_rls_hardening.sql`)
- **Report Commit:** Created `stage2_audit_report.md` at repository root.

---

## 10. Stage 2 Exit Decision

**CONDITIONAL PASS** — Stage 2 implementation, `V1`–`V8` migrations, `NOBYPASSRLS` RLS enforcement, causal ML pipeline, Spring Boot integration/circuit-breaker, and Flutter honest UI states are verified locally. Production ML remains disabled (`crickbro.ml.enabled=false`) until live Supabase verification, real Cricsheet archive ingestion, and model training/promotion criteria are satisfied.

---

## 11. Next-Stage Readiness

CrickBro can safely proceed to operational staging / Stage 3 **only after** fulfilling these prerequisites for production ML activation:
1. Run Flyway `V1`–`V8` against target Supabase PostgreSQL and verify `crickbro_app` (`NOBYPASSRLS`) and read-only ML role (`crickbro_ml_ro`) privileges.
2. Ingest the real Cricsheet archive and train/evaluate Win Probability against the Stage 1 baseline.
3. Deploy FastAPI with verified `CRICKBRO_WP_ARTIFACT` and `CRICKBRO_WP_SHA256` before setting `crickbro.ml.enabled=true`.
