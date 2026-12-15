---
phase: 18-bowling-allocation-and-tactical-prediction
plan: 01
subsystem: python-ml-bowling-imitation
tags: [bowling-allocation, decision-imitation, causal-features, role-coverage, artifact-verification]
requires:
  - Phase 16 (9389ae1) positive RECONCILED dataset eligibility gate
provides:
  - Read-only over-level extraction CANONICAL_BOWLING_OVER_SQL (db.py)
  - Causal over-start bowling feature engineering bowling-features-v1 with role-coverage & exclusion accounting (bowling_features.py)
  - Separate T20 (IPL+T20I) and ODI Historical Bowling Decision Imitation (PACE vs SPIN) pipelines with min_role_coverage gate and staged artifact verification (train_bowling_imitation.py)
affects:
  - Phase 18-02 Tactical Outcome Prediction & API/Spring Boot integration (not yet started)
tech-stack:
  added: []
  patterns:
    - Strict < over_k causality with legal quota and no-consecutive-over enforcement
    - Explicit FormatRoleCoverage / MatchRoleCoverage / BowlingDatasetSummary accounting for unknown roles
    - Staged artifact verification (verify_bowling_imitation_bundle) before atomic os.replace publication
key-files:
  created:
    - ml/src/crickbro_ml/bowling_features.py
    - ml/src/crickbro_ml/train_bowling_imitation.py
    - ml/tests/test_bowling_features_and_leakage.py
    - ml/tests/test_bowling_imitation.py
  modified:
    - ml/src/crickbro_ml/db.py
    - .planning/phases/18-bowling-allocation-and-tactical-prediction/18-01-PLAN.md
key-decisions:
  - "Predicted PACE vs SPIN role classes directly (removing obsolete phase-suffixed labels and Top-3 metric)."
  - "Enforced explicit min_role_coverage gate (default 0.80) so low-coverage role datasets return INSUFFICIENT_DATA rather than training biased models."
  - "Preserved MatchEngine.java, Flyway V1-V10, crickbro.ml.enabled=false, and Stage 1 BowlingAllocationPredictor fallback."
duration: 1 session
completed: 2026-12-15
---

# Phase 18-01: Over-Level Causal Extraction & Historical Bowling Decision Imitation Summary

**Implemented causal over-start bowling feature engineering (`bowling-features-v1`), explicit unknown-role coverage accounting & gating, `PACE` vs `SPIN` Historical Bowling Decision Imitation pipelines (`T20` and `ODI`; `TEST` heuristic-only), and pre-publication staged artifact verification.**

## What Was Implemented & Remediated

1. **Read-Only Over-Level Extraction ([db.py](file:///d:/CrickBro/ml/src/crickbro_ml/db.py)):**
   - Added `CANONICAL_BOWLING_OVER_SQL` and `fetch_canonical_bowling_rows()` enforcing `canonical_archive = TRUE`, `visibility = 'PUBLIC'`, `source <> 'MANUAL'`, `is_super_over = FALSE`, `format IN ('T20', 'ODI')`, `reconciledMatchIds` JSONB gate, and `public`/`crickbro` schema support.
2. **Causal Over-Start Features & Role Coverage ([bowling_features.py](file:///d:/CrickBro/ml/src/crickbro_ml/bowling_features.py)):**
   - Built `PointInTimeBowlingState` using strictly deliveries from overs `< k` and enforcing legal quota (`max_bowler_quota_overs`) and no-consecutive-over rules.
   - Added `build_over_start_bowling_dataset()` returning `BowlingDatasetSummary` (`FormatRoleCoverage` + `MatchRoleCoverage`) tracking `total_candidate_overs`, `accepted_labeled_overs`, `unknown_role_exclusions`, `eligibility_exclusions`, and `role_coverage_ratio`.
3. **Historical Decision Imitation & Staged Verification ([train_bowling_imitation.py](file:///d:/CrickBro/ml/src/crickbro_ml/train_bowling_imitation.py)):**
   - Trained separate `T20` (`IPL+T20I`) and `ODI` `PACE` vs `SPIN` models (`TEST` = `HEURISTIC_ONLY`) evaluated on Top-1 accuracy, Balanced Accuracy, Macro-F1, Confusion Matrix, and Shannon entropy against phase-conditioned historical selection priors (obsolete Top-3 metric removed).
   - Enforced `min_role_coverage` (`0.80` default) returning `INSUFFICIENT_DATA` when below threshold.
   - Added `verify_bowling_imitation_bundle()` executed on the staging directory before `os.replace`, cleaning up on failure and preserving `FileExistsError` immutability and `promoted=False`.

## Remaining Limitations

- `players` table in `V2` lacks a `bowling_style` (`PACE`/`SPIN`) column; real-data runs require an explicit `bowler_roles` mapping or role metadata meeting `min_role_coverage`.
- Curated Cricsheet archives are not yet ingested; all verification used synthetic fixtures only.
- Phase 18-02 (Tactical Outcome Prediction & FastAPI/Spring Boot serving) has not been started.
