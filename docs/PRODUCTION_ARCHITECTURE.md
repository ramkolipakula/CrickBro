# CrickBro — Production Architecture & Hosting Blueprint (Stage 5)

**Date:** 2026-12-16
**Baseline:** Stage 4 (`v4.0`) + Stage 5 Phase 22 Packaging & Infrastructure

---

## 1. Production Topology (External Managed Supabase)

```text
  [Flutter Web (CDN / Nginx :8080)]       [Flutter Android (Play Store AAB)]
                 │                                        │
                 └──────────────────┬─────────────────────┘
                                    │ HTTPS (TLS 1.3)
                                    ▼
                 [Edge LB / WAF + Reverse Proxy]
                 (Overwrites X-Forwarded-For / X-Forwarded-Proto;
                  blocks /swagger-ui.html, /v3/api-docs, /actuator/prometheus)
                                    │
                                    │ Trusted Proxy CIDR (CRICKBRO_TRUSTED_PROXY_CIDRS)
                                    ▼
                 [Spring Boot Backend Container (:8080, UID 10001)]
                 (SPRING_PROFILES_ACTIVE=supabase, forward-headers-strategy=native,
                  CRICKBRO_ML_ENABLED=false, CRICKET_API_POLLING_ENABLED=false)
                   │                              │
                   │ Private VPC (:8000)          │ TLS (sslmode=require)
                   ▼                              ▼
  [FastAPI ML Container (:8000, UID 10001)]   [External Managed Supabase]
  (uvicorn --workers 1, private subnet only)  ├─ PgBouncer (:6543, ?prepareThreshold=0) -> crickbro_app
                   │                          ├─ Direct/Session (:5432) -> Flyway Owner & crickbro_ml_ro
                   │                          └─ Auth / JWKS (ES256/RS256)
                   ▼
  [ML Artifact Storage (registry.json + Immutable Versioned Bundles)]
  (Atomic os.replace publication + SHA-256 verification + 1.0s polling)
```

- **External Database Rule:** Managed Supabase is strictly external to the application container stack (`docker-compose.prod.yml` contains zero PostgreSQL services). `docker-compose.smoke.yml` is strictly test-only.
- **Platform Scope:** Flutter targets Web (`frontend/web/`) and Android (`frontend/android/`). `frontend/ios/` does not exist in the repository.

---

## 2. ML Registry Distribution & Convergence Contract

Shared filesystem storage alone does **not** guarantee multi-replica consistency. CrickBro enforces:
1. **Immutable Versioned Directories:** Candidate bundles (`win_probability`, `bowling_imitation`, `bowling_outcome`, `player_forecast`) are written to sibling temp directories and promoted atomically (`os.replace`); existing version directories are never mutated in-place.
2. **Atomic Pointer Publication:** `registry.json` updates (`active_version`, `previous_version`, `generation`) use temp-file + `os.fsync` + `os.replace`.
3. **Mandatory Integrity Verification:** `verify_slot_bundle(..., require_checksum=True)` verifies SHA-256 checksums, `feature_schema_version`, symlink/path-traversal confinement, and `promoted == True` before activating a slot.
4. **Single-Worker Serving & Convergence:** Each FastAPI container runs `uvicorn --workers 1` (preventing split-brain per-worker state). Replicas converge via `CRICKBRO_REGISTRY_POLL_INTERVAL_SECONDS=1.0` plus explicit authenticated `POST /registry/refresh` and `POST /registry/rollback` calls from Spring Boot `ModelRegistrySyncService` (`< 5s` target).
5. **Stale / Corrupt Registry Fail-Closed Policy:** If `registry.json` is unreadable/corrupt or a target artifact fails SHA-256 verification, FastAPI retains its last known good in-memory snapshot or clears the unhealthy slot to `NONE` (`INSUFFICIENT_DATA` -> Spring Boot Stage 1 heuristic fallback).

---

## 3. CricketData.org Quota & Multi-Replica Leadership

- **Production Default:** `CRICKET_API_POLLING_ENABLED=false` and `CRICKET_API_DAILY_HARD_LIMIT=0` in `application-supabase.yml` (fails closed for `@Scheduled` background polling).
- **Hard Ceiling & Reserve:** When enabled with an explicit budget (`dailyHardLimit > reserveHits`), `CricketDataQuotaTracker` counts every outbound HTTP attempt (including retries and failures) and reconciles upward with provider `hitsToday`. Background polling stops at `dailyHardLimit - reserveHits`; on-demand calls stop at `dailyHardLimit`, serving stale cached entries (`RATE_LIMITED`/`STALE_CACHE`) when available.
- **Multi-Replica Leadership:** Only **one** designated poller replica may set `CRICKET_API_POLLING_ENABLED=true`; all other replicas must run with `CRICKET_API_POLLING_ENABLED=false`.
- **Bounded Cache:** `matchCentreCache` is bounded at `CRICKET_API_MATCH_CACHE_MAX_SIZE=250` with thread-safe LRU eviction.

---

## 4. Container Security & Health Probes

| Service | Non-Root User | Writable Mounts | Healthcheck | Timing (`start / interval / timeout / retries`) |
|---|---|---|---|---|
| **Backend** | `10001:10001` | `/tmp` (`64m` tmpfs) | `wget -qO- http://127.0.0.1:8080/actuator/health/liveness` | `60s / 15s / 5s / 3` |
| **ML (`uvicorn --workers 1`)** | `10001:10001` | `/tmp` (`64m` tmpfs); `/app/artifacts` `:ro` | `python -c "import urllib.request; ... /health"` | `15s / 10s / 3s / 3` |
| **Frontend Web (Nginx)** | `101` (`nginx-unprivileged`) | `/tmp`, `/var/cache/nginx`, `/var/run` | `wget -qO- http://127.0.0.1:8080/healthz` | `10s / 15s / 3s / 3` |
