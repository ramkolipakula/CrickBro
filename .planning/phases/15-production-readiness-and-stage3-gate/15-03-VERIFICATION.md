# Phase 15-03: Cross-Stack Release Candidate Verification

**Date:** 2026-12-14  
**Scope:** Cross-stack Release Candidate verification (Backend, Python ML, Flutter Web/Mobile, CI Parity, Security/RLS, Deployment Runbook)  
**Environment:** Local (`EmbeddedPostgres` 14.15, `MockClient`, FastAPI `TestClient`) — **Live Supabase NOT executed**

---

## 1. Cross-Stack Verification Commands & Results

| Stack | Command | Result | Exit Code | Notes |
|---|---|---|---|---|
| **Backend** | `cd backend; .\mvnw.cmd clean verify` | **159/159 passed** (0 failures, 0 errors, 0 skipped) | `0` | Includes unit, integration, `V1`–`V10` Flyway + `NOBYPASSRLS` tests, JaCoCo report (`313` classes) |
| **Python ML** | `cd ml; py -m pytest -v` | **11/11 passed** (14 third-party deprecation warnings) | `0` | Leakage (`test_leakage.py`), thresholds (`test_training_thresholds.py`), API & correlation ID (`test_inference_api.py`) |
| **Flutter Analyze** | `cd frontend; flutter analyze --no-fatal-infos --no-fatal-warnings --no-pub` | **81 info-level lints**, 0 errors | `0` | Pre-existing `deprecated_member_use` (`package:flutter/material.dart`) & `no_leading_underscores_for_local_identifiers` |
| **Flutter Tests** | `cd frontend; flutter test --coverage --no-pub` | **92/92 passed**, LCOV generated | `0` | `frontend/coverage/lcov.info` |
| **Flutter Web Build** | `cd frontend; flutter build web --no-pub` | **Built `build\web`** | `0` | Wasm dry-run warnings from `flutter_secure_storage_web` (`dart:html` / `dart:js_util`) |
| **Git Hygiene** | `git diff --check` | **Clean** | `0` | No whitespace or conflict markers |

---

## 2. CI Workflow Parity (`.github/workflows/ci.yml`)
- **`ml` job:** `pytest -v` in `ml/` — **matches** local `py -m pytest -v`.
- **`backend` job:** `./mvnw clean verify` in `backend/` — **matches** local `.\mvnw.cmd clean verify`.
- **`frontend` job:** `flutter analyze --no-fatal-infos --no-fatal-warnings --no-pub`, `flutter test --coverage --no-pub`, `flutter build web --no-pub` in `frontend/` — **matches** all three local Flutter commands.
- *Note:* `.github/workflows/ci.yml` still has workflow `name: CrickBro Stage 2 CI` (cosmetic only; job definitions are Stage 3 complete).

---

## 3. Integrity, Security & Configuration Checks
- **Migration Integrity (`V1`–`V10`):** `git status --short -- backend/src/main/resources/db/migration` returned empty — `V1`–`V10` are **unchanged**.
- **MatchEngine Integrity:** `git status --short -- backend/src/main/java/com/crickbro/domain/MatchEngine.java` returned empty — `MatchEngine.java` is **unchanged**.
- **ML Disabled (`crickbro.ml.enabled=false`):** Verified `false` by default in `application.yml` and `application-supabase.yml` (`CRICKBRO_ML_ENABLED:false`). `MlHealthIndicator` reports `UP` with `mlEnabled=false, mode=HEURISTIC_ONLY`.
- **Security, Auth, RLS & Rate Limiting:**
  - `ProductionSecurityPreflightTest` & `HistoricalIngestionHardeningTest` verify fail-closed `401`/`403` operator auth, `NOBYPASSRLS` isolation across `V1`–`V10`, and `M-04` public/private/noncanonical/manual isolation.
  - `HistoricalRateLimiter` uses bounded `HashMap` + shared `overflowBucket` (2048 import / 4096 browse / 4096 AI chat keys), `synchronized` thread safety, and `GlobalExceptionHandler` returns `429` with `Retry-After` and `correlationId`.
  - `RequestCorrelationFilter` (`HIGHEST_PRECEDENCE`) + `MlInferenceClient` + Python `correlation_id_middleware` propagate and sanitize `X-Correlation-Id`.
- **Cross-Stack API Contract:** Backend `ApiErrorResponse` (`correlationId`), `429` `Retry-After` parsing in Flutter `ApiClient` (capped at 15 minutes), and `/predict/win-probability` + `/health` schemas in Python FastAPI align.
- **Deployment Runbook (`docs/DEPLOYMENT_RUNBOOK.md`):** Complete for local vs. production verification, `/actuator/health` & `/health`, `supabase` profile env vars, correlation ID triage, rate limiting, and rollback.

---

## 4. Remaining Blockers & Unverified Live/Production Requirements
1. **Live Supabase Execution:** `scripts/supabase_preflight.ps1 -ExecuteSql` has **not** been executed against a live Supabase instance (all DB/RLS tests ran against `EmbeddedPostgres` 14.15).
2. **Bulk Cricsheet Archive Benchmark:** `EXPLAIN ANALYZE` and bulk ingestion throughput on production-scale Cricsheet archives remain unverified against live Supabase.
3. **Stage 2 → Stage 3 ML Promotion Gate:** `crickbro.ml.enabled` remains `false` until real Cricsheet data is ingested and `train_win_prob.py` beats Stage 1 heuristics with verified `CRICKBRO_WP_SHA256`.
4. **Single-Instance Rate Limiter:** `HistoricalRateLimiter` is JVM-local; multi-replica deployments require gateway/Redis rate limiting.
