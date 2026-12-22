# CrickBro Stage 5 — Production Readiness Planning Summary

**Milestone:** `Stage 5 — Production Readiness, Infrastructure, Real-Data Activation & Release Governance` (`v5.0`)
**Date:** 2026-12-15
**Baseline:** Stage 4 (`v4.0`, Phases 16–21) — **DEVELOPMENT COMPLETE — CONDITIONAL PASS** (`.planning/phases/21-stage4-cross-stack-verification-and-exit-gate/21-VERIFICATION.md`)
**Planning Status:** Complete Planning & Architecture Blueprint Only — Zero code, migrations, datasets, model artifacts, live Supabase, or deployment changes made.

---

## 1. Purpose & Baseline Evidence

Stage 4 (`Phases 16–21`) completed software development and local verification (`191/191` Spring Boot `mvnw clean verify` on `EmbeddedPostgres` 14.15, `76/76` Python ML `pytest`, `103/103` Flutter widget/unit tests + `flutter build web`, `0` diff on `MatchEngine.java` and `V1`–`V10`, and `crickbro.ml.enabled=false`).

Stage 5 bridges the gap between **development-complete on local mocks/`EmbeddedPostgres`** and **verified production readiness** without altering deterministic cricket domain rules (`MatchEngine.java`) or breaking immutable `V1`–`V10` history.

### Existing Infrastructure Already Present (Do Not Duplicate)
- **Database & RLS Contracts:** Flyway `V1`–`V10` (`backend/src/main/resources/db/migration/`), `RlsAwareJpaTransactionManager`, `application-supabase.yml`, `docs/SUPABASE_PREFLIGHT.md`, `docs/SECURITY_DB_SETUP.md`, `scripts/supabase_preflight.ps1`, and read-only `scripts/supabase_preflight.sql` (verifying 24 `ENABLE` + `FORCE ROW LEVEL SECURITY` tables, `crickbro_app` `NOBYPASSRLS`, `crickbro_ml_ro` read-only privileges, and `anon`/`authenticated`/`PUBLIC` lockdown).
- **Security & Auth:** `SecurityConfig.java` (`ES256`/`RS256` JWKS with `kid` rotation, strict `iss`/`aud=authenticated`/`UUID sub`, HS256 blocked in `supabase`/`prod`), `HistoricalIngestionAuthorizationService` (`app_metadata.role == 'admin'`), and `HistoricalRateLimiter` (instance-local sliding windows).
- **Observability & Operations:** `RequestCorrelationFilter` (`X-Correlation-Id` MDC + propagation to FastAPI), `MlHealthIndicator` (`/actuator/health`, liveness/readiness probes with `show-details: never`), `docs/DEPLOYMENT_RUNBOOK.md`, and `.github/workflows/ci.yml`.
- **Packaging & Local DB:** `backend/pom.xml` (excludes `embedded-postgres` from boot JAR; `jdk17-fallback` profile), `docker-compose.yml` (`postgres:16-alpine` local DB), `frontend/android/app/build.gradle.kts` (optional `key.properties` signing hook) and `AndroidManifest.xml` (`INTERNET` permission).
- **ML Governance & Fail-Closed Guardrails:** Multi-slot `ModelRegistry` (`ml/src/crickbro_ml/registry.py`), SHA-256 verification, `drift.py` (`N >= 100` PSI alerts), `ModelRegistrySyncService` (`< 5s` rollback orchestration), `MlInferenceClient` circuit breaker, and disabled-by-default flags (`crickbro.ml.enabled=false`, `CRICKBRO_ML_ENABLED=false`, `CRICKBRO_TOURNAMENT_SIM_ENABLED=false`).

