# CrickBro Stage 5 — Production Architecture & Risk Assessment

**Date:** 2026-12-15
**Scope:** End-to-end technical architecture, gap analysis, and risk register for taking CrickBro from Stage 4 (`CONDITIONAL PASS`) to production readiness.
**Evidence Basis:** Direct inspection of `backend/`, `ml/`, `frontend/`, `scripts/`, `docs/`, `.github/workflows/ci.yml`, `docker-compose.yml`, and Stage 4 verification artifacts (`16`–`21`).

---

## 1. Comprehensive 12-Domain Production Evaluation

### 1.1 Production Infrastructure & Hosting
- **Observed Repository State:**
  - `docker-compose.yml` provisions only local `postgres:16-alpine`.
  - **Zero `Dockerfile`s exist** for `backend/`, `ml/`, or `frontend/`.
  - `backend/pom.xml` produces a self-contained Spring Boot 3.4.3 executable JAR (`crickbro-backend-1.0.0-SNAPSHOT.jar`) verified to exclude `embedded-postgres`.
  - `ml/pyproject.toml` specifies `fastapi>=0.115.0` and `pydantic>=2.6.0` **without an ASGI server** (`uvicorn`/`gunicorn`).
  - `frontend/` targets **Web** (`frontend/web/`, static `flutter build web` output) and **Android** (`frontend/android/`). **No `frontend/ios/` directory exists.**
- **Recommended Production Topology (Single-Maintainer Pragmatic Stack):**
  - **Edge / CDN / WAF:** Cloudflare or managed cloud HTTPS Load Balancer terminating TLS, serving Flutter Web static assets (`build/web`) from CDN/object storage, enforcing edge rate-limits, and forwarding `X-Forwarded-For` / `X-Forwarded-Proto`.
  - **Application Tier (Private Backend Subnet):**
    - **Spring Boot Container** (Java 21 Temurin JRE, `SPRING_PROFILES_ACTIVE=supabase`, port `8080`, publicly reachable only via HTTPS LB).
    - **FastAPI ML Container** (Python 3.12, `uvicorn crickbro_ml.app:app`, port `8000`, **private internal network only — never public internet**).
    - **Shared Artifact Distribution (`registry.json` + Bundles):** Shared POSIX volume alone is **not** assumed to guarantee consistency across replicas; publication must use immutable versioned directories, atomic `temp + os.fsync + os.replace` on `registry.json`, pre-load SHA-256 verification, `CRICKBRO_REGISTRY_POLL_INTERVAL_SECONDS=1.0`, and explicit `/registry/refresh` / `/registry/rollback` convergence verification (`uvicorn --workers 1` per ML container).
  - **Managed Data & Auth Tier (External):** Managed Supabase (PostgreSQL 16 + PgBouncer + Supabase Auth JWKS/GoTrue) remains strictly **external** to the application container stack; no application-managed PostgreSQL container is used in production.

### 1.2 Supabase Production Configuration, Backups & Recovery
- **Observed State:** `application-supabase.yml` targets schema `crickbro` (`CRICKBRO_DB_SCHEMA=crickbro`), Hikari pool `maximum-pool-size: 5`, `minimum-idle: 1`, `DB_QUERY_TIMEOUT_MS=10000`, `DB_STATEMENT_TIMEOUT_MS=15000`, and `sslmode=require`.
- **Connection Pooling (`5432` vs `6543`):**
  - PgBouncer Transaction Pooling (`6543`) **requires** `?prepareThreshold=0&sslmode=require` on `SUPABASE_DB_URL` AND role-level `ALTER ROLE crickbro_app SET statement_timeout = '15s';` (`docs/SUPABASE_PREFLIGHT.md:28,35-36`).
  - Flyway migrations (`SUPABASE_MIGRATION_URL`) must target Direct/Session mode (`5432`) under the DDL owner role (`SUPABASE_MIGRATION_USERNAME`), **never** `crickbro_app` or PgBouncer transaction mode (`6543`), because Flyway advisory locks require session-level connections.
- **Backups & Disaster Recovery:**
  - Enable Supabase **Point-in-Time Recovery (PITR)** (`>= 7` days retention; explicit targets: **RPO `<= 5 minutes`**, **RTO `<= 30 minutes`**).
  - Execute pre-ingestion and pre-release logical backups (`pg_dump --schema=crickbro --format=custom`) and conduct an **isolated restore drill** into a separate verification DB validating `flyway_schema_history` (`V1`–`V10` checksums), `crickbro_app` / `crickbro_ml_ro` grants, `pg_policies`, `ENABLE` + `FORCE ROW LEVEL SECURITY`, and role-level `statement_timeout = '15s'` (`pg_db_role_setting`).
  - **Project Identity & Environment Separation:** Enforce `<project-ref>` parity across `SUPABASE_DB_URL`, `SUPABASE_MIGRATION_URL`, `SUPABASE_JWKS_URI`, `SUPABASE_JWT_ISSUER_URI`, and `SUPABASE_URL`, rejecting staging/production cross-wiring without logging secrets or credential-bearing URLs. Staging and Production live operations remain separately gated.

