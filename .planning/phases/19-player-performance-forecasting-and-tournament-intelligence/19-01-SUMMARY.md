---
phase: 19-player-performance-forecasting-and-tournament-intelligence
plan: 01
subsystem: python-ml-player-forecasting-and-tournament-sim
tags: [player-forecasting, leakage-prevention, split-purging, two-way-bootstrap, tournament-sim, dls-nrr, feature-flag]
requires:
  - Phase 16 (9389ae1) positive RECONCILED dataset eligibility conventions
provides:
  - Independent format/task eligibility gate (>= 10 innings AND >= 60 balls) and point-in-time player feature extraction with ROLLING_5_MATCH boundary purging (player_features.py)
  - Format/task/horizon-specific Ridge forecasting, validation-only 80% interval calibration, two-way match/player bootstrap with deterministic zero-weight redraw, promotion gates, and SHA-256 artifact verification (train_player_forecast.py)
  - Feature-flagged and Bearer-authorized Monte Carlo tournament qualification & NRR simulator with explicit DLS/NRR fail-closed subset (tournament_sim.py, app.py, schemas.py)
affects:
  - Phase 19-02 Spring Boot integration, Stage 1 deterministic fallbacks, and Flutter presentation (pending, untouched)
tech-stack:
  added: []
  patterns:
    - Independent BATTING and BOWLING prediction tasks (no fabricated static role labels; zero cross-task qualification)
    - Chronological split purging at t_train_end and t_val_end so 5-match target windows never cross split boundaries
    - Two-way match/player dependency-aware bootstrap preserving paired ML/baseline observations and deterministically redrawing zero-weight resamples
    - Fail-closed SHA-256 verification on publication and loading with promoted=False by default
    - Independent tournament simulation feature flag (CRICKBRO_TOURNAMENT_SIM_ENABLED=false) and Bearer authorization (CRICKBRO_TOURNAMENT_SIM_AUTH_TOKEN)
key-files:
  created:
    - ml/src/crickbro_ml/player_features.py
    - ml/src/crickbro_ml/train_player_forecast.py
    - ml/src/crickbro_ml/tournament_sim.py
    - ml/tests/test_player_eligibility_and_leakage.py
    - ml/tests/test_player_forecast_training.py
    - ml/tests/test_tournament_sim.py
  modified:
    - ml/src/crickbro_ml/app.py
    - ml/src/crickbro_ml/schemas.py
    - .planning/ROADMAP.md
    - .planning/STATE.md
key-decisions:
  - "Treated BATTING and BOWLING strictly as independent prediction tasks rather than fabricating static player roles from V2 players schema."
  - "Gated POST /predict/tournament-intelligence behind CRICKBRO_TOURNAMENT_SIM_ENABLED (default false -> UNAVAILABLE) plus constant-time Bearer token validation (CRICKBRO_TOURNAMENT_SIM_AUTH_TOKEN)."
  - "Documented and enforced exact supported DLS/NRR subset; unsupported DLS par-score early curtailments and DLS future fixtures fail closed with INSUFFICIENT_DATA."
  - "Preserved crickbro.ml.enabled=false, Stage 1 deterministic fallback authority, MatchEngine.java, Flyway V1-V10 (no V11), and left Phase 19-02 untouched."
duration: 1 session
completed: 2026-12-15
---

# Phase 19-01: Python ML Player Performance Forecasting & Tournament Intelligence Summary

**Implemented format-isolated (`T20`, `ODI`, `TEST`), task-isolated (`BATTING`, `BOWLING`), and horizon-isolated (`NEXT_1_MATCH`, `ROLLING_5_MATCH`) player forecasting with strict point-in-time causality, two-way match/player bootstrap promotion gates, SHA-256 artifact verification, and a feature-flagged/authorized Monte Carlo & NRR tournament simulator — verified `60/60` on synthetic Python ML tests.**

## What Was Implemented & Audited

