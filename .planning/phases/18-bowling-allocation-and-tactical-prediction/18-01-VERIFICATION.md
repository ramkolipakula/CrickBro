---
phase: 18-bowling-allocation-and-tactical-prediction
plan: 01
verified: 2026-12-15T11:06:20+05:30
status: conditional_pass
score: 9/9 phase_18_01_requirements_verified_on_synthetic_fixtures
---

# Phase 18-01 Verification Report: Over-Level Causal Extraction & Historical Bowling Decision Imitation

**Verdict:** **CONDITIONAL PASS** (Verified on Synthetic Fixtures; Real-Data Execution Gated on Curated Cricsheet Ingestion & Role Metadata Coverage)

## Test Evidence

| Suite / Command | Scope | Result | Environment |
|---|---|---|---|
| `cd ml; py -m pytest -v` | 42 tests including `test_bowling_features_and_leakage.py` (5) and `test_bowling_imitation.py` (4) | **42/42 PASSED** (22.90 s) | Python 3.14.7 / pytest 9.1.1 / synthetic fixtures |
| `cd backend; .\mvnw.cmd test "-Dtest=MatchEngineTest,ProductionSecurityPreflightTest"` | `MatchEngineTest` (9), `ProductionSecurityPreflightTest` (5) | **14/14 PASSED** | `EmbeddedPostgres` 14.15 + Flyway `V1`–`V10` |
| `git diff -- backend/src/main/java/com/crickbro/domain/MatchEngine.java backend/src/main/resources/db/migration/` | `MatchEngine.java` and `V1`–`V10` immutability | **0 changes** (no `V11` migration) | Git working tree |

## Verification Matrix

1. **Dataset Eligibility:** `CANONICAL_BOWLING_OVER_SQL` enforces positive `RECONCILED`, `PUBLIC`, non-`MANUAL`, `is_super_over = FALSE`, `format IN ('T20', 'ODI')`, and `public`/`crickbro` schema support.
2. **Point-in-Time Causality:** Over-`k` features use strictly deliveries from overs `< k`; modifying over `k` or `> k` leaves over-`k` features identical.
3. **Legal Bowler Eligibility & Role Accounting:** Consecutive-over and quota-exhausted selections are excluded; `BowlingDatasetSummary` tracks complete, partial, and zero role coverage per format and per match; `min_role_coverage` gate blocks low-coverage datasets (`INSUFFICIENT_DATA`).
4. **Imitation Methodology:** Targets are `PACE` vs `SPIN` only; obsolete Top-3 metric removed; Top-1, Balanced Accuracy, Macro-F1, 2x2 Confusion Matrix, and entropy are compared against phase-conditioned historical selection priors with explicit `HISTORICAL_DECISION_IMITATION` labeling and disclaimer.
5. **Staged Artifact Verification:** `verify_bowling_imitation_bundle()` verifies staged `model.joblib` + `manifest.json` before `os.replace`; tampered/missing staged files clean up staging and leave final directory unpublished; `promoted=False` unconditionally.
6. **Guardrails:** `MatchEngine.java` and `V1`–`V10` unchanged; `crickbro.ml.enabled=false`; Stage 1 `BowlingAllocationPredictor` fallback preserved.
