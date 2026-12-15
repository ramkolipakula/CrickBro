# CrickBro Stage 4 — Master Planning Summary, Dependency Map, Risk Register & Verification Strategy

**Milestone:** `Stage 4 — Advanced Cricket Intelligence & Predictive Analytics` (`v4.0`)
**Date:** 2026-12-14
**Baseline Commit:** `ae8f114` (`feat: complete Stage 3 cricket analytics product` — Stage 3 `CONDITIONAL PASS`)
**Execution Status:** Final Planning Refinement — Zero application code, migrations, datasets, or model artifacts modified.

---

## 1. Stage 4 Strategic Context & Guardrails

Stage 3 (`ae8f114`) completed the full cricket analytics product (`159/159` backend, `11/11` Python ML, `92/92` Flutter + web build), leaving `MatchEngine.java` and `V1`–`V10` intact, and `crickbro.ml.enabled=false`.

Stage 4 transitions CrickBro from **deterministic & historical analytics** to **verified predictive cricket intelligence**, strictly governed by:
1. **`MatchEngine` Authority:** `MatchEngine.java` remains the sole authoritative deterministic rules engine. ML never overrides legal ball/innings/match state.
2. **Migration Immutability & `V11` Deferral:** `V1`–`V10` remain strictly immutable. `V11` is **deferred**; Stage 4 starts with immutable versioned manifests and evaluation artifacts, adding `V11` only if justified by concrete persistence and operational requirements.
3. **ML Promotion Gate:** `crickbro.ml.enabled` remains `false` until every mandatory Win Probability promotion gate passes on real Cricsheet holdout data.
4. **No Stage 3 Duplication:** Builds on Phase 11 (Cricsheet ingestion), Phase 12 (Player/Team/Series), Phase 13 (Phase/Venue/Calibration UI), and Phase 14 (`GROUNDED_ENGINE` AI).
5. **No Football / No Production Deployment:** Football belongs to Stage 5; live Supabase/production deployment occurs only after Stage 5.

---

## 2. Stage 4 Dependency Map (Decoupled Parallelism)

```text
Stage 3 Baseline (ae8f114, CONDITIONAL PASS, crickbro.ml.enabled=false)
  │
  ▼
Phase 16: Curated Cricsheet Ingestion (IPL + T20I + ODI) & Data Quality Gate [P0]
  │  (Reconciliation methodology, quarantine, full-archive expansion gate)
  ├───────────────────────────────┬───────────────────────────────┐
  ▼                               ▼                               ▼
Phase 17: Win Probability ML      Phase 18: Bowling Allocation    Phase 19: Player Forecasting
Training & Promotion Gate [P0]    & Tactical Prediction [P1]      & Tournament Intel [P1]
  │  (ΔBS, ΔLL, 95% CI > 0;         (Independent of WinProb ML;     (Independent of WinProb ML;
  │   Test = heuristic-only)         imitation vs outcome labels)    role/format eligibility)
  └───────────────────────────────┴───────────────────────────────┘
                                  │
                                  ▼
Phase 20: Model Registry, Drift Monitoring, Rollback & Grounded AI [P1]
  │  (20-A: Manifests, 20-B: PSI investigation, 20-C: <5s Rollback acceptance + failure tests, 20-D: AI)
  ▼
Phase 21: Stage 4 Cross-Stack Verification & Exit Gate [P0]
  (Requirement-to-test traceability matrix, latency/security/data quality gates)
```

---

## 3. Detailed Phase Specifications & Acceptance Criteria

### Phase 16: Real Cricsheet Bulk Ingestion & Data Quality Gate (`Stage 4.0`) — `[P0]`
- **Depends On:** Stage 3 (`ae8f114`)
- **Scope:** Begin with curated **IPL + T20I + ODI** Cricsheet ingestion. Full-archive expansion (domestic/associate/Test bulk) is gated on curated reconciliation passing and storage/runtime benchmarks.
- **Reconciliation Methodology:**
  - **Parsing Success vs. Semantic Correctness:** Every ingested match must be replayed ball-by-ball through `MatchEngine.java` to verify cricket-semantic correctness.
  - **Denominators & Excluded Records:** `Total_Archive_Files`, `Excluded_Records` (logged with `match_id` + reason), `Eligible_Matches = Total_Archive_Files - Excluded_Records`, and `Reconciled_Matches` (zero discrepancy on `outcome`, `innings` runs, `wickets`, `legal_balls`).
  - **Unsupported Event Quarantine:** Unknown extra types, penalty runs, or anomalous Super Over structures are preserved via explicit `UNSUPPORTED_EVENT` quarantine and reporting, never silently dropped or coerced.
  - **Duplicate Detection & Critical Discrepancy Rule:** Idempotent `(source_provider, external_match_id)` uniqueness. Any match with `|replayed_runs - cricsheet_runs| > 0` or `|replayed_wickets - cricsheet_wickets| > 0` is marked `CRITICAL_MISMATCH` and blocks ML training inclusion—never hidden by aggregate percentages.
