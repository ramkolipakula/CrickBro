# Phase 23 Evidence Template — Staging Supabase Preflight & Policy Audit

**Status:** `NOT RUN — Awaiting Part B Staging Authorization`
**Environment:** Staging Supabase (`<STAGING_PROJECT_REF>`)
**Guardrail:** Never record passwords, JWTs, service-role keys, or full credential-bearing URLs.

## 1. Project Identity Parity
- `ExpectedProjectRef`: `<STAGING_PROJECT_REF>`
- `SUPABASE_DB_URL` / `SUPABASE_MIGRATION_URL` / `SUPABASE_JWKS_URI` / `SUPABASE_JWT_ISSUER_URI` / `SUPABASE_URL` parity: `<PENDING>`
- `SUPABASE_MIGRATION_URL` port (`5432` direct): `<PENDING>`

## 2. Bootstrap & Flyway Validation (`5432`)
- `scripts/supabase_bootstrap_roles.sql` execution: `<PENDING>`
- `flyway validate` (`V1`–`V10` checksums): `<PENDING>`

## 3. Read-Only Preflight (`scripts/supabase_preflight.ps1 -TargetSchema crickbro -ExpectedProjectRef <STAGING_PROJECT_REF> -ExecuteSql`)
- Exit code: `<PENDING>`
- `crickbro_app` (`NOSUPERUSER NOBYPASSRLS`, `statement_timeout=15s`): `<PENDING>`
- `crickbro_ml_ro` (`NOSUPERUSER NOBYPASSRLS`, `SELECT`-only, `statement_timeout=15s`): `<PENDING>`
- `pg_policies` audit (24 protected tables, `0` unintended permissive `TRUE` policies): `<PENDING>`
- `anon`/`authenticated`/`PUBLIC` lockdown (`0` grants, `0` schema `USAGE`): `<PENDING>`

## 4. Local Disposable PostgreSQL 17.12 (`127.0.0.1:55432`) Negative Security & Offline Preflight Evidence
*(Note: Local disposable cluster verification only — does NOT establish live Supabase readiness.)*
- Offline preflight suite (`scripts/test_supabase_preflight.ps1`): **18 / 18 PASSED** (exit code `0`).
- Local negative security suite (`scripts/test_supabase_preflight_negative_local.ps1` against `127.0.0.1:55432`):
  - **Test A (Unsafe `crickbro_ml_ro` `SUPERUSER`):** **PASS** — rejected with `PREFLIGHT FAIL: crickbro_ml_ro violates` (exit code `3`).
  - **Test B (Forbidden `PUBLIC` grant):** **PASS** — rejected with `PREFLIGHT FAIL: found \d+ forbidden table grant(s) for anon/authenticated/PUBLIC` (exit code `3`).
  - **Test C (Strict mode missing `crickbro` schema):** **PASS** — rejected with `PREFLIGHT IDENTITY FAIL: target schema crickbro does not exist` (exit code `3`).
  - **Cleanup:** All temporary schemas, roles, tables, functions, and grants dropped in `finally`; post-cleanup `SELECT 1;` on `127.0.0.1:55432` succeeded.
