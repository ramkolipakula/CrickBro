# Plan 15-02 Verification — Observability, Reliability & Operational Health

**Date:** 2026-12-14  
**Baseline HEAD:** `94fb93d` (`Phase 14 done`)  
**Status:** **LOCAL VERIFICATION PASS** *(Live Production / Remote Supabase: **NOT RUN / PENDING**)*

---

## 1. Files Created / Modified
- `backend/src/main/java/com/crickbro/api/dto/ApiErrorResponse.java` (modified — added optional `correlationId` field with backwards-compatible 6-arg constructor)
- `backend/src/main/java/com/crickbro/api/GlobalExceptionHandler.java` (modified — populated `correlationId` from SLF4J `MDC` on error responses)
- `backend/src/main/java/com/crickbro/intelligence/MlInferenceClient.java` (modified — propagated `X-Correlation-Id` from `MDC` to `/predict/win-probability` and added `probeHealth()` for `/health`)
- `backend/src/main/java/com/crickbro/intelligence/MlHealthIndicator.java` (new — Actuator `HealthIndicator` `"ml"` reporting `UP` `mode=HEURISTIC_ONLY` when `crickbro.ml.enabled=false`, and probing `/health` + circuit state when enabled without exposing internal URLs/credentials)
- `backend/src/main/java/com/crickbro/historical/HistoricalRateLimiter.java` (modified — added bounded `aiChatStore` (`MAX_AI_CHAT_KEYS=4096`, default `30` req/`60s`) with `checkAiChatAllowed(...)`)
- `backend/src/main/java/com/crickbro/ai/AiCompanionController.java` (modified — enforced `checkAiChatAllowed` on `POST /api/ai/chat`)
- `ml/src/crickbro_ml/app.py` (modified — added `correlation_id_middleware` validating `^[A-Za-z0-9._:-]{1,128}$`, generating UUID fallback, logging structured request completion, and echoing `X-Correlation-Id`)
- `ml/tests/test_inference_api.py` (modified — added `test_health_and_correlation_id_validation`)
- `frontend/lib/core/network/api_client.dart` (modified — added `ApiException.retryAfter`, `ApiClient.parseRetryAfter(...)` supporting integer seconds & HTTP-date formats, and user-facing `429` retry messaging)
- `frontend/test/api_client_observability_test.dart` (new — 3 unit tests for `429` `Retry-After` parsing & malformed/missing header safety)
- `backend/src/test/java/com/crickbro/observability/ObservabilityAndRateLimitTest.java` (new — 4 tests for correlation-ID validation/propagation/error JSON, `/actuator/health`, `MlHealthIndicator`, and AI chat rate limiting)
- `docs/DEPLOYMENT_RUNBOOK.md` (new — operational runbook covering health/readiness, env config, correlation-ID triage, single-instance rate-limit scope, ML-disabled operation, backup/recovery, and rollback)

---

## 2. Automated Verification Results

| Suite | Command | Passed | Failed | Skipped | Exit Code |
|---|---|---:|---:|---:|---:|
| Focused Backend `15-02` | `cd backend; .\mvnw.cmd test "-Dtest=ObservabilityAndRateLimitTest"` | 4 | 0 | 0 | 0 |
| Full Backend Clean Verify | `cd backend; .\mvnw.cmd clean verify` | 157 | 0 | 0 | 0 |
| Python ML Regression | `cd ml; py -m pytest -v` | 11 | 0 | 0 | 0 |
| Focused Flutter `15-02` | `cd frontend; C:\src\flutter\bin\flutter.bat test --no-pub test/api_client_observability_test.dart` | 3 | 0 | 0 | 0 |
| Flutter Analyze | `cd frontend; C:\src\flutter\bin\flutter.bat analyze --no-fatal-infos --no-fatal-warnings --no-pub` | - | 0 errors | - | 0 |
| Full Flutter Test Suite + Coverage | `cd frontend; C:\src\flutter\bin\flutter.bat test --coverage --no-pub` | 91 | 0 | 0 | 0 |
| Flutter Web Build | `cd frontend; C:\src\flutter\bin\flutter.bat build web --no-pub` | - | 0 | - | 0 |
| Git Diff Hygiene | `git diff --check` | - | 0 | - | 0 |

---

## 3. Preserved Invariants & Limitations
- `MatchEngine` (`backend/src/main/java/com/crickbro/domain/`): **0 modifications**.
- Flyway migrations `V1`–`V10`: **0 modifications**.
- `crickbro.ml.enabled`: remains **`false`**.
- **Single-instance rate-limiter limitation:** `HistoricalRateLimiter` stores sliding-window counters in bounded in-memory JVM LRU maps; multi-replica deployments require gateway/Redis rate limiting.
- **Live Supabase / production deployment:** Not executed in this session (`15-03` & `15-04` not started).


## Post-Review Remediation (2026-12-14)
- **HistoricalRateLimiter (`HistoricalRateLimiter.java`):** Replaced LRU eviction (`LinkedHashMap` `removeEldestEntry`) with a bounded `HashMap` up to `maxKeys` plus a shared `overflowBucket` for new identities once capacity is reached, preventing identity-churn eviction of active users' buckets while preserving bounded memory, sliding-window semantics, and `synchronized` thread safety.
- **Flutter Retry-After (`api_client.dart`):** Capped `parseRetryAfter` at `maxRetryAfter` (15 minutes) for both integer seconds and HTTP-date headers.
- **Tests Added:**
  - `ObservabilityAndRateLimitTest.java`: Added concurrency test (`aiChatRateLimiterIsThreadSafeUnderConcurrentRequests`), >4096-key identity churn & overflow test (`aiChatRateLimiterDoesNotEvictActiveUserOnIdentityChurnAndBoundsOverflow`), and `MlHealthIndicator` open-circuit `DOWN` test.
  - `api_client_observability_test.dart`: Added past HTTP-date (`Duration.zero`) and excessively large `Retry-After` capping tests.
- **Verification:**
  - `ObservabilityAndRateLimitTest`: 6/6 passed (exit code 0)
  - `flutter test test/api_client_observability_test.dart`: 4/4 passed (exit code 0)
  - `flutter test`: 92/92 passed (exit code 0)
  - `git diff --check`: exit code 0
