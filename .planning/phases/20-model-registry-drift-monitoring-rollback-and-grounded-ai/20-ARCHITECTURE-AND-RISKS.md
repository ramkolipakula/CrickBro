# Phase 20 Architecture & Risk Register: Model Registry, Drift Monitoring, Rollback & Grounded AI

**Phase:** 20 (`Stage 4.4`)
**Status:** Planned & Audited — Awaiting Execution Authorization (No implementation started)
**Dependencies:** Phases 17, 18, and 19 (`17-VERIFICATION.md`, `18-VERIFICATION.md`, `19-VERIFICATION.md`)
**Mandatory Guardrails:**
- `crickbro.ml.enabled=false` and `CRICKBRO_TOURNAMENT_SIM_ENABLED=false` remain off by default.
- Stage 1 (`MatchEngine.java`, deterministic averages, `SeriesStandingsCalculator`) remains authoritative.
- Flyway `V1`–`V10` remain strictly immutable; **no `V11` migration**.
- Zero real-data Cricsheet training or production model promotion in Phase 20 development/testing; all verification uses synthetic/temp artifacts.
- No live Supabase operations or deployment.

---

## 1. Current Implementation Baseline & Gaps Identified

Code inspection across `ml/src/crickbro_ml/`, `backend/src/main/java/com/crickbro/`, and `frontend/lib/` established the following concrete gaps against Stage 4.4 requirements:

1. **Single-Slot Python Artifact Stores (`ml/src/crickbro_ml/app.py`):**
   - `ModelStore`, `BowlingImitationStore`, `BowlingOutcomeStore`, and `PlayerForecastStore` each hold only a single loaded bundle loaded once at import time from env vars (`CRICKBRO_WP_ARTIFACT`, `CRICKBRO_BI_ARTIFACT`, `CRICKBRO_BO_ARTIFACT`, `CRICKBRO_PF_ARTIFACT`).
   - Requests for any other `format`, `task`, or `horizon` fail with `INSUFFICIENT_DATA` or `NO_PROMOTED_MODEL`, blocking concurrent `T20` + `ODI` (or multi-task/horizon `PlayerForecast`) serving and dynamic reload/rollback.
2. **Manifest Schema & Checksum Inconsistency Across Trainers:**
   - `train_win_prob.py`, `train_bowling_imitation.py`, and `train_bowling_outcome.py` emit `manifest.json` + `model.joblib` with `sha256_checksum` and `artifact_checksums`.
   - `train_player_forecast.py` emits `player_forecast_manifest.json` + `player_forecast_model.joblib` with `artifact_sha256` (no `artifact_checksums` map) and extra keys `task`, `horizon`, `gates_passed`.
3. **No Drift Monitoring (`PSI`) or Paired Rolling Outcome Tracking:**
   - Neither `ml/` nor `backend/` currently computes Population Stability Index (`PSI`), reference bin distributions, or investigation alerts paired with rolling settled-match metrics.
4. **Static Startup Loading, Incomplete Health Signals, Hardcoded Header Version, & Zero `< 5s` Rollback Path:**
   - `MlHealthIndicator` checks only HTTP `200` on FastAPI `/health` without inspecting slot readiness or integrity errors.
   - `IntelligenceController` hardcodes `"tournament-sim-v1"` on lines 186 and 206 instead of propagating true version metadata or `"none"`.
   - No atomic registry pointer file, multi-instance refresh hook, cache invalidation mechanism, `< 5s` rollback acceptance benchmark, or rollback failure recovery exists.
5. **Grounded AI Limited to Stage 3 Entities (`AiCompanionService.java`):**
   - `AiCompanionService` routes match telemetry, matchups, player/team career stats, venue analytics, and archive match search, but does not integrate Phase 17 (Win Probability ML metadata), Phase 18 (Bowling Allocation imitation/outcome), or Phase 19 (Player Forecast & Tournament Intelligence), nor does `AiCitationDto` expose `modelSource`, `modelVersion`, or `confidence` provenance.

---

## 2. Work Package Architecture (`20-A` through `20-D`)

### 2.1 `20-A`: Unified Multi-Slot Model Registry & Artifact Integrity (`registry.py`)

- **Slot Addressing Key:** Every artifact is addressed by canonical tuple:
  `ModelSlotKey(model_family, format, task, horizon)`
  where:
  - `win_probability`: `(win_probability, T20|ODI|TEST, WIN_PROBABILITY, MATCH)` (`TEST` remains `HEURISTIC_ONLY` by default unless independently verified & promoted).
  - `bowling_imitation`: `(bowling_imitation, T20|ODI, IMITATION, NEXT_OVER)`
  - `bowling_outcome`: `(bowling_outcome, T20|ODI, OUTCOME, NEXT_OVER)`
  - `player_forecast`: `(player_forecast, T20|ODI|TEST, BATTING|BOWLING, NEXT_1_MATCH|ROLLING_5_MATCH)` (12 strictly isolated slots).