- **Acceptance Criteria:**
  1. `Reconciled_Matches / Eligible_Matches >= 99.5%` for curated IPL, T20I, and ODI.
  2. Zero `CRITICAL_MISMATCH` matches in ML training views; all `UNSUPPORTED_EVENT` records quarantined and reported.
  3. Full-archive expansion gate criteria documented and verified before expanding beyond IPL + T20I + ODI.

---

### Phase 17: Win Probability ML Training, Calibration & Promotion Gate (`Stage 4.1`) — `[P0]`
- **Depends On:** Phase 16
- **Mathematical Promotion Gates (evaluated on identical chronological holdout matches per format):**
  Let $\Delta\text{BS} = \text{BS}_{\text{Stage1}} - \text{BS}_{\text{ML}}$ and $\Delta\text{LL} = \text{LL}_{\text{Stage1}} - \text{LL}_{\text{ML}}$.
  1. **Brier Score:** $\text{BS}_{\text{ML}} \le 0.95 \cdot \text{BS}_{\text{Stage1}}$ ($\ge 5\%$ relative improvement).
  2. **Log Loss:** $\text{LL}_{\text{ML}} \le 0.95 \cdot \text{LL}_{\text{Stage1}}$ ($\ge 5\%$ relative improvement).
  3. **Calibration (10-bin ECE):** $\text{ECE}_{\text{ML}} \le 0.05$ AND $\text{ECE}_{\text{ML}} \le \text{ECE}_{\text{Stage1}}$.
  4. **Statistical Significance:** The **lower bound** of the 95% match-clustered bootstrap confidence interval (1,000 resamples) must be strictly $> 0$ for **both** $\Delta\text{BS}$ and $\Delta\text{LL}$.
- **Eligibility vs. Statistical Power:** `>= 100` unique matches and `>= 2,000` snapshots per format are **minimum eligibility** thresholds, not sufficient statistical power (power is governed by the 95% CI lower-bound $> 0$ gate).
- **Test Cricket Policy:** Test cricket remains **heuristic-only** (`stage1_heuristic_win_prob`) unless it independently passes every mandatory promotion gate.
- **Leakage Prevention:** Enforce strict point-in-time feature correctness (`PointInTimeState` computed strictly prior to each delivery); do **not** unnecessarily prohibit legitimate historical player overlap across train/holdout splits.
- **Promotion:** `crickbro.ml.enabled` remains `false` unless every mandatory gate passes and explicit promotion approval is recorded.

---

### Phase 18: Bowling Allocation & Tactical Prediction Intelligence (`Stage 4.2`) — `[P1]`
- **Depends On:** Phase 16 (Independent of Phase 17 Win Probability ML)
- **Separation of Imitation vs. Outcome Prediction:**
  - **Historical Decision Imitation:** Predicts observed captain/team bowler-role selection (`PACE`/`SPIN`, `POWERPLAY`/`MIDDLE`/`DEATH` specialist). Ground-truth label: *actual bowler role selected for over $k$*. Metrics: Top-1 / Top-3 selection accuracy, Macro-F1. **Explicitly:** High historical selection accuracy measures imitation of past decisions, **not** proof of optimal bowling allocation.
  - **Actual Outcome Prediction:** Predicts realized over outcomes. Ground-truth labels: *realized runs conceded in over $k$* (`MAE`/`RMSE`) and *wicket taken in over $k$* (Brier score).
- **Deterministic Baseline & Uncertainty:** Compared against Stage 1 `BowlingAllocationPredictor` historical tactical priors on identical chronological holdout overs; returns calibrated uncertainty/entropy and falls back cleanly on `INSUFFICIENT_DATA` or timeout.