### 1.3 Database Migration & RLS Security
- **Observed State:** Flyway `V1`–`V10` are immutable (`10` files). `RlsAwareJpaTransactionManager` runs `SELECT set_config('app.current_user_id', ?, true)` (`is_local = true`). `scripts/supabase_preflight.sql` verifies `ENABLE` + `FORCE ROW LEVEL SECURITY` across 24 tables, zero `anon`/`authenticated`/`PUBLIC` schema/table privileges, and no `DELETE`/`TRUNCATE`/`REFERENCES`/`TRIGGER` on `V6`/`V7` tables for `crickbro_app`. Phase 23 preflight enhancements will additionally inspect `pg_policies` (`cmd`, `roles`, `USING`, `WITH CHECK`, permissive-policy detection), verify `V1`–`V10` checksums via `flyway validate` on `5432`, and require authenticated PostgREST User A/User B isolation checks.
- **Risks:**
  - `EmbeddedPostgres` 14.15 (local tests) does not replicate Supabase's `supabase_admin` / `postgres` / `authenticator` / `anon` / `authenticated` role hierarchy or PgBouncer transaction reset semantics.
  - `create-schemas: true` in `application-supabase.yml:35` will fail if Flyway runs under a non-owner user lacking `CREATE` on database. Schema `crickbro` creation and `crickbro_app`/`crickbro_ml_ro` provisioning must be scripted and verified cleanly before app startup.
  - Any Stage 5 performance index discovered in Phase 24 (`EXPLAIN ANALYZE`) must be a strictly additive `V11__stage5_query_indexes.sql` (never editing `V1`–`V10`), triggering a preflight script update if new tables are added (no new tables planned).

### 1.4 Cricsheet Ingestion & Reconciliation
- **Observed State:** `HistoricalIngestionService` enforces `MAX_ENTRIES_PER_BATCH = 250`, `MAX_ZIP_ENTRIES_INSPECTED = 500`, `MAX_JSON_BYTES = 5 MB`, `MAX_COMPRESSED_UPLOAD_BYTES = 25 MB`, `pg_advisory_xact_lock`, and `HistoricalRateLimiter` (`20` import requests / `60s`). `CricsheetReconciliationAdapter` replays every match through `MatchEngine.java`.
- **Scale & Operational Gap:**
  - Full curated Cricsheet archives (IPL ~1,100 matches + T20I ~2,500+ matches + ODI ~2,500+ matches = ~6,000+ JSON files) exceed a single `250`-entry / `25 MB` HTTP upload and would trip `20/60s` rate limits if uploaded naively in tight loops.
  - Solution for Phase 24: Build/document a deterministic chunked ingestion workflow (200-match ZIP batches respecting `20/60s` rate limit or an operator-only server-side batch ingestion runner invoking `HistoricalIngestionService` directly) with resumable job checkpoints, `dataset_versions.coverage_json` verification (`>= 99.5%` reconciled, `0` unflagged `CRITICAL_MISMATCH`), and `EXPLAIN ANALYZE` profiling on `ball_events` (expected ~1.5M–2.5M rows) and `player_matchup_stats`.

### 1.5 ML Training, Artifact Approval & Deployment
- **Observed State:**
  - `train_win_prob.py`, `train_bowling_imitation.py`, `train_bowling_outcome.py`, and `train_player_forecast.py` export library functions but **lack CLI `__main__` scripts** for reproducible operator execution against `CRICKBRO_ML_RO_DSN`.
  - Phase 18 (`18-VERIFICATION.md`) notes `MlInferenceClient` currently passes `"role": "UNKNOWN"` for bowling candidates, causing `/predict/bowling-allocation` tactical outcome candidates to fail closed (`INSUFFICIENT_DATA`) until candidate role resolution is wired or documented as imitation-only.
  - `ModelRegistrySyncService` checks `CacheManager` (`@Autowired(required=false)`), though `@EnableCaching` is not currently active in Spring Boot.
