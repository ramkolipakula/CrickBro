---
phase: 18-bowling-allocation-and-tactical-prediction
plan: 02
subsystem: python-ml-tactical-outcome-and-spring-integration
tags: [bowling-outcome, observational-tactical, fastapi, spring-boot, circuit-breaker, selection-bias, promotion-gate]
requires:
  - Phase 18-01 (bowling_features.py, train_bowling_imitation.py)
provides:
  - Causal over-outcome dataset builder build_over_outcome_dataset() for actually selected bowlers only (bowling_features.py)
  - Separate T20 and ODI observational tactical outcome pipelines (expected runs MAE/RMSE, wicket Brier/LogLoss/ECE), held-out residual intervals, and explicit promotion-gate evaluator (train_bowling_outcome.py)
  - Independent bowling_imitation_store and bowling_outcome_store + FastAPI /predict/bowling-allocation with candidate UNKNOWN-role, phase-support, and over-range INSUFFICIENT_DATA guards (schemas.py, app.py)
  - Spring Boot MlInferenceClient.predictBowlingAllocation() + backward-compatible TacticalIntelligenceReport.bowlingMlSummary preserving Stage 1 BowlingAllocationPredictor fallback and lastCompletedOverBowler eligibility
affects:
  - Phase 20 Model Registry, Drift Monitoring, Rollback & Grounded AI
tech-stack:
  added: []
  patterns:
    - Independent promotion & loading for historical decision imitation vs observational tactical outcome
    - Held-out residual q80 empirical uncertainty intervals (omitted/None when phase support is insufficient)
    - Per-candidate INSUFFICIENT_DATA for UNKNOWN roles without guessing from bowler names
key-files:
  created:
    - ml/src/crickbro_ml/train_bowling_outcome.py
    - ml/tests/test_bowling_outcome.py
    - backend/src/test/java/com/crickbro/intelligence/BowlingAllocationModelTest.java
  modified:
    - ml/src/crickbro_ml/bowling_features.py
    - ml/src/crickbro_ml/schemas.py
    - ml/src/crickbro_ml/app.py
    - ml/tests/test_inference_api.py
    - backend/src/main/java/com/crickbro/intelligence/MlInferenceClient.java
    - backend/src/main/java/com/crickbro/intelligence/IntelligenceModels.java
    - backend/src/main/java/com/crickbro/intelligence/MatchIntelligenceService.java
key-decisions:
  - "Refuse to guess PACE/SPIN for UNKNOWN-role candidates; return per-candidate INSUFFICIENT_DATA and overall INSUFFICIENT_DATA when no candidate is supported."
  - "Require explicit BowlingOutcomeApproval and passing evaluate_bowling_outcome_promotion_gates() (default promoted=False)."
  - "Preserved MatchEngine.java, Flyway V1-V10, crickbro.ml.enabled=false, and Stage 1 BowlingAllocationPredictor fallback."
duration: 1 session
completed: 2026-12-15
---

# Phase 18-02: Observational Tactical Outcome Prediction & Spring Boot Integration Summary

**Implemented causal over-outcome dataset extraction (`bowling-outcome-features-v1`), format-isolated `T20`/`ODI` expected-runs (`MAE`/`RMSE`) and wicket-probability (`Brier`/`Log Loss`/`ECE`) models with train-only phase baselines, held-out `q80` uncertainty intervals, explicit `evaluate_bowling_outcome_promotion_gates()`, candidate-support & phase-support `INSUFFICIENT_DATA` guards in `/predict/bowling-allocation`, and Spring Boot `MlInferenceClient` / `MatchIntelligenceService` integration with `lastCompletedOverBowler` + 5xx/timeout/circuit-breaker fallback.**

## Remaining Limitations

- All testing used synthetic fixtures only (`promoted=False` by default, `crickbro.ml.enabled=false`); real Cricsheet ingestion and real-data training remain outstanding.
- `BowlerQuotaState` in Spring Boot currently sends `"role": "UNKNOWN"` until player bowling-style metadata is wired, so `/predict/bowling-allocation` fails closed (`INSUFFICIENT_DATA`) for those tactical outcome candidates rather than guessing.
- **Low / Informational:** `q80` residual quantiles currently use `split.test` residuals (dedicated calibration split is a future refinement); `HistGradientBoosting` sigmoid calibration and candidate selection both use `split.validation`.