- **Backward-Compatible Verifier Adapter:**
  - Normalizes verification across `verify_artifact_bundle`, `verify_bowling_imitation_bundle`, `verify_bowling_outcome_bundle`, and `verify_player_forecast_bundle`.
  - Requires explicit expected SHA-256 (`require_checksum=True`), validates `sha256_checksum` / `artifact_sha256` and all listed `artifact_checksums` files, enforces path-traversal confinement within `artifact_root`, verifies `feature_schema_version` compatibility, enforces `promoted is True` (and `gates_passed is True` for `player_forecast`), and preserves existing directory immutability (`FileExistsError` on duplicate overwrite).
  - Legacy single-artifact startup env vars (`CRICKBRO_WP_ARTIFACT`, etc.) populate their corresponding matching `ModelSlotKey` cleanly for 100% backward compatibility.
- **Registry Pointer Document (`registry.json`):**
  - Immutable append-only version history per slot (`versions[]` with `version`, `artifact_dir`, `sha256`, `feature_schema_version`, `promoted`, `registered_at`, `rollback_eligible`), plus `active_version`, `previous_version`, and monotonically increasing `generation` integer.
  - Written strictly via temp-file + `os.fsync` + atomic `os.replace`. No schema changes (`V1`–`V10` untouched; existing `V7` `ml_model_versions` remains read-only compatible).

### 2.2 `20-B`: Drift Monitoring & Investigation Contract (`drift.py`)

- **Reference Baseline Snapshot:**
  - Saved per `(model_family, format, task, horizon)` evaluation report as numeric decile/quantile bin edges (`len >= 2`) and reference bin proportions (`sum == 1.0`). Zero PII or raw archive dumps.
- **Monitored Feature & Prediction Distributions:**
  - `win_probability`: `runs`, `wickets`, `legal_balls`, predicted `batting_win_prob`.
  - `bowling_imitation` / `bowling_outcome`: `over_number`, `runs_prior`, `wickets_prior`, predicted top-role probability / `expected_runs`.
  - `player_forecast`: `career_mean`, `last5_mean`, `prior_balls_mean`, `point_estimate`.
- **PSI Formula & Minimum Sample Guardrail:**
  - $\text{PSI} = \sum_{j=1}^{K} (\max(q_j, \epsilon) - \max(p_j, \epsilon)) \cdot \ln\left(\frac{\max(q_j, \epsilon)}{\max(p_j, \epsilon)}\right)$ with smoothing $\epsilon = 10^{-6}$, where $p_j$ is reference proportion and $q_j$ is current window proportion.
  - **Minimum Sample Gate:** Requires `sample_count >= 100` observations before computing PSI; fewer observations return `status="INSUFFICIENT_DATA"` (`investigation_required=False`).
- **Thresholds & Non-Destructive Action Policy:**
  - `max_psi < 0.10`: `status="STABLE"` (`investigation_required=False`).
  - `0.10 <= max_psi <= 0.20`: `status="MODERATE_SHIFT"` (`investigation_required=False`; logged warning for operator visibility).
  - `max_psi > 0.20`: `status="INVESTIGATION_REQUIRED"` (`investigation_required=True`). **Never triggers automatic model demotion, serving failure, or unapproved retraining.**
- **Paired Settled-Match Performance Check:**
  - Drift report pairs PSI diagnostics with rolling settled-match metrics when outcomes are available: Brier Score, Log Loss, and 10-bin ECE (`win_probability`), Top-1/MAE (`bowling`), or MAE and 80% interval empirical coverage (`player_forecast`).
  - Explicitly preserves `ModelCalibrationService`'s `V1`–`V10` `NOT_VERIFIABLE` persisted prediction-timing note where `matches.completed_at` is absent.

### 2.3 `20-C`: Model Health, Cache Invalidation, `< 5s` Rollback & Failure Recovery

- **Enriched Health Endpoints:**
  - Python `GET /health` returns `status` (`"ok"` or `"degraded"`), `ml_enabled`, `tournament_sim_enabled`, `registry_generation`, `integrity_status` (`"OK"` or `"FAILED"`), per-slot readiness map `slots` (keeping existing flat legacy keys `model_loaded`, `model_version`, `promoted`, `bowling_imitation_*`, `bowling_outcome_*`, `player_forecast_*` intact for backward compatibility), never exposing filesystem paths or auth tokens.
  - Spring Boot `MlHealthIndicator` keeps `UP (mlEnabled=false, mode=HEURISTIC_ONLY)` when disabled; when enabled, probes Python `/health`, checks `integrity_status` and `registry_generation`, and reports safe summary details compatible with `management.endpoint.health.show-details: never`.