- **Governance:**
  - `crickbro.ml.enabled=false`, `CRICKBRO_ML_ENABLED=false`, and `CRICKBRO_TOURNAMENT_SIM_ENABLED=false` remain off by default across all training, staging, and initial deployment steps.
  - Real-data training uses `crickbro_ml_ro` (blocked from `PRIVATE` matches by RLS), extracts only `RECONCILED` records, validates against Phase 17/18/19 statistical gates (`95%` bootstrap CI `> 0`, `ECE <= 0.05`, Test `HEURISTIC_ONLY` unless passing), generates SHA-256 checksums, and requires a signed human `PromotionApproval` artifact before registering in `registry.json` with `promoted: true`.

### 1.6 Spring Boot & FastAPI Deployment
- **Observed State:**
  - `MlInferenceClient` connects to `crickbro.ml.base-url` (`1000ms` connect, `2000ms` read, circuit breaker `3` failures / `30s` cooldown) and orchestrates rollback across `crickbro.ml.replica-base-urls` (`4000ms` convergence timeout).
  - **Multi-Replica Convergence Risk:** Static `replica-base-urls` does not auto-discover ephemeral container IPs in auto-scaling orchestrators (ECS/Cloud Run/K8s). In production, either run FastAPI as a pinned internal deployment with stable per-replica service DNS (e.g., K8s StatefulSet headless DNS) OR rely on the shared `registry.json` volume + `1.0s` `CRICKBRO_REGISTRY_POLL_INTERVAL_SECONDS` plus a single internal service endpoint (`POST /registry/refresh` & `POST /registry/rollback`), ensuring `ModelRegistrySyncService` reconciles `< 5s` convergence accurately.
  - **Spring Boot Multi-Replica Risk:** `HistoricalRateLimiter` and `CricketDataCacheService` are JVM-local. Scaling Spring Boot > 1 replica multiplies CricketData.org API calls (`live-refresh-ms: 30000`) and divides per-IP rate-limit accuracy unless centralized (edge WAF/gateway + Redis or pinned single active poller).

### 1.7 Flutter Production Builds
- **Observed State:**
  - Platforms present: **Android** and **Web** (`frontend/ios/` absent).
  - `ApiConfig.fromEnvironment()` (`frontend/lib/core/config/api_config.dart:33-44`) falls back to `http://localhost:8080` (Web) or `http://10.0.2.2:8080` (Android) if `--dart-define=CRICKBRO_API_BASE_URL` is omitted.
  - `frontend/android/app/build.gradle.kts` reads `frontend/android/key.properties` conditionally; `key.properties` does not exist yet.
- **Production Requirements:**
  - CI/CD release builds must fail if `CRICKBRO_API_BASE_URL`, `SUPABASE_URL`, or `SUPABASE_ANON_KEY` are empty or non-`https://` in release mode, enforced via **runtime `kReleaseMode` validation** (not `assert`, which is stripped in release builds) while preserving debug/test defaults.
  - Android requires a dedicated release keystore (`key.properties` injected securely in CI, never committed), `network_security_config.xml` (`cleartextTrafficPermitted="false"`), and `flutter build appbundle --release` / `apk --release` verification.
  - Web requires `flutter build web --release`, strict CORS allowlist (`CRICKBRO_CORS_ORIGINS` without `*`/`localhost`), and CSP headers at the CDN/reverse proxy.

### 1.8 Authentication, Authorization & Secrets Management
- **Observed State:** `SecurityConfig.java` validates Supabase `ES256`/`RS256` JWKS (`3s`/`5s` timeouts, `kid` refresh), exact `iss`, `aud=authenticated`, UUID `sub`, and blocks `HS256` in `supabase`/`prod`. Operator endpoints require `app_metadata.role == 'admin'`. `CRICKBRO_SWAGGER_ENABLED` defaults to `false` in `application-supabase.yml`.
- **Gap & Remediation:**
  - **Proxy Header Trust (`server.forward-headers-strategy`):** Currently `none` (`application.yml:3`). Must be set to `framework` with explicit `CRICKBRO_TRUSTED_PROXY_CIDRS` / `server.tomcat.remoteip.internal-proxies` (never an unrestricted regex) so `X-Forwarded-For` / `X-Forwarded-Proto` are accepted only from trusted LB/proxy hops and spoofed headers from untrusted sources are ignored.
  - **Secret Inventory:** Manage all secrets via Cloud Secret Manager / GitHub Encrypted Secrets / platform env injection (never `.env` baked into images): `SUPABASE_DB_PASSWORD`, `SUPABASE_MIGRATION_PASSWORD`, `CRICKBRO_ML_RO_DSN`, `CRICKET_API_KEY`, `CRICKBRO_TOURNAMENT_SIM_AUTH_TOKEN`, `CRICKBRO_REGISTRY_ADMIN_TOKEN`, `ANDROID_KEYSTORE_*`.

