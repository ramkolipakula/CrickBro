# CrickBro Deployment & Operations Runbook

## 1. Local Verification vs. Live Production Verification
- **Local verification** (`mvnw clean verify`, `pytest -v`, `flutter test`) runs against `EmbeddedPostgres`, `MockClient`, and `TestClient`.
- **Production verification** requires executing `scripts/supabase_preflight.ps1 -ExecuteSql` against the live Supabase project and probing live `/actuator/health` and `/health` endpoints after deployment.

## 2. Health & Readiness Endpoints
- **Spring Boot Actuator:**
  - `GET /actuator/health` — Returns `200 UP` with `db` and `ml` components (`management.endpoint.health.show-details: never`).
  - `GET /actuator/health/readiness` & `GET /actuator/health/liveness` — Kubernetes/container probes (`probes.enabled: true`).
  - When `crickbro.ml.enabled=false`, the `ml` component reports `UP` with `mlEnabled: false, mode: HEURISTIC_ONLY` so core readiness is unaffected.
  - When `crickbro.ml.enabled=true`, `MlHealthIndicator` probes `{crickbro.ml.base-url}/health` and reports `DOWN` if unreachable or circuit-open (never exposing internal URLs or credentials).
- **Python FastAPI ML Service:**
  - `GET /health` — Returns `{"status": "ok", "model_loaded": bool, "model_version": str|null, "promoted": bool}`.

## 3. Configuration Matrix
- **Backend (`SPRING_PROFILES_ACTIVE=supabase`):**
  - `SUPABASE_DB_URL`, `SUPABASE_DB_USERNAME` (`crickbro_app`), `SUPABASE_DB_PASSWORD`
  - `SUPABASE_JWKS_URI`, `SUPABASE_JWT_ISSUER_URI`, `CRICKBRO_CORS_ORIGINS`
  - `DB_QUERY_TIMEOUT_MS` (`10000`, bounds `1000..60000`), `DB_STATEMENT_TIMEOUT_MS` (`15000`, bounds `1000..60000`)
  - `CRICKBRO_ML_ENABLED=false` (default), `CRICKBRO_SWAGGER_ENABLED=false`
- **Python ML:** `CRICKBRO_WP_ARTIFACT`, `CRICKBRO_WP_SHA256` (fail-closed checksum verification).
- **Flutter Web/Mobile:** `--dart-define=CRICKBRO_API_BASE_URL=...`, `SUPABASE_URL`, `SUPABASE_ANON_KEY`.

## 4. Correlation ID Troubleshooting (`X-Correlation-Id`)
1. `RequestCorrelationFilter` validates incoming `X-Correlation-Id` (`^[A-Za-z0-9._:-]{1,128}$`) or generates a UUID, binds it to SLF4J MDC (`correlationId`), and echoes `X-Correlation-Id` on the HTTP response.
2. `GlobalExceptionHandler` includes `correlationId` in `ApiErrorResponse` JSON bodies (`400`/`401`/`403`/`404`/`429`/`500`).
3. `MlInferenceClient` forwards `X-Correlation-Id` to Python FastAPI `app.py`, which echoes `X-Correlation-Id` and logs `method=... path=... status=... duration_ms=... correlation_id=...`.
4. **Incident triage:** Take `correlationId` from the user's error payload or `X-Correlation-Id` response header and grep both Spring Boot and FastAPI logs for that exact ID.

## 5. Rate Limiting (`429 Too Many Requests`)
- `HistoricalRateLimiter` enforces sliding-window quotas on:
  - Historical imports (`importMaxRequests: 20` / `60s`)
  - Historical/discovery/analytics browsing (`browseMaxRequests: 120` / `60s`)
  - AI companion chat (`aiChatMaxRequests: 30` / `60s` on `POST /api/ai/chat`)
- **Single-instance limitation:** Counters are stored in bounded in-memory JVM LRU maps (`2048`/`4096` keys). In multi-replica deployments, enforce distributed rate limits at the API gateway / reverse proxy layer as well.
- Flutter `ApiClient` parses `Retry-After` (integer seconds or HTTP-date) on `429` responses and surfaces retry guidance without crashing on missing/malformed headers.

## 6. Backup, Recovery & Rollback
- **Database:** Use Supabase PITR or `pg_dump` before any schema/archive operation. `V1`–`V10` migrations are additive and immutable.
- **Application rollback:** Redeploy previous container/JAR; set `CRICKBRO_ML_ENABLED=false` to immediately revert intelligence endpoints to `HEURISTIC_ONLY`.
- **Stage 2 → Stage 3 ML Promotion Gate:** Keep `crickbro.ml.enabled=false` until: (1) real Cricsheet archive is ingested, (2) `train_win_prob.py` beats Stage 1 heuristic on Brier/log-loss/ECE, (3) `CRICKBRO_WP_SHA256` is verified, and (4) `MlHealthIndicator` reports `UP`.
