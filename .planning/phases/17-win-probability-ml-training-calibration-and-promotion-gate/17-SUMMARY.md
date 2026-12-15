---
phase: 17-win-probability-ml-training-calibration-and-promotion-gate
plan: 01-02
subsystem: python-ml-training-evaluation-and-promotion-gate
tags: [win-probability, leakage-prevention, chronological-split, bootstrap-ci, calibration, promotion-gate, artifact-integrity]
requires:
  - Phase 16 (9389ae1) positive RECONCILED dataset eligibility gate
provides:
  - Hardened read-only PostgreSQL extraction supporting public and crickbro schemas (db.py)
  - Causal wp-features-v1 feature pipeline with reconciled WIN/excluded-outcome accounting (features.py)
  - Per-format 70/15/15 match-grouped chronological splitter (splits.py)
  - Separate T20 (IPL+T20I) and ODI training pipelines with LogisticRegression & calibrated HistGradientBoosting (train_win_prob.py)
  - 1,000-resample match-clustered 95% bootstrap CIs, 10-bin ECE, SVG calibration plots, and 7-gate fail-closed evaluator (evaluate.py)
  - Atomic artifact staging, full-bundle SHA-256 verification, offline/online probability parity, and Stage 1 fallback/rollback (train_win_prob.py, app.py)
affects:
  - Phase 20 Model Registry, Drift Monitoring, Rollback & Grounded AI (multi-format ModelStore serving deferred to Phase 20)
tech-stack:
  added: []
  patterns:
    - Non-circular manifest integrity (artifact_checksums for model.joblib, evaluation_report.json, calibration SVG + cross-checked metadata)
    - Atomic sibling-directory staging (tempfile.mkdtemp + verify_artifact_bundle + os.replace)
    - Shared [0.01, 0.99] 6-decimal probability clipping parity across offline evaluation and online inference
key-files:
  created:
    - ml/tests/test_splits.py
    - ml/tests/test_format_pipelines.py
    - ml/tests/test_evaluation_metrics.py
    - ml/tests/test_promotion_gates.py
    - ml/tests/test_reproducibility_and_artifacts.py
  modified:
    - ml/src/crickbro_ml/db.py
    - ml/src/crickbro_ml/features.py
    - ml/src/crickbro_ml/splits.py
    - ml/src/crickbro_ml/evaluate.py
    - ml/src/crickbro_ml/train_win_prob.py
    - ml/src/crickbro_ml/app.py
    - ml/tests/test_dataset_eligibility.py
    - ml/tests/test_leakage.py
    - backend/src/test/java/com/crickbro/historical/Phase16PostgresIntegrationTest.java
key-decisions:
  - "Preserved MatchEngine.java and Flyway V1-V10 untouched; no V11 migration added."
  - "Kept crickbro.ml.enabled=false and Stage 1 deterministic fallback active."
  - "Deferred multi-format ModelStore registry (serving T20 and ODI artifacts simultaneously) to Phase 20."
  - "Real-data training and ML promotion remain blocked on curated Cricsheet bulk ingestion and explicit PromotionApproval."
duration: 1 session
completed: 2026-12-15
---

# Phase 17 (17-01 & 17-02): Win Probability ML Training, Calibration & Promotion Gate Summary

**Implemented format-isolated Win Probability training (`T20`, `ODI`, `TEST` heuristic-only), causal `wp-features-v1` feature extraction, 1,000-resample match-clustered 95% bootstrap CIs, 7-gate promotion enforcement, atomic artifact staging with full-bundle SHA-256 verification, and offline/online `[0.01, 0.99]` probability parity.**

## What Was Implemented

1. **Dataset Extraction & Outcome Reconciliation ([db.py](file:///d:/CrickBro/ml/src/crickbro_ml/db.py), [features.py](file:///d:/CrickBro/ml/src/crickbro_ml/features.py)):**
   - Enforced `canonical_archive = TRUE`, `visibility = 'PUBLIC'`, `source <> 'MANUAL'`, non-null `match_date`, `is_super_over = FALSE`, and positive `RECONCILED` membership via `dataset_versions.coverage_json -> reconciledMatchIds`, supporting both `public` and `crickbro` schemas (`CRICKBRO_DB_SCHEMA`).
   - Reconciled decisive outcomes (`WIN`, `WIN_BY_RUNS`, `WIN_BY_WICKETS`, `SUPER_OVER` with valid `winner_team`) and explicitly excluded/counted `IN_PROGRESS`, `TIE`, `DRAW`, `NO_RESULT`, `ABANDONED`, and invalid/missing winners in `DatasetOutcomeSummary`.
2. **Format-Isolated Splits & Candidate Training ([splits.py](file:///d:/CrickBro/ml/src/crickbro_ml/splits.py), [train_win_prob.py](file:///d:/CrickBro/ml/src/crickbro_ml/train_win_prob.py)):**
   - Implemented deterministic 70/15/15 match-grouped chronological splits per format (`T20` = `IPL` + `T20I`, `ODI` = `ODI` only, `TEST` = `HEURISTIC_ONLY`).
   - Trained `StandardScaler+LogisticRegression` and `HistGradientBoostingClassifier` + `CalibratedClassifierCV(FrozenEstimator(...), method="sigmoid")` using train and validation splits only, keeping `split.test` untouched.
3. **Evaluation, Calibration & Promotion Gates ([evaluate.py](file:///d:/CrickBro/ml/src/crickbro_ml/evaluate.py)):**
   - Implemented `evaluate_promotion_gates()` enforcing `>= 100` test matches and `>= 2,000` test snapshots per format, `>= 5%` Brier and Log Loss relative improvement, `ECE <= 0.05` and `<= Stage 1 ECE`, 1,000-resample match-clustered 95% bootstrap CI lower bounds `> 0` for both `delta_brier` and `delta_log_loss`, and non-promotable `IPL`/`T20I` diagnostic metrics.
   - Added pure-Python SVG reliability plots (`render_calibration_svg`) and shared `clip_win_probability` / `clip_win_probabilities` (`[0.01, 0.99]`) for offline/online parity.
4. **Atomic Artifacts, Integrity & Rollback ([train_win_prob.py](file:///d:/CrickBro/ml/src/crickbro_ml/train_win_prob.py), [app.py](file:///d:/CrickBro/ml/src/crickbro_ml/app.py)):**
   - Staged versioned bundles in temporary sibling directories, validated all files via `verify_artifact_bundle()`, and published atomically via `os.replace`, preserving `FileExistsError` immutability.
   - Required explicit `PromotionApproval` (`approved=True`, `approved_by`, `approval_reason`) so training success never auto-promotes ML.

## Deferred & Blocked Items

- **Deferred to Phase 20:** Multi-format `ModelStore` registry in `app.py` to serve `T20` and `ODI` artifacts simultaneously.
- **Blocked:** Real-data training and ML promotion (`crickbro.ml.enabled=false`) remain blocked until curated IPL (`>= ~667` `T20` matches) and ODI (`>= ~667` matches) Cricsheet archives are ingested into PostgreSQL and explicit promotion approval is granted.