---

### Phase 19: Player Performance Forecasting & Tournament Intelligence (`Stage 4.3`) — `[P1]`
- **Depends On:** Phase 16 (Independent of Phases 17 & 18)
- **Descriptive vs. Out-of-Sample Forecasts:** Descriptive stats (Stage 3 `DiscoveryService`) are strictly separated from out-of-sample forecasts (next 1 match / 5-match rolling horizon).
- **Role- and Format-Aware Eligibility:**
  - **Batting:** `>= 10` format innings AND `>= 60` balls faced in format.
  - **Bowling:** `>= 10` format innings AND `>= 60` balls bowled in format.
  - **All-Rounders:** Evaluated independently per role.
  - Players below threshold explicitly return `INSUFFICIENT_DATA` rather than noisy point estimates.
- **Tournament Intelligence:** Monte Carlo / NRR qualification scenario simulator grounded in `V6` `competitions`/`seasons` points tables.

---

### Phase 20: Model Registry, Drift Monitoring, Rollback & Grounded AI (`Stage 4.4`) — `[P1]`
- **Depends On:** Phases 17, 18, 19
- **20-A (Registry & Versioning):** Immutable versioned manifests (`model_name`, `model_version`, `sha256`, `feature_schema_version`, `active`) and evaluation artifacts. (`V11` deferred unless concrete persistence needs arise.)
- **20-B (Drift Monitoring):** PSI (`> 0.20`) triggers **investigation**, not automatic model failure; paired with rolling ECE/Brier checks on settled matches.
- **20-C (Activation, Multi-Instance Refresh & Rollback):** Multi-instance cache refresh and active-version verification via `/health` and `X-Model-Version` audit logs. The `< 5s` rollback target is treated as an **acceptance test**, not an assumed guarantee, and **rollback failure testing** (e.g., corrupt manifest / unreachable artifact -> safe fallback to deterministic heuristic) is mandatory.
- **20-D (Grounded AI Expansion):** `GROUNDED_ENGINE` surfaces Phase 17–19 predictions with mandatory `modelVersion`, `confidence`, and `sampleSize` citations.

---

### Phase 21: Stage 4 Cross-Stack Verification & Exit Gate (`Stage 4.5`) — `[P0]`
- **Depends On:** Phase 20
- **Requirement-to-Test Traceability Matrix:**

| Requirement Area | Verification Suite / Artifact | Exit Gate |
|---|---|---|
| Phase 16 Curated Ingestion | `CricsheetReconciliationTest`, quarantine report | `>= 99.5%` reconciled (IPL/T20I/ODI), `0` unflagged `CRITICAL_MISMATCH` |
| Phase 17 WinProb ML & Leakage | `ml/tests/test_leakage.py`, `test_promotion_gates.py` | $\Delta\text{BS}, \Delta\text{LL}$ 95% CI lower bound $> 0$, `ECE <= 0.05`; Test heuristic-only |
| Phase 18 Bowling Allocation | `BowlingAllocationModelTest`, `MlInferenceClientTest` | Imitation & outcome metrics reported separately vs deterministic priors |
| Phase 19 Player Forecasting | `PlayerForecastEvaluationTest`, `TournamentSimTest` | Role/format eligibility enforced; `INSUFFICIENT_DATA` below threshold |
| Phase 20 Registry, Drift, Rollback, AI | `ModelRollbackIntegrationTest`, `RollbackFailureTest`, `AiGroundingMlTest` | Multi-instance version verified; `< 5s` rollback acceptance + failure tests pass |
| Cross-Stack & Security | `mvnw clean verify`, `pytest -v`, `flutter test`/`build web` | 100% green; `MatchEngine` & `V1`–`V10` immutable |

---

## 4. Resolved & Deferred Decisions

1. **Cricsheet Scope (Resolved):** Start with curated IPL + T20I + ODI; full-archive expansion gated on Phase 16 reconciliation.
2. **Test Cricket ML (Resolved):** Remains heuristic-only unless independently passing every Phase 17 promotion gate.
3. **`V11` Schema (Deferred):** Start with immutable versioned manifests and evaluation artifacts; add `V11` only if justified by concrete persistence and operational requirements.