### 1.9 Monitoring, Logging, Alerting & Incident Response
- **Observed State:** `X-Correlation-Id` flows from `RequestCorrelationFilter` -> SLF4J MDC -> `MlInferenceClient` -> FastAPI -> response headers & `ApiErrorResponse`. `/actuator/health` exposes `health,info` with `probes.enabled: true` and `show-details: never`.
- **Production Requirements:**
  - Add JSON structured logging for log aggregation (Loki/CloudWatch/Datadog) preserving `correlationId` without leaking JWTs, DB URLs, or filesystem paths.
  - Expose Prometheus metrics (`/actuator/prometheus` on internal management port or authenticated/VPC-only endpoint) + FastAPI metrics covering: HTTP 4xx/5xx latency, HikariCP active/pending connections, `MlInferenceClient` circuit-breaker open state, `HistoricalIngestionService` `CRITICAL_MISMATCH` counts, `PSI > 0.20` drift events, and CricAPI `hitsToday`/`hitsLimit`.
  - Document Severity 1–3 incident runbooks (DB pool saturation, JWKS outage, ML circuit open, PSI drift alert, CricAPI quota exhaustion).

### 1.10 Load Testing, Availability & Disaster Recovery
- **Observed State:** No load tests (`k6`/`Locust`/`JMeter`) or production-scale `EXPLAIN ANALYZE` timings exist. `application-supabase.yml` sets Hikari `maximum-pool-size: 5`, which prevents exhausting Supabase free/micro connection slots, but limits concurrent blocking DB queries under load (`5` threads × `10s` query timeout).
- **Stage 5 Targets:**
  - Run k6 load suites on staging populated with full Phase 24 Cricsheet data (`1.5M+` `ball_events`).
  - Verify `p95 < 500ms` for cached discovery/match reads, `p95 < 1500ms` for complex historical/matchup SQL queries, `0` Hikari connection timeouts under target concurrency, graceful `429` under burst traffic, and zero cascading failures when FastAPI ML is killed (`crickbro.ml.enabled=true` circuit breaker -> Stage 1 fallback).

### 1.11 Rollback & Release Management
- **Observed State:** `< 5s` ML rollback tested in-process (`84.90 ms` Python / `53 ms` Spring). Application rollback relies on redeploying prior image + setting `CRICKBRO_ML_ENABLED=false`.
- **Production Requirements:**
  - Immutable semantic/git-SHA container image tags (`ghcr.io/...:sha-<commit>`); never `:latest`.
  - Three independent rollback tiers tested in staging (Phase 27):
    1. **Tier 1 — ML Instant Kill-Switch / Slot Rollback (`< 5s`):** `POST /api/intelligence/ml/rollback` or `CRICKBRO_ML_ENABLED=false` (reverts to authoritative Stage 1 heuristics with zero downtime).
    2. **Tier 2 — Application Container Rollback (`< 3 min`):** Traffic shift / container redeploy to previous SHA tag.
    3. **Tier 3 — Database Recovery (RPO `< 5 min` with PITR):** Additive-only Flyway policy (`V1`–`V10` immutable) + verified PITR/`pg_dump` restore.

### 1.12 Cost & Operational Complexity
- **Observed Quantitative Risks:**
  1. **CricketData.org Quota Exhaustion (`application.yml:75` vs `docs/EXTERNAL_SERVICES.md:11`):** `live-refresh-ms: 30000` polls `getLiveMatches` + `getRecentMatches` every 30 seconds (`5,760` hits/day + `288` upcoming = `6,048` hits/day minimum, excluding per-match calls), whereas the free tier is **`100 hits/day`**. Running 24/7 on free tier will exhaust quota within ~30 minutes. **Mitigation:** Production polling defaults to **disabled** (`CRICKET_API_POLLING_ENABLED=false`) unless an explicit daily quota budget with reserve capacity is configured, outbound requests (including retries/failures) are counted, quota unavailability fails closed for polling, and multi-replica deployments designate at most a single poller.
  2. **Supabase Database Tier & Storage:** Full IPL+T20I+ODI `ball_events` + indexes + `ml_predictions` + PITR requires **Supabase Pro** (baseline ~\$25/mo + PITR add-on ~\$100/mo or scheduled `pg_dump` to encrypted object storage if PITR add-on cost is deferred, though PITR is strongly recommended for production RPO). Free tier (`500 MB` DB, pauses after 7 days inactivity, no PITR) is **unsuitable for production**.
  3. **Compute Footprint (Lean & Cost-Effective):** Keep initial production lean (1–2 Spring Boot containers 1 vCPU/1–2 GB RAM, 1–2 FastAPI containers 1 vCPU/1–2 GB RAM, CDN static hosting for Flutter Web, managed Supabase) — avoiding unnecessary Kubernetes complexity unless multi-region scale demands it.

