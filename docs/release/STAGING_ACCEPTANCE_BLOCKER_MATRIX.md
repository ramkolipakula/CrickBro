# CrickBro — Staging Acceptance Blocker Matrix (Owner-Only — NOT Executed Live)

**Date:** `2026-12-28`  
**Target Staging Project:** `mmvsqckeoklyopzjsedi` (Supabase)  
**Overall Staging Status:** **`BLOCKED / NO-GO`** (`V11`/`V12` owner decision **`APPROVED (Option A, 2026-12-28)`**; live staging migration **`NOT AUTHORIZED`**, `BLK-002`, `BLK-003` pending).  
**Live Operations Executed by Agent:** **`NONE`** (zero live connections, zero migrations, zero role mutations, zero deploys, zero secret rotations).

---

| # | Gate / Preflight Item | Status | Exact Prerequisite | Responsible Party | Evidence Required | Command / Runbook Ref | Expected Result | Rollback / Failure Response |
|---|---|---|---|---|---|---|---|---|
| 1 | `V11`/`V12` owner approval | **`APPROVED (Option A, 2026-12-28)`** | None — coordinated package approved (NO live apply auth) | Repository Owner | [V11_V12_OWNER_APPROVAL_RECORD.md](V11_V12_OWNER_APPROVAL_RECORD.md) | `V11_V12_GOVERNANCE_AND_RATIFICATION.md` | Explicit Option A recorded | Live execution still requires separate auth |
| 2 | Hosted CI green (`BLK-003`) | **`NOT RUN` (blocked on push auth)** | Push authorization to `release/v1.0.0-rc1` | Owner + GitHub Actions | Green run URLs per [HOSTED_CI_EXECUTION_RUNBOOK.md](HOSTED_CI_EXECUTION_RUNBOOK.md) | `HOSTED_CI_EXECUTION_RUNBOOK.md` | All `ci.yml` + `release-build.yml` jobs `success`; PG `16`/`17` SCRAM green; `0` Trivy H/C; `0` Gitleaks | Fix defect before staging |
| 3 | Backup & isolated restore evidence | **`NOT VERIFIED` (live)** | Staging Supabase dashboard access | Owner / DBA | Pre-migration `pg_dump -Fc` SHA-256 + isolated restore row-count match | `DB_MIGRATION_AND_ROLLBACK_RUNBOOK.md` Sec 1 | Verified encrypted dump + restore succeeds (local ref: Flyway `10.20.1`/PG `17.12` `RTO=0.466s`) | Abort before any DDL |
| 4 | PITR verification | **`NOT VERIFIED` (live)** | Staging Supabase dashboard access | Owner / DBA | Dashboard screenshot confirming daily backups + PITR window active | Runbook Sec 1 | Active PITR recovery window confirmed | Do not run live migration |
| 5 | Migration checksum & history check | **`NOT VERIFIED` (live)** | Direct port `5432` owner creds | Owner / DBA | Saved `invoke_supabase_flyway_history_check.ps1` output | Runbook Sec 2 (`V11=637418543`, `V12=-1138832539`) | Existing `V1`–`V10` CRC32 match; zero failed rows | Abort on any mismatch |
| 6 | Read-only preflight + migration dry-run / collision SQL | **`NOT VERIFIED` (live)** | Direct port `5432` owner creds | Owner / DBA | `supabase_preflight.ps1 -ExecuteSql` + pre-`V11` collision SQL results | Runbook Sec 2 Step 1 & Step 3 SQL | `0` invalid/leading-zero/duplicate canonical IDs; `0` bad grants | Resolve collisions manually (no auto-merge) |
| 7 | Role bootstrap (pre- & post-Flyway) & privilege audit | **`NOT VERIFIED` (live)** | Items 3–6 PASS | Owner / DBA | `invoke_supabase_bootstrap.ps1` + `invoke_supabase_role_security_audit.ps1` outputs | Runbook Sec 2 Steps 2 & 4 | `NOSUPERUSER NOBYPASSRLS`, `search_path=crickbro, public`, `statement_timeout=15s`, `crickbro_ml_ro` `SELECT`-only incl. `match_replacements` | Revoke excessive grants / abort |
| 8 | Live staging Flyway `V1`–`V10` → `V11` → `V12` (port `5432`) | **`NOT AUTHORIZED`** | Separate owner live-migration auth + Items 2–7 PASS | Owner / DBA | `flyway_schema_history` rows `1..12` all `success=true` | Runbook Sec 2 Step 3 (direct `5432`, never `6543`) | All approved migrations applied cleanly | Transactional rollback on DDL error; dump/PITR post-commit |
| 9 | RLS enforcement & `DEF-011` note | **`NOT VERIFIED` (live)** | Item 8 PASS | Owner / SecOps | `pg_class` `relrowsecurity=true, relforcerowsecurity=true` + RLS isolation query | Runbook Sec 2 Step 5 | `PRIVATE` matches invisible across users; `match_replacements` forced RLS | Disable ingress; investigate policy |
| 10 | PostgREST / Data API access check | **`NOT VERIFIED` (live)** | Item 8 PASS | Owner / SecOps | `information_schema.role_table_grants` + Supabase API settings screenshot | Runbook Sec 2 Step 5 (`crickbro` NOT exposed) | `0` grants to `PUBLIC`, `anon`, `authenticated` on `crickbro`; `crickbro` absent from PostgREST exposed schemas | Revoke grants / remove schema from PostgREST |
| 11 | `ES256`/`RS256` JWKS & JWT validation | **`NOT VERIFIED` (live)** | Staging Supabase Auth issuer/JWKS confirmed | Owner / SecOps | `SPRING_PROFILES_ACTIVE=supabase`, `HS256` forbidden, `aud=authenticated` | Runbook Sec 4 Step 3 | Invalid/expired JWT returns `401`; non-operator import returns `403` | Halt ingress; fix issuer/JWKS |
| 12 | Secret management & default-off flags | **`NOT VERIFIED` (live)** | Secret manager populated per `.env.staging.example` | Owner / DevOps | Zero secrets in Git/CLI/logs; `CRICKBRO_ML_ENABLED=false`, `CRICKBRO_TOURNAMENT_SIM_ENABLED=false`, `CRICKBRO_SEED_DEMO_DATA=false`, `CRICKBRO_SWAGGER_ENABLED=false`, `CRICKET_API_POLLING_ENABLED=false` | Runbook Sec 4 Step 2 | All env vars injected securely | Rotate leaked credential; halt |
| 13 | CORS & proxy trust | **`NOT VERIFIED` (live)** | Exact staging HTTPS origin & ingress CIDRs known | Owner / DevOps | `CRICKBRO_CORS_ORIGINS`, `CRICKBRO_TRUSTED_PROXY_CIDRS`, Supabase Redirect URLs | Runbook Sec 4 Step 3 | Exact HTTPS origin allowed; foreign origin blocked | Revert ingress config |
| 14 | Application connectivity & health | **`NOT VERIFIED` (live)** | Item 2 green images deployed (ML internal, BE port `6543`, HTTPS Web) | Owner / DevOps | HTTP `200` `/health`, `/actuator/health`, `/actuator/health/liveness`, `/healthz`; `0` loopback in `main.dart.js` | Runbook Sec 4 Step 5 | All `UP` / `ok`; `ml_enabled:false` | Roll back container tag |
| 15 | `PV-003` real nginx CSP validation | **`BLOCKED` (Docker)** | Docker / deployed web container | DevOps / QA | Console check loading CanvasKit cleanly | `frontend/nginx.conf:14` (test `'wasm-unsafe-eval'`) | Zero CSP violations | Revert `nginx.conf` tag |
| 16 | Authenticated (real Supabase) & guest journeys | **`NOT VERIFIED` (live)** | Items 11–14 complete + test accounts | QA / Owner | Recorded run + HAR traces (NOT mock HS256!) | Runbook Sec 4 Step 6 | Guest `0` startup `401`; real Sign In/refresh/restore/save/notifications/AI/operator RBAC/Sign Out | Halt rollout |
| 17 | Rollback procedure readiness | **`PARTIAL` (local only)** | Local PG `17.12` DR verified (`RTO=0.466s` Flyway / `0.626s` drill); live restore untested | Owner / DBA | Previous image tag + tested staging restore doc | Runbook Sec 3 | Reproducible app & DB rollback steps | Freeze deploy window |
| 18 | Local `V11`+`V12` combined migration validation | **`PASS` (PG `17.12` / Flyway `10.20.1`)** | Disposable local PG `17.12` + Flyway `10.20.1` (PG `16` unavailable locally) | Local Agent | `14/14` Flyway harness, `9/9` drill, `40/40` BE targeted, `88/88` ML, `73/73` PS, `12/12` CI validator, `8/8` + `exit 0` secret scan | [V11_V12_DISPOSABLE_POSTGRES_VALIDATION.md](../evidence/V11_V12_DISPOSABLE_POSTGRES_VALIDATION.md) | All local checks PASS | Fix before push/live |

