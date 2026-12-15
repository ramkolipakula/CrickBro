---
phase: 17-win-probability-ml-training-calibration-and-promotion-gate
verified: 2026-12-15T10:50:13+05:30
status: conditional_pass
score: 12/12 phase_17_gates_verified_on_synthetic_fixtures
---

# Phase 17 Verification Report: Win Probability ML Training, Calibration & Promotion Gate

**Verdict:** **CONDITIONAL PASS** — All Phase 17-01 and Phase 17-02 pipeline, leakage, evaluation, bootstrap CI, promotion-gate, atomic-artifact, integrity, probability-parity, and Stage 1 fallback/rollback requirements are implemented and verified on synthetic fixtures. **Real-data training and ML promotion remain blocked on curated Cricsheet bulk ingestion and explicit promotion approval.**

## Test Evidence

| Suite / Command | Scope | Result | Environment |
|---|---|---|---|
| `cd ml; py -m pytest -v` | `test_dataset_eligibility.py` (5), `test_evaluation_metrics.py` (3), `test_format_pipelines.py` (2), `test_inference_api.py` (4), `test_leakage.py` (7), `test_promotion_gates.py` (4), `test_reproducibility_and_artifacts.py` (4), `test_splits.py` (2), `test_training_thresholds.py` (2) | **33/33 PASSED** (8.32 s) | Python 3.14.7 / pytest 9.1.1 / synthetic fixtures |
| `cd backend; .\mvnw.cmd test "-Dtest=WinProbabilityEvaluationTest,MatchEngineTest,ProductionSecurityPreflightTest"` | `MatchEngineTest` (9), `WinProbabilityEvaluationTest` (1), `ProductionSecurityPreflightTest` (5) | **15/15 PASSED** (39.904 s) | `EmbeddedPostgres` 14.15 + Flyway `V1`–`V10` |
| `git diff -- backend/src/main/java/com/crickbro/domain/MatchEngine.java backend/src/main/resources/db/migration/` | `MatchEngine.java` and `V1`–`V10` immutability | **0 changes** (no `V11` migration) | Git working tree |

## Verification Matrix

1. **Dataset Extraction & Provenance:** Positive `RECONCILED` only, `PUBLIC` visibility, `source <> 'MANUAL'`, `is_super_over = FALSE`, `public`/`crickbro` schema support, deterministic `compute_reconciled_snapshot_hash`.
2. **Outcome Correctness & Causal Features:** `WIN`/`WIN_BY_RUNS`/`WIN_BY_WICKETS`/`SUPER_OVER` with valid `winner_team`; `IN_PROGRESS`/`TIE`/`DRAW`/`NO_RESULT`/`ABANDONED`/invalid winner excluded and counted; prefix-truncation, future-innings, and label-flip invariance verified.
3. **Format Isolation & Chronological Splits:** Separate `T20` (`IPL`+`T20I`) and `ODI` pipelines; `TEST` `HEURISTIC_ONLY`; deterministic 70/15/15 match-grouped splits with zero `match_id` or snapshot leakage.
4. **Evaluation & Promotion Gates:** 1,000-resample match-clustered 95% bootstrap CIs, `>= 5%` Brier & Log Loss improvement, `ECE <= 0.05` & `<= Stage 1 ECE`, `>= 100` test matches and `>= 2,000` test snapshots per format, and non-promotable `IPL`/`T20I` diagnostics.
5. **Atomic Artifacts, Integrity & Parity:** Sibling-dir staging + `os.replace`, `FileExistsError` on existing version, non-circular `artifact_checksums` across `model.joblib`/`evaluation_report.json`/`calibration_<format>.svg`, fail-closed tamper detection, and shared `[0.01, 0.99]` probability clipping.
6. **Approval, Rollback & Fallback:** Missing/invalid `PromotionApproval` never promotes; failed artifact loads preserve active `v1`; unpromoted/cleared `ModelStore` returns `INSUFFICIENT_DATA`; `crickbro.ml.enabled` remains `false`.

## Deferred Items & Operational Blockers

- **Deferred (Phase 20):** Multi-format `ModelStore` registry in `app.py` to serve `T20` and `ODI` models concurrently.
- **Blockers:** Curated Cricsheet bulk ingestion (`>= ~667` eligible `T20` and `>= ~667` eligible `ODI` matches for `>= 100` test-split matches each), real-data training/gate execution, and explicit `PromotionApproval` before enabling `crickbro.ml.enabled`.