- **Cache Invalidation & Multi-Instance Refresh:**
  - Python FastAPI `ModelRegistry` protects active slot bundles under a thread-safe swap (`threading.RLock`) with immutable snapshot reads per request so concurrent requests never observe partial state.
  - **Dual Refresh Mechanism:**
    1. Bounded registry pointer check (`CRICKBRO_REGISTRY_POLL_INTERVAL_SECONDS`, default `1.0s`, checking file `mtime_ns` + `generation`) enables multi-instance FastAPI replicas sharing a registry pointer to converge automatically.
    2. Authenticated operator endpoints `POST /registry/refresh` and `POST /registry/rollback` (constant-time `hmac.compare_digest` Bearer check against `CRICKBRO_REGISTRY_ADMIN_TOKEN`; `401`/`403` otherwise) allow immediate synchronous invalidation.
  - **Spring Boot Version Tracking & Header Accuracy:**
    - Any backend metadata/evaluation cache clears automatically via `ModelRegistrySyncService.evictCaches()` on rollback/refresh OR when observed upstream `/health` `registry_generation` / `X-Model-Version` changes.
    - `IntelligenceController` removes hardcoded `"tournament-sim-v1"` and emits actual propagated `X-Model-Source` and `X-Model-Version` (or `"none"`).
- **`< 5s` Rollback Acceptance Target:**
  - **Measured metric:** Wall-clock duration `elapsed_ms = (t_converged - t_invoked)` from initiating rollback on a target slot until all configured serving instances return the rolled-back version (or deterministic Stage 1 fallback if target is `NONE`) on both `/health` and live `/predict/*` responses (`X-Model-Version`).
  - **Target:** `< 5000 ms` verified deterministically in multi-instance integration tests (`ModelRollbackIntegrationTest`, `test_registry_and_rollback.py`).
  - **Audit preservation:** Historical versions remain append-only in `registry.json` and `ml_model_versions`; rollback only shifts the active pointer.
- **Rollback Failure Handling & Recovery Matrix:**

| Failure Mode During Rollback / Refresh | Required Fail-Closed Behavior | Recovery Path |
|---|---|---|
| Target rollback artifact directory missing | Abort pointer swap (`422` / `ROLLBACK_FAILED`); retain valid current slot OR fall back to Stage 1 deterministic if current slot unhealthy | Restore missing signed directory or switch to `NONE` (Stage 1) |
| Target SHA-256 checksum mismatch / tampered manifest | Reject artifact (`ROLLBACK_FAILED`); never load unverified pickle/joblib; set slot `integrity_status="FAILED"` | Re-verify clean artifact or demote active pointer to `NONE` |
| Target `promoted=False` or incompatible `feature_schema_version` | Reject target (`ROLLBACK_FAILED`); never promote/serve unapproved model | Select approved `promoted=True` historical version or `NONE` |
| Corrupt `registry.json` or atomic swap I/O error | Keep last known good in-memory snapshot if intact, else fail closed clearing slot -> `NO_PROMOTED_MODEL` / `HEURISTIC_FALLBACK` / `STAGE1_DETERMINISTIC_FALLBACK` | Atomic restore of `registry.json` or `CRICKBRO_ML_ENABLED=false` kill-switch |
| Unauthorized caller attempts rollback/refresh | Reject with `401` / `403`; zero state mutation; log sanitized security event with `correlationId` | Authenticate with valid operator/admin credentials |

### 2.4 `20-D`: Grounded AI Expansion (`AiCompanionService.java` & `AiCitationDto.java`)