---

## Staging Migration Execution Checklist (OWNER-ONLY — DO NOT EXECUTE WITHOUT SEPARATE AUTHORIZATION)

Execute strictly in order over **direct port `5432`** (never PgBouncer `6543`):
1. **Pre-migration backup:** Take `pg_dump -Fc` of `mmvsqckeoklyopzjsedi`, record SHA-256, and confirm restore into an isolated scratch DB.
2. **PITR verification:** Confirm active Supabase daily backups and PITR recovery window in dashboard; record timestamp.
3. **Migration checksum verification:** Confirm `V11` (`bc4418dd...`, CRC32 `637418543`) and `V12` (`1756a2e4...`, CRC32 `-1138832539`) match [ARTIFACT_CHECKSUMS.txt](ARTIFACT_CHECKSUMS.txt) and run `invoke_supabase_flyway_history_check.ps1` (`V1`–`V10` CRC32 match, `0` failed rows).
4. **Schema preflight:** Run `supabase_preflight.ps1 -ExecuteSql` (read-only) + verify `matches` row count (because `V11` `canonical_match_key ... STORED` rewrites `matches` once under `ACCESS EXCLUSIVE`, guarded by `lock_timeout = '5s'`).
5. **Collision detection:** Run the read-only pre-`V11` queries for blank/untrimmed/leading-zero IDs, duplicate `(source, cricsheet_match_id)`, duplicate `(source, LOWER(TRIM(external_match_id)))`, and colliding proposed `canonical_match_key` values. Abort and resolve manually on any nonzero count.
6. **Migration ordering:** Pre-Flyway `invoke_supabase_bootstrap.ps1` → Flyway `V1..V10 → V11 → V12` (direct `5432`, `validateOnMigrate=true`) → post-Flyway `invoke_supabase_bootstrap.ps1` (grants `crickbro_ml_ro` `SELECT` on `match_replacements`).
7. **Post-migration validation:** Verify `flyway_schema_history` rows `1..12` `success=true`, `dataset_versions.coverage_json` = `text`, `match_replacements` `relrowsecurity=true, relforcerowsecurity=true`, `0` `PUBLIC`/`anon`/`authenticated` grants, `search_path=crickbro, public` on both roles, and `invoke_supabase_role_security_audit.ps1`.
8. **Application smoke tests:** Deploy BE (`CRICKBRO_ML_ENABLED=false`), ML (internal), HTTPS Web; confirm `/actuator/health`, `/health`, `/healthz` `200`, `0` startup guest `401`, real hosted Supabase Sign In/refresh/save/notifications/AI/RBAC/Sign Out, and `PV-003` CSP check.
9. **Rollback / recovery procedure:** For app-only defects, revert container image tag and retain additive `V11`/`V12` schema intact. For schema corruption or failed post-migration acceptance, restore pre-migration `pg_dump -Fc` or trigger Supabase PITR (Flyway Community has no automatic undo).

---

## Summary
- **`APPROVED` (governance only):** `1` (row 1 — Option A, `2026-12-28`; NOT live migration auth)
- **`PASS` (local PG `17.12` / offline only):** `1` (row 18)
- **`PARTIAL` (local only):** `1` (row 17)
- **`NOT AUTHORIZED`:** `1` (row 8)
- **`NOT RUN` / `NOT VERIFIED` / `BLOCKED` (live staging / hosted CI / Docker):** `14` (rows 2–7, 9–16)
