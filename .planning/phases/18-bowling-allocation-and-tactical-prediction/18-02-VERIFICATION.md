---
phase: 18-bowling-allocation-and-tactical-prediction
plan: 02
verified: 2026-12-15T11:31:09+05:30
status: conditional_pass
score: 12/12 phase_18_02_requirements_and_audit_remediations_verified
---

# Phase 18-02 Verification Report: Observational Tactical Outcome Prediction & Spring Boot Integration

**Verdict:** **CONDITIONAL PASS** (Verified on Synthetic Fixtures; Real-Data Training & Promotion Remain Gated on Curated Cricsheet Ingestion & Explicit Approval)

## Test Evidence

| Suite / Command | Scope | Result | Environment |
|---|---|---|---|
| `cd ml; py -m pytest -v` | 46 tests including `test_bowling_outcome.py` (3) and `test_inference_api.py` (5) | **46/46 PASSED** (35.46 s) | Python 3.14.7 / pytest 9.1.1 / synthetic fixtures |
| `cd backend; .\mvnw.cmd test "-Dtest=BowlingAllocationModelTest,MlInferenceClientTest,MatchEngineTest,ProductionSecurityPreflightTest"` | `MatchEngineTest` (9), `BowlingAllocationModelTest` (3), `MlInferenceClientTest` (6), `ProductionSecurityPreflightTest` (5) | **23/23 PASSED** (2m 09s) | `EmbeddedPostgres` 14.15 + Flyway `V1`–`V10` |
| `git diff -- backend/src/main/java/com/crickbro/domain/MatchEngine.java backend/src/main/resources/db/migration/` | `MatchEngine.java` and `V1`–`V10` immutability | **0 changes** (no `V11` migration) | Git working tree |

## Audit Remediation Matrix

1. **Candidate Support Validation (HIGH):** `/predict/bowling-allocation` returns per-candidate `INSUFFICIENT_DATA` for `UNKNOWN` roles (never guesses `PACE`/`SPIN`), validates `over_number < max_overs`, validates `phase_sample_count >= min_phase_overs`, returns overall `tactical_outcomes.status = "INSUFFICIENT_DATA"` when no candidate is supported, and preserves `historical_decision_imitation` independently.
2. **Prediction Transparency (MEDIUM):** `TacticalOutcomeSection` and `BowlerOutcomeEstimate` expose `training_sample_count`, `phase_sample_count`, `selection_bias_notes`, ordered `expected_runs_interval`, and `[0.01, 0.99]`-bounded `wicket_probability_interval` derived from held-out `q80` residuals (omitted when support is insufficient).
3. **Explicit Promotion Gate (MEDIUM):** `evaluate_bowling_outcome_promotion_gates()` checks total coverage, per-phase support, runs & wicket baseline superiority, evaluation completeness, and artifact integrity; requires explicit `BowlingOutcomeApproval` (`promoted=False` by default).
4. **Spring Boot Correctness & Failure Tests (LOW):** `MlInferenceClient.predictBowlingAllocation()` sets `bowled_previous_over` from `lastCompletedOverBowler() || currentlyMidOver()`; `BowlingAllocationModelTest` verifies HTTP 503, timeout, malformed JSON, open circuit breaker, `X-Correlation-Id`, and authoritative Stage 1 fallback.