---

## 2. Stage 5 Master Risk Register

| ID | Risk Description | Likelihood | Impact | Severity | Mitigation & Owning Phase |
|---|---|---|---|---|---|
| **R5-01** | **Proxy `remoteAddr` collapse / header spoofing:** `server.forward-headers-strategy: none` collapses client IPs; unrestricted regex allows spoofing | High | High | **CRITICAL** | Configure `CRICKBRO_FORWARD_HEADERS_STRATEGY=framework` with explicit trusted proxy CIDRs only (no unrestricted regex) in Phase 22 & verify in Phase 26 |
| **R5-02** | **CricAPI `100 hits/day` exhaustion:** `live-refresh-ms=30000` (`6,048+` hits/day) exhausts free-tier quota in < 30 min | High | High | **CRITICAL** | Default production polling to disabled (`CRICKET_API_POLLING_ENABLED=false`), enforce hard daily ceiling + reserve + single-poller leadership + fail-closed quota guard in Phase 22 & alert in Phase 26 |
| **R5-03** | **Live Supabase PgBouncer `6543` / RLS mismatch:** Prepared statements or `statement_timeout` or `crickbro_app` grants fail in live Supabase vs `EmbeddedPostgres` | Medium | Critical | **CRITICAL** | Execute `supabase_preflight.ps1 -ExecuteSql`, live Flyway `5432` vs runtime `6543` (`prepareThreshold=0`), and User A/B isolation in Phase 23 |
| **R5-04** | **Missing ASGI server & training CLIs in `ml/`:** `ml/pyproject.toml` lacks `uvicorn`; `train_*.py` lack CLI entrypoints | High | High | **HIGH** | Add `uvicorn` + `ml` Dockerfile in Phase 22; add deterministic CLI training runners in Phase 25 |
| **R5-05** | **Full Cricsheet ingestion batch/rate-limit bottleneck:** `250`-entry / `25MB` / `20/60s` limits slow or stall ~6,000-match IPL+T20I+ODI load | High | Medium | **HIGH** | Implement/verify resumable chunked operator ingestion workflow + progress tracking in Phase 24 |
| **R5-06** | **Full-archive query latency on `ball_events` (1.5M+ rows):** Complex matchup/phase/venue queries exceed `10s` `DB_QUERY_TIMEOUT_MS` | Medium | High | **HIGH** | Run `EXPLAIN ANALYZE` post-ingestion in Phase 24; optimize/add additive `V11` index only if proven needed |
| **R5-07** | **Distributed FastAPI rollback / Spring `CacheManager` gap:** Static `replica-base-urls` in dynamic hosting or missing `@EnableCaching` breaks multi-node sync | Medium | High | **HIGH** | Verify shared `registry.json` polling + stable internal service addressing & Spring cache behavior in Phases 22 & 27 |
| **R5-08** | **Multi-replica JVM rate-limit & CricAPI polling multiplication:** Scaling Spring Boot > 1 replica multiplies CricAPI calls and bypasses per-JVM rate limits | Medium | Medium | **MEDIUM** | Enforce gateway/edge rate limiting (Cloudflare/Nginx/Redis) & single-poller or shared cache strategy in Phase 26 |
| **R5-09** | **Bowling outcome `UNKNOWN` candidate role (`18-VERIFICATION.md`):** Spring `MlInferenceClient` sends `"role": "UNKNOWN"`, causing bowling outcome fail-closed `INSUFFICIENT_DATA` | High | Low | **MEDIUM** | Keep fail-closed (`INSUFFICIENT_DATA`) by design or wire empirical role inference in Phase 25 without guessing |
| **R5-10** | **Flutter release misconfiguration / missing keystore:** Missing `key.properties` or fallback to `localhost:8080` in release build | Medium | High | **HIGH** | Enforce release `--dart-define` validation, Android keystore CI injection, and `network_security_config.xml` in Phases 22 & 26 |
| **R5-11** | **Unapproved ML activation:** Enabling `crickbro.ml.enabled=true` before real-data holdout gates & checksum sign-off | Low | Critical | **CRITICAL** | Enforce fail-closed defaults (`false`) + Phase 25 `PromotionApproval` + Phase 28 explicit Go/No-Go gate |
