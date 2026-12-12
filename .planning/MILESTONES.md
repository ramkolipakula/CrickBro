# CrickBro Milestones

## Completed & Audited Milestones

### Stage 1 — Core Cricket Engine
- **Status:** Complete (`d85dfe7`)
- **Summary:** Deterministic limited-overs (`T20`, `ODI`) and `TEST` cricket rules engine (`MatchEngine`) with immutable state replay, idempotent local scoring (`MatchService`, `ReplayService`), Flyway `V1`–`V4` PostgreSQL schema, `CricketDataOrgProvider` live adapter, and initial Flutter client.

### Stage 1.5 — Stabilization & Security Foundation (Phases 1–5)
- **Status:** Complete
- **Summary:** Git baseline hygiene, `embedded-postgres` runtime isolation, bounded SQL queries & tactical enum alignment, Spring Security OAuth2 Resource Server (Supabase JWT `ES256`/`RS256` JWKS + local HS256), Flyway `V5` `NOBYPASSRLS` (`crickbro_app`) transaction-local RLS, truthful Flutter error/session/parser integration, and cross-stack CI exit gate.

### Stage 2 — Cricket Data & ML Intelligence (Phases 6–9)
- **Status:** **CONDITIONAL PASS** (Independent Audit: `stage2_audit_report.md`, post-remediation commit `f465f9e`, audit report commit `daeae4b`)
- **Summary:**
  - **Phase 6:** Flyway `V6` canonical expansion (`teams`, `venues`, `competitions`, `seasons`, `dataset_versions`, `ingestion_jobs`), Super Over `is_super_over`/`super_over_round` identity, and `CricsheetParser` + `HistoricalIngestionService` parity.
  - **Phase 7:** Python `ml/` pipeline (`db.py` read-only, `features.py` 12 causal point-in-time features, `splits.py` chronological match-grouped split, `evaluate.py` Stage 1 heuristic parity, `train_win_prob.py`, FastAPI `app.py` fail-closed SHA-256 artifact loading & `TEST` `INSUFFICIENT_DATA` guardrail).
  - **Phase 8:** Spring Boot `MlInferenceClient` (timeouts, single-probe half-open circuit breaker, strict probability validation), `ml_predictions` persistence, and `V8` RLS hardening (`p_ml_predictions_read`, `p_ingestion_jobs_read`).
  - **Phase 9:** Flutter honest ML source/calibration UI (`PYTHON_ML`, `HEURISTIC_FALLBACK`, `INSUFFICIENT_DATA`, `SERVICE_UNAVAILABLE`), widget tests, and `.github/workflows/ci.yml` (`91/91` backend, `10/10` Python ML, `30/30` Flutter + web build).
- **Remaining Operational Prerequisites (Not Yet Completed):**
  1. Live remote Supabase verification (`crickbro_app`, `crickbro_ml_ro`, JWKS, pooling mode).
  2. Real Cricsheet archive bulk ingestion.
  3. Real Win Probability ML model training and promotion beating Stage 1 baseline.
  4. `crickbro.ml.enabled` remains `false` until production activation requirements are met.

---

## Active Milestone (Planning)

### Stage 3 — Complete Cricket Analytics Product (Phases 10–15)
- **Status:** Planning Complete — Awaiting Human Approval
- **Scope:** Evolve CrickBro into a complete, end-to-end cricket analytics product across Match Centre & Live Scoring, Historical Cricket Explorer, Player/Team/Series Intelligence, Advanced Phase/Venue/Calibration Analytics, Grounded AI Assistant & Personalization, and Production Readiness.
