---
phase: 20-model-registry-drift-monitoring-rollback-and-grounded-ai
plan: 01
subsystem: python-ml-registry-drift-rollback
tags: [model-registry, multi-slot, sha256-integrity, drift-psi, atomic-rollback, security]
requires:
  - Phase 17-01/17-02 Win Probability training & artifacts
  - Phase 18-01/18-02 Bowling Imitation & Outcome training & artifacts
  - Phase 19-01 Player Forecasting & Tournament Intelligence
provides:
  - Thread-safe multi-slot ModelRegistry keyed by ModelSlotKey(model_family, format, task, horizon)
  - Unified SHA-256 + symlink/path-confinement verifier across all 4 trainer output families
  - Atomic registry.json pointer swaps, bounded polling, and < 5s multi-instance convergence rollback with fail-closed recovery
  - Non-destructive PSI drift monitoring (N >= 100, investigation >= 0.20, auto_demote=false) paired with settled-match validation
  - Enriched /health (atomic snapshot), Bearer-authenticated /registry/refresh, /registry/rollback, /monitoring/drift
affects:
  - Phase 20-02 Spring Boot Registry Sync, Drift Integration, Grounded AI & Flutter UI
tech-stack:
  added: []
  patterns:
    - ModelSlotKey(model_family, format, task, horizon) concurrent slot isolation
    - Pre-read symlink & artifact-root escape rejection before manifest/joblib deserialization
    - Failed replacement refresh preserves healthy active slot and leaves registry_generation unchanged
    - Explicit held-out Top-1 / Macro-F1 / calibration separation for BowlingImitationApproval
key-files:
  created:
    - ml/src/crickbro_ml/registry.py
    - ml/src/crickbro_ml/drift.py
    - ml/tests/phase20_test_helpers.py
    - ml/tests/test_model_registry_integrity.py
    - ml/tests/test_drift_monitoring.py
    - ml/tests/test_registry_and_rollback.py
  modified:
    - ml/src/crickbro_ml/app.py
    - ml/src/crickbro_ml/schemas.py
    - ml/src/crickbro_ml/train_bowling_imitation.py
    - ml/src/crickbro_ml/train_bowling_outcome.py
    - ml/src/crickbro_ml/train_player_forecast.py
    - ml/src/crickbro_ml/train_win_prob.py
key-decisions:
  - "Preserved CRICKBRO_ML_ENABLED=false, CRICKBRO_TOURNAMENT_SIM_ENABLED=false, and Stage 1 fallback behavior."
  - "Enforced promotion and gate verification consistently across registry loading and all 4 legacy startup CRICKBRO_*_ARTIFACT paths."
  - "Required real held-out evaluation evidence and explicit BowlingImitationApproval (default promoted=False) instead of manufacturing gate flags."
duration: 1 session
completed: 2026-12-15
---

# Phase 20-01: Python ML Multi-Slot Registry, Drift Monitoring & `< 5s` Atomic Rollback Summary

**Implemented multi-slot `ModelSlotKey` artifact registry, fail-closed SHA-256/symlink security, non-destructive PSI drift diagnostics (`N >= 100`), atomic `< 5s` multi-instance pointer rollback, and explicit trainer promotion-gate alignment — passing `76/76` Python ML tests and independent read-only audit (`PASS` scoped to local Python runtime/unit contract).**

## Key Deliverables Verified

1. **Multi-Slot Registry & Artifact Integrity ([registry.py](file:///d:/CrickBro/ml/src/crickbro_ml/registry.py)):**
   - Isolates `T20`/`ODI`/`TEST`, `BATTING`/`BOWLING`, and `NEXT_1_MATCH`/`ROLLING_5_MATCH` slots concurrently via `ModelSlotKey`.
   - Rejects symlinks and paths escaping `artifact_root` before reading manifests or deserializing `.joblib` weights (`joblib.load` never invoked on rejected symlinks).
   - Preserves healthy active slots and monotonic `registry_generation` when invalid replacements fail refresh; prunes removed slots and handles explicit `active_version: null` removal cleanly.
   - Emits atomic `/health` snapshots without mixing registry generations or leaking filesystem paths/tokens.
2. **Real Trainer Contract Parity ([train_win_prob.py](file:///d:/CrickBro/ml/src/crickbro_ml/train_win_prob.py), [train_bowling_imitation.py](file:///d:/CrickBro/ml/src/crickbro_ml/train_bowling_imitation.py), [train_bowling_outcome.py](file:///d:/CrickBro/ml/src/crickbro_ml/train_bowling_outcome.py), [train_player_forecast.py](file:///d:/CrickBro/ml/src/crickbro_ml/train_player_forecast.py)):**
   - Verified directly from real trainer outputs (`promoted=False` by default, held-out `split.test` metrics only, failed evaluation blocks promotion, human approval required).
   - Applied identical promotion/gate/checksum verification to all four legacy startup env vars (`CRICKBRO_WP_ARTIFACT`, `CRICKBRO_BI_ARTIFACT`, `CRICKBRO_BO_ARTIFACT`, `CRICKBRO_PF_ARTIFACT`).
3. **Drift Monitoring ([drift.py](file:///d:/CrickBro/ml/src/crickbro_ml/drift.py)):**
   - Computes stabilized quantile-binned PSI (`epsilon = 1e-6`), enforces `N >= 100` (`INSUFFICIENT_DATA` below `100` or on missing required features), flags `PSI > 0.20` as `INVESTIGATION_REQUIRED` with `auto_demote=False`, and validates paired settled outcomes (`min_settled_samples = 30`, strict binary targets, finite probability bounds, and valid interval bounds).
4. **`< 5s` In-Process Rollback & Failure Recovery ([app.py](file:///d:/CrickBro/ml/src/crickbro_ml/app.py), [test_registry_and_rollback.py](file:///d:/CrickBro/ml/tests/test_registry_and_rollback.py)):**
   - Bearer-authenticated (`hmac.compare_digest`) `/registry/refresh`, `/registry/rollback`, and `/monitoring/drift`.
   - Measured in-process convergence `PHASE20_ROLLBACK_CONVERGENCE_MS=84.90 ms` (`< 5,000 ms` target; `72.83 ms` on prior run) across polling replicas; corrupt/missing/tampered targets fail closed cleanly without serving unverified weights.

## Methodology & Scope Boundaries

- **Synthetic / Temp Artifacts Only:** No real Cricsheet bulk training, model promotion, or distributed multi-host rollout occurred.
- **In-Process Convergence vs. Distributed Deployment:** Rollback convergence reflects in-process FastAPI `TestClient` + pointer-file polling on local temp storage, not remote Kubernetes/ECS cluster rollout latency.
