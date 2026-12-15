---
phase: 18-bowling-allocation-and-tactical-prediction
verified: 2026-12-15T13:17:12+05:30
status: passed
score: 11/11 audit_checks_passed
---

# Phase 18 Final Verification Report: Bowling Allocation & Tactical Prediction Intelligence

**Final Independent Audit Verdict:** **PASS** (Zero Critical, High, or Medium findings; 2 Low/Informational methodological notes; all testing used synthetic fixtures with `crickbro.ml.enabled=false`).

## Test Evidence

| Suite / Command | Scope | Result | Environment |
|---|---|---|---|
| `cd ml; py -m pytest -v` | 46 tests across `18-01`, `18-02`, Phase 17, and API contracts | **46/46 PASSED** (35.46 s) | Python 3.14.7 / pytest 9.1.1 / synthetic fixtures |
| `cd backend; .\mvnw.cmd test "-Dtest=BowlingAllocationModelTest,MlInferenceClientTest,MatchEngineTest,ProductionSecurityPreflightTest"` | `MatchEngineTest` (9), `BowlingAllocationModelTest` (3), `MlInferenceClientTest` (6), `ProductionSecurityPreflightTest` (5) | **23/23 PASSED** (2m 09s) | `EmbeddedPostgres` 14.15 + Flyway `V1`–`V10` |
| `git diff -- backend/src/main/java/com/crickbro/domain/MatchEngine.java backend/src/main/resources/db/migration/` | `MatchEngine.java` and `V1`–`V10` immutability | **0 changes** (no `V11` migration) | Git working tree |

## Methodological & Operational Limitations

1. **Low / Informational — `q80` residual quantiles:** `runs_residual_q80` and `wicket_residual_q80` are currently computed from `split.test` residuals as post-hoc dispersion summaries (not used for model fitting/selection); using a dedicated calibration split is a future refinement.
2. **Low / Informational — Validation-split dual use:** `HistGradientBoostingClassifier` sigmoid calibration (`CalibratedClassifierCV`) and candidate selection both use `split.validation`, while `split.test` remains untouched for fitting/selection.
3. **Synthetic Fixtures Only:** All training and evaluation tests used synthetic fixtures; real Cricsheet bulk ingestion and real-data training remain outstanding.
4. **Spring Boot `UNKNOWN` Bowler Roles:** Spring Boot `MlInferenceClient` currently sends `"role": "UNKNOWN"` for candidates; `/predict/bowling-allocation` therefore fails closed (`INSUFFICIENT_DATA`) for those tactical outcome candidates rather than guessing.
5. **ML Disabled:** `crickbro.ml.enabled=false` remains unchanged and Stage 1 `BowlingAllocationPredictor` remains authoritative.