### Critical Gaps Identified for Stage 5
1. **No Production Containerization or Hosting Manifests:** No `Dockerfile`s exist for `backend/`, `ml/`, or `frontend/`; `docker-compose.yml` covers local `postgres:16-alpine` only; `ml/pyproject.toml` lacks an ASGI server (`uvicorn`/`gunicorn`).
2. **Proxy & Multi-Replica Blind Spots:** `application.yml` defaults `server.forward-headers-strategy` to `none` (breaking client IP rate-limiting behind a reverse proxy); `HistoricalRateLimiter` and `CricketDataCacheService` are JVM-local (multiplying CricAPI calls and bypassing per-IP limits across replicas); `ModelRegistrySyncService` injects `CacheManager` (`@Autowired(required=false)`) without `@EnableCaching`.
3. **No Live Supabase, Backup/Restore, or Scale Benchmark Evidence:** `scripts/supabase_preflight.ps1 -ExecuteSql` has never run against live Supabase/PgBouncer (`6543`); no PITR/restore drill or `EXPLAIN ANALYZE` benchmark exists.
4. **No Real Bulk Cricsheet Data or Real ML Models:** Real IPL+T20I+ODI archives have not been ingested (`HistoricalIngestionService` caps HTTP batch uploads at `250` entries / `25 MB`), and `train_*.py` trainers lack CLI `__main__` runners for reproducible operator execution.
5. **No Android Signing Keystore, No iOS Directory, No Monitoring Stack:** `frontend/ios/` does not exist (Stage 5 targets Flutter Web + Android); `frontend/android/key.properties` does not exist; `/actuator/prometheus` and structured JSON logging are not configured.

---

## 2. Stage 5 Phase Map (Phases 22–28)