- **New Grounded Routes (Strict Deterministic Engine Authority):**
  1. **Player Forecast Intent** (e.g., `"forecast Virat Kohli T20 batting next 1 match"`, `"projection for Bumrah bowling"`): delegates strictly to `PlayerForecastService`.
     - If `crickbro.ml.enabled=false`: returns `STAGE1_DETERMINISTIC_FALLBACK` (historical average) labeled transparently (`modelSource="STAGE1_DETERMINISTIC_FALLBACK"`, `modelVersion=null`) with non-ML caveat — **never** presented as an ML forecast.
     - If ineligible (`< 10` innings or `< 60` balls) or `NO_PROMOTED_MODEL`: returns `MODE_INSUFFICIENT_DATA`.
     - If `ML_MODEL` active: surfaces `pointEstimate`, `[intervalLow, intervalHigh]`, `modelVersion`, and non-causal projection disclaimer.
  2. **Tournament Intelligence Intent** (e.g., `"standings for <series>"`, `"qualification chances for <series>"`): delegates strictly to `TournamentIntelligenceService`.
     - Completed-match standings always cite `STAGE1_DETERMINISTIC_STANDINGS`.
     - Qualification projections without enabled ML + competition rules + remaining fixtures must explicitly report `UNAVAILABLE` or `INSUFFICIENT_DATA` — **never** synthesized as percentages.
  3. **Tactical & Bowling Allocation ML Summary** (within an attached match context user has access to): enriches `MODE_GROUNDED_ENGINE` response with Phase 17 `WinProbabilityReport` (`modelSource`, `modelVersion`, `fallbackUsed`, `calibrationEce`) and Phase 18 `BowlingMlSummary` (including mandatory historical imitation & selection-bias disclaimers when present, or `INSUFFICIENT_DATA` caveats).
- **Additive Backward-Compatible `AiCitationDto` Provenance:**
  - Keep canonical 5-arg constructor `(dataSource, entityType, entityName, sampleSize, coverageNote)` intact so all Phase 14 callers/tests compile without breakage.
  - Add optional nullable provenance fields: `modelSource`, `modelVersion`, `confidenceNote` (covering ECE / 80% interval / bootstrap status), serialized cleanly in JSON without altering `V1`–`V10` (`ai_messages` table stays untouched; no `V11`).
- **Unsupported Claims & Insufficient-Data Fail-Closed Policy:**
  - Causal claims (`"guarantee"`, `"why did X cause"`, `"100% certain"`), speculative off-archive predictions (betting odds, unverified team selections/injuries), and prompt injections route to `MODE_UNSUPPORTED_QUESTION`.
  - Cross-user private match IDs re-throw `AccessDeniedException` (no private match leakage).

---

## 3. Verification & Acceptance Strategy

1. **Python ML (`ml/tests/`):**
   - `test_model_registry_integrity.py`: multi-slot isolation (`T20` vs `ODI` vs `TEST`, `BATTING` vs `BOWLING`, `NEXT_1_MATCH` vs `ROLLING_5_MATCH`), unified SHA-256 verification across all 4 model families, tamper detection, path-traversal prevention, legacy env-var backward compatibility.
   - `test_drift_monitoring.py`: PSI computation accuracy, `N < 100` `INSUFFICIENT_DATA` gate, `0.10`/`0.20` threshold classification (`PSI > 0.20` triggers `INVESTIGATION_REQUIRED` without auto-failure), zero-bin smoothing, paired settled-match metrics.
   - `test_registry_and_rollback.py`: dual-instance convergence timed `< 5000 ms`, `401`/`403` auth enforcement, atomic pointer preservation, corrupt-manifest/missing-artifact/checksum-mismatch rollback failure & recovery tests.
2. **Spring Boot (`backend/src/test/java/com/crickbro/`):**
   - `MlHealthIndicatorTest` / `ModelRollbackIntegrationTest` / `RollbackFailureTest`: health status accuracy (`ml.enabled=false` vs `true`), cache invalidation on version change, `< 5s` rollback verification, corrupt/unreachable artifact -> heuristic fallback, true `X-Model-Source`/`X-Model-Version` headers, `401`/`403` admin endpoint security, `X-Correlation-Id` observability.
   - `AiGroundingMlTest`: grounded Phase 17–19 citations (`modelSource`, `modelVersion`, `sampleSize`, `confidenceNote`), `STAGE1_DETERMINISTIC_FALLBACK` & `STAGE1_DETERMINISTIC_STANDINGS` honesty when `ml.enabled=false`, `INSUFFICIENT_DATA` / `UNAVAILABLE` / `UNSUPPORTED_QUESTION` fail-closed behavior, RLS private match non-leakage, backward compatibility of existing Phase 14 chat tests.
3. **Flutter (`frontend/test/`):**
   - Additive display of PSI drift investigation banner, active slot version metadata (if surfaced on `ModelCalibrationScreen`), and `AiCitationDto` provenance pills in `ai_chat` without breaking existing widget tests (`101/101` baseline).
4. **Immutable Invariants Check:**
   - `crickbro.ml.enabled=false`, `CRICKBRO_TOURNAMENT_SIM_ENABLED=false`, `MatchEngine.java` unchanged (`0` diff), Flyway `V1`–`V10` unchanged (`0` diff, no `V11`).
