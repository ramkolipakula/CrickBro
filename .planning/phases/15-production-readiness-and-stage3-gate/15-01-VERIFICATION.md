# Plan 15-01 Verification — Production Security & Supabase Preflight (Post-Remediation)

**Date:** 2026-12-14  
**Baseline HEAD:** `94fb93d` (`Phase 14 done`)  
**Status:** **LOCAL VERIFICATION PASS (Audit Findings Remediated)** *(Live Remote Supabase Preflight: **NOT RUN / PENDING**)*

---

## 1. Audit Remediation Disposition

| ID | Severity | Status | Summary of Remediation |
|---|---|---|---|
| `HIGH-01` | High | **FIXED** | Added fail-closed PL/pgSQL `DO $$` assertion block in `scripts/supabase_preflight.sql` raising exceptions on any failed `V1`–`V10`, `crickbro_app`, `crickbro_ml_ro`, `ENABLE`/`FORCE ROW LEVEL SECURITY`, `anon`/`authenticated`/`PUBLIC` grant/usage, or `crickbro_app` table-ownership check (100% read-only). Verified negative (`PREFLIGHT FAIL: crickbro_ml_ro is NOT_PROVISIONED`) and positive paths against `EmbeddedPostgres`. |
| `HIGH-02` | High | **FIXED** | Added `ConvertTo-LibpqUrl` in `scripts/supabase_preflight.ps1` stripping JDBC-only params (`prepareThreshold`, etc.) while preserving `sslmode` for both port `5432` and PgBouncer port `6543`. Tested independently via `-TestConvertJdbcUrl`. |
| `MED-01` | Medium | **FIXED** | Added explicit `NOT_PROVISIONED`/`PASS`/`FAIL` `ml_role_gate` in `scripts/supabase_preflight.sql` and fail-closed checks for `crickbro_ml_ro` (`NOSUPERUSER`, `NOBYPASSRLS`, schema `USAGE`, `SELECT` on `matches`/`innings`/`ball_events`, zero write/DDL privileges). |
| `MED-02` | Medium | **FIXED** | Enforced `1000..60000` ms bounds for `DB_QUERY_TIMEOUT_MS` and `DB_STATEMENT_TIMEOUT_MS` in `scripts/supabase_preflight.ps1` and documented the PgBouncer `6543` transaction-pooling `ALTER ROLE crickbro_app SET statement_timeout = '15s'` requirement in `docs/SUPABASE_PREFLIGHT.md`. |
| `MED-03` | Medium | **FIXED** | Extended `ProductionSecurityPreflightTest` to load `application-supabase.yml` via `YamlPropertiesFactoryBean`, verify `SHOW statement_timeout` on a `crickbro_app` connection, verify `PUBLIC` zero table grants, and test the `supabase_preflight.sql` `DO $$` gate on `EmbeddedPostgres`. |
| `MED-04` | Medium | **FIXED** | Added recursive `pg_auth_members` role-membership check (rejecting `pg_read_all_data`, `pg_write_all_data`, cross-membership, and nested group roles), effective `pg_catalog.has_table_privilege` (`pg_class.oid`) checks, and table/sequence/function ownership checks for `crickbro_app` and `crickbro_ml_ro` in `scripts/supabase_preflight.sql`. Verified in `ProductionSecurityPreflightTest` (`EmbeddedPostgres`) with negative tests for `pg_read_all_data`, inherited group `INSERT`, inherited group schema `CREATE`, and restricted-role table ownership. |
| `LOW-01` | Low | **FIXED** | Added `crickbro_app` schema `USAGE` + no-`CREATE` assertions, exact `SELECT`/`INSERT`/`UPDATE`/`DELETE` checks across all 20 `V1`–`V5`/`V10` tables (80 pairs), exact `SELECT`/`INSERT`/`UPDATE` + zero-`DELETE` checks across all 9 `V6`/`V7` tables (27 pairs), sequence `USAGE`/`SELECT` checks, `EXECUTE` on `current_app_user_id()`, and zero `TRUNCATE`/`REFERENCES`/`TRIGGER` privilege checks in `scripts/supabase_preflight.sql`. Verified both passing and 6 failing privilege configurations in `ProductionSecurityPreflightTest`. |
| `LOW-02` | Low | **FIXED** | `scripts/supabase_preflight.ps1` rejects wildcard `*` and `localhost`/`127.0.0.1`/`[::1]` CORS origins by default (`FAIL`), permitting only when `-AllowLocalCors` is explicitly passed (`WARN`). |

---

## 2. Automated Verification Results (Local `EmbeddedPostgres` & PowerShell)

| Check | Command | Passed | Failed | Skipped | Exit Code | Environment |
|---|---|---:|---:|---:|---:|---|
| Focused `15-01` Security Preflight | `cd backend; .\mvnw.cmd test "-Dtest=ProductionSecurityPreflightTest"` | 5 | 0 | 0 | 0 | Local `EmbeddedPostgres` 14.15 |
| Full Backend Clean Verify | `cd backend; .\mvnw.cmd clean verify` | 153 | 0 | 0 | 0 | Local `EmbeddedPostgres` 14.15 |
| JDBC-to-libpq URL Conversion (`6543` & `5432`) | `powershell -NoProfile -ExecutionPolicy Bypass -File scripts/supabase_preflight.ps1 -TestConvertJdbcUrl ...` | 2 | 0 | 0 | 0 | Local shell |
| Timeout Bounds (`DB_QUERY_TIMEOUT_MS=0`) | `powershell -NoProfile -ExecutionPolicy Bypass -File scripts/supabase_preflight.ps1 -DryRun` | - | 1 expected | 2 | 1 | Local shell (fail-closed) |
| Production CORS (`localhost` default vs `-AllowLocalCors`) | `powershell -NoProfile -ExecutionPolicy Bypass -File scripts/supabase_preflight.ps1 -DryRun [-AllowLocalCors]` | - | 1 expected / 0 with override | 2 | 1 / 0 | Local shell |
| Valid Config Dry-Run | `powershell -NoProfile -ExecutionPolicy Bypass -File scripts/supabase_preflight.ps1 -DryRun` | 12 | 0 | 2 | 0 | Local shell |
| Git Diff Hygiene | `git diff --check` | - | 0 | - | 0 | Working tree |

---

## 3. Live Remote Supabase Preflight Status
- **Status:** **NOT RUN / PENDING** (`psql` CLI and live remote Supabase credentials were not executed in this session).
- **Important Distinction:** All 153 backend tests ran against **local `EmbeddedPostgres`**, NOT live remote Supabase.

---

## 4. Preserved Invariants
- `MatchEngine` (`backend/src/main/java/com/crickbro/domain/`): **0 modifications**.
- Flyway migrations `V1`–`V10`: **0 modifications**.
- `crickbro.ml.enabled`: remains **`false`**.
- Flutter & `15-02`–`15-04`: **0 modifications**.
- No commit or push performed.