| Phase | Title | Focus | Primary Dependencies | Plan Document |
|---|---|---|---|---|
| **22** | Production Architecture and Infrastructure | Hosting topology, Dockerfiles, `uvicorn`, proxy/LB headers, secrets architecture, cost model, CI/CD release pipeline | Stage 4 (`21-VERIFICATION.md`) | [22-01-PLAN.md](file:///d:/CrickBro/.planning/phases/22-production-architecture-and-infrastructure/22-01-PLAN.md) |
| **23** | Supabase Production Readiness and Security | Live Supabase provisioning (`crickbro_app`, `crickbro_ml_ro`), `V1`–`V10` apply, preflight execution, PgBouncer `6543` pooling, cross-user RLS & PITR backup/restore drill | Phase 22 | [23-01-PLAN.md](file:///d:/CrickBro/.planning/phases/23-supabase-production-readiness-and-security/23-01-PLAN.md) |
| **24** | Real Cricsheet Ingestion and Reconciliation | Curated IPL + T20I + ODI bulk ingestion, `>= 99.5%` `MatchEngine` reconciliation, zero unflagged `CRITICAL_MISMATCH`, quarantine audit, `EXPLAIN ANALYZE` | Phase 23 | [24-01-PLAN.md](file:///d:/CrickBro/.planning/phases/24-real-cricsheet-ingestion-and-reconciliation/24-01-PLAN.md) |
| **25** | Real-Data ML Training and Promotion | Reproducible CLI training on `RECONCILED` data, independent validation (`95%` CI > 0, `ECE <= 0.05`), explicit `PromotionApproval`, registry bundling | Phase 24 | [25-01-PLAN.md](file:///d:/CrickBro/.planning/phases/25-real-data-ml-training-and-promotion/25-01-PLAN.md) |
| **26** | Production Security, Performance and Resilience | Gateway/Redis rate limiting, CricAPI quota protection, structured logging & Prometheus alerting, Flutter release hardening, security audit & k6 load tests | Phases 22, 23, 24 *(ML load/rollback gates on Phase 25)* | [26-01-PLAN.md](file:///d:/CrickBro/.planning/phases/26-production-security-performance-and-resilience/26-01-PLAN.md) |
| **27** | Staging Deployment and Operational Acceptance | Full staging deployment, Flutter Web + signed Android validation, `< 5s` distributed ML rollback & container rollback drills, full-data restore drill | Phases 25, 26 | [27-01-PLAN.md](file:///d:/CrickBro/.planning/phases/27-staging-deployment-and-operational-acceptance/27-01-PLAN.md) |
| **28** | Production Release Readiness and Go/No-Go | 10-gate evidence audit, explicit Go/No-Go sign-off, ML activation decision (`crickbro.ml.enabled` stays `false` until approved), production cutover & post-cutover smoke | Phase 27 | [28-01-PLAN.md](file:///d:/CrickBro/.planning/phases/28-production-release-readiness-and-go-no-go/28-01-PLAN.md) |

---

## 3. Dependency Graph

```text
Stage 4 Exit Gate (21-VERIFICATION.md — CONDITIONAL PASS, ML disabled)
  │
  ▼
Phase 22: Production Architecture & Infrastructure
  │  (Hosting topology, Dockerfiles, reverse-proxy headers, secrets vault, cost/quota design)
  ▼
Phase 23: Supabase Production Readiness & Security
  │  (Live role provisioning, V1–V10 migration, preflight pass, RLS isolation, PITR backup/restore)
  ▼
Phase 24: Real Cricsheet Ingestion & Reconciliation
  │  (Curated IPL+T20I+ODI bulk load, >=99.5% MatchEngine reconciliation, EXPLAIN ANALYZE)
  ├───────────────────────────────────────────────┐
  ▼                                               ▼
Phase 25: Real-Data ML Training & Promotion     Phase 26: Production Security, Performance & Resilience
  │  (CLI runners, real-data evaluation,          │  (Part A: gateway rate-limit, metrics/alerts, pen-test,
  │   explicit PromotionApproval; ML stays off)   │   non-ML load test; Part B: ML-enabled load & <5s rollback)
  └───────────────────────┬───────────────────────┘
                          ▼
Phase 27: Staging Deployment & Operational Acceptance
  │  (Multi-service staging, signed Android/Web release, live smoke, restore & rollback drills)
  ▼
Phase 28: Production Release Readiness & Go/No-Go
     (10 Mandatory Release Gates, explicit ML/Sim activation sign-off, production cutover)
```

---

## 4. Mandatory 10-Gate Production Release Matrix

No production cutover may proceed unless **all 10 gates** record verifiable `PASS` evidence in Phase 28:

| # | Mandatory Production Gate | Owning Phase(s) | Primary Evidence Required |
|---|---|---|---|
| **G-01** | Verified database backup and restore | 23, 27 | Pre-cutover PITR/dump + clean restore verification of `V1`–`V10`, row counts, & RLS |
| **G-02** | Successful production Supabase preflight | 23, 28 | `scripts/supabase_preflight.ps1 -TargetSchema crickbro -ExecuteSql` exit `0` |
| **G-03** | RLS and cross-user isolation verification | 23, 26 | Live Supabase test: User A vs User B (`403`/0 rows), anon deny, `crickbro_ml_ro` `PRIVATE` deny |
| **G-04** | Successful real archive reconciliation | 24 | Curated IPL+T20I+ODI `>= 99.5%` reconciled, `0` unflagged `CRITICAL_MISMATCH`, quarantined report |
| **G-05** | Independently validated ML models & explicit approval | 25 | Holdout `95%` bootstrap CI `> 0`, `ECE <= 0.05`, SHA-256 verified, signed `PromotionApproval` |
| **G-06** | ML disabled by default until approved | 22–28 | `crickbro.ml.enabled=false`, `CRICKBRO_ML_ENABLED=false`, `CRICKBRO_TOURNAMENT_SIM_ENABLED=false` until Gate G-05 + Go/No-Go |
| **G-07** | Successful staging deployment | 27 | Containerized Spring Boot + FastAPI + Flutter Web + signed Android passing E2E smoke tests |
| **G-08** | Demonstrated rollback | 27 | Timed container rollback + `< 5s` distributed ML rollback + DB restore verified in staging |
| **G-09** | Security and load-test acceptance | 26 | `401`/`403`/`429` proxy/security verification, zero exposed secrets, `p95`/`p99` & DB pool SLOs green |
| **G-10** | Operational monitoring and incident response readiness | 26, 27 | Structured logs (`X-Correlation-Id`), Prometheus/metrics, live alerts, CricAPI quota guard, on-call runbook |

---

## 5. Strict Guardrails Carried Across Stage 5

1. **`MatchEngine.java` Immutability:** Stage 1 deterministic cricket rules remain authoritative and unmodified.
2. **Flyway `V1`–`V10` Immutability:** Existing migrations `V1`–`V10` are never edited or reordered; `V11` is permitted **only** if Phase 24 `EXPLAIN ANALYZE` or Phase 26 proves an additive index/table requirement.
3. **Fail-Closed Defaults:** `crickbro.ml.enabled=false`, `CRICKBRO_ML_ENABLED=false`, and `CRICKBRO_TOURNAMENT_SIM_ENABLED=false` remain off by default in all code/config baselines until explicit Phase 28 promotion sign-off.
4. **Zero Client Secret Leakage:** `SUPABASE_DB_PASSWORD`, `CRICKET_API_KEY`, `SUPABASE_SERVICE_ROLE_KEY`, `CRICKBRO_REGISTRY_ADMIN_TOKEN`, and `CRICKBRO_TOURNAMENT_SIM_AUTH_TOKEN` never enter Flutter builds or Git.