1. **Eligibility, Targets & Leakage Prevention ([player_features.py](file:///d:/CrickBro/ml/src/crickbro_ml/player_features.py)):**
   - Enforced independent per-format task eligibility (`BATTING`: `>= 10` batted innings AND `>= 60` balls faced; `BOWLING`: `>= 10` bowled innings AND `>= 60` legal balls bowled; below threshold returns `INSUFFICIENT_DATA`).
   - Excluded did-not-bat, did-not-bowl (`legal_balls_bowled <= 0`), and abandoned/no-result appearances while keeping not-outs as eligible batting innings.
   - Enforced `match_date < origin.match_date` feature isolation and purged `train`/`validation` `ROLLING_5_MATCH` samples whose complete 5-appearance target window crosses `t_train_end` or `t_val_end`.

2. **Training, Paired Two-Way Bootstrap & Artifact Checksums ([train_player_forecast.py](file:///d:/CrickBro/ml/src/crickbro_ml/train_player_forecast.py)):**
   - Evaluated Ridge forecast models against identical-holdout `career_mean` Stage 1 baseline observations per `(format, task, horizon)` slice.
   - Implemented `two_way_bootstrap_delta_mae()` (`B = 1,000`, `>= 30` matches, `>= 15` players, `>= 50` observations) with paired ML/baseline weights and deterministic seeded redraw when `sum(w) <= 0`.
   - Calibrated 80% intervals on `validation` residuals only and verified untouched `test` coverage in `[0.72, 0.88]` alongside `MAE_ML <= 0.95 * MAE_baseline` and bootstrap 95% CI lower bound `> 0`.
   - Enforced SHA-256 checksum verification (`verify_player_forecast_bundle`) both immediately upon atomic publication and on loading (requiring `expected_model_sha256` when `require_checksum=True` and manifest/bundle parity), with `promoted: False` by default.

3. **FastAPI Serving Guards, Feature Flag & Authorization ([app.py](file:///d:/CrickBro/ml/src/crickbro_ml/app.py), [schemas.py](file:///d:/CrickBro/ml/src/crickbro_ml/schemas.py)):**
   - `POST /predict/player-forecast`: returns `INSUFFICIENT_DATA` if ineligible; returns `STAGE1_DETERMINISTIC_FALLBACK` (`career_mean` only, no ML estimate or intervals) when `CRICKBRO_ML_ENABLED != "true"`; fails closed (`NO_PROMOTED_MODEL`) unless both bundle and manifest have `promoted is True`, `gates_passed is True`, and matching `(format, task, horizon)`.
   - `POST /predict/tournament-intelligence`: disabled by default via `CRICKBRO_TOURNAMENT_SIM_ENABLED` (missing or false returns `status="UNAVAILABLE"` without running simulation); when enabled, requires valid `CRICKBRO_TOURNAMENT_SIM_AUTH_TOKEN` and matching `Authorization: Bearer <token>` (`401`/`403` with `status="UNAVAILABLE"` on missing/unconfigured/invalid auth).

4. **Tournament Simulation & DLS/NRR Supported Subset ([tournament_sim.py](file:///d:/CrickBro/ml/src/crickbro_ml/tournament_sim.py)):**
   - Consistent legal-ball notation (`cricket_overs_to_balls`, rejecting negative, non-finite, `.6`–`.9`, and multi-decimal values such as `19.25`).
   - All-out innings use full `allotted_overs` (or `reduced_overs_team_1`/`2` in reduced-overs non-DLS matches); abandoned/no-result matches contribute `0` runs/`0` balls to NRR denominators and split `points_no_result`; ties follow `super_over_tie_break` (`points_win` + win vs `points_tie`, excluding Super Over from NRR).
   - Completed DLS matches support `dls_revised_target` / `dls_revised_overs` chases where Team 2 reached target, was all out within `dls_revised_overs`, or completed `dls_revised_overs`; DLS par-score early curtailments and DLS future fixtures fail closed with `INSUFFICIENT_DATA`.

## Scope, Guardrails & Remaining Work

- **Synthetic-Only Validation:** All `60/60` passing Python ML tests ran on synthetic fixtures. No real Cricsheet bulk ingestion, real-data model training, or model promotion has occurred; Phase 19-01 does **not** establish production readiness or real-data validity.
- **Preserved Guardrails:** `crickbro.ml.enabled=false` (Spring Boot authoritative fallback), `MatchEngine.java` unchanged, Flyway migrations `V1`–`V10` unchanged (no `V11`), zero backend/Flutter modifications, no live Supabase operations, no deployment, and no commit/push.
- **Phase 19-02 Untouched:** Spring Boot `PlayerForecastService` / `TournamentIntelligenceService` / `IntelligenceController` and Flutter UI components remain pending in `19-02-PLAN.md`.
