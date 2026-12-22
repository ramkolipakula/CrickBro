# Phase 23 Evidence — Post-Rotation Staging Security Verification

**Status:** `PENDING OPERATOR SQL EXECUTION`
**Timestamp:** `2026-12-17T13:44:04+05:30`
**Project Ref:** `mmvsqckeoklyopzjsedi`
**Guardrail:** Zero passwords, tokens, or credential-bearing URLs recorded.

## 1. Verified Authentication Facts (Pre-Privilege Audit)
- `crickbro_app.mmvsqckeoklyopzjsedi` on Transaction Pooler (`6543`): **PASS** (`AUTH_SUCCESS`).
- `crickbro_ml_ro.mmvsqckeoklyopzjsedi` on Transaction Pooler (`6543`): **PASS** (`AUTH_SUCCESS`).
- `crickbro_ml_ro.mmvsqckeoklyopzjsedi` on Session Pooler (`5432`): **TRANSPORT_FAILED** (exit code `2`; transient pooler/network drop).

## 2. Configuration Audit
- Runtime (`application-supabase.yml:10-12`): `SUPABASE_DB_URL` (port `6543`, `?prepareThreshold=0&sslmode=require`), `SUPABASE_DB_USERNAME` (`crickbro_app.mmvsqckeoklyopzjsedi`), `SUPABASE_DB_PASSWORD`.
- Migration (`application-supabase.yml:33-35`): `SUPABASE_MIGRATION_URL` (Session Pooler `5432`, `?sslmode=require`), `SUPABASE_MIGRATION_USERNAME` (`postgres.mmvsqckeoklyopzjsedi`), `SUPABASE_MIGRATION_PASSWORD`.

## 3. Role Security & Privilege Assertions
*(Awaiting operator read-only SQL execution in configured PowerShell session)*

| Assertion | Status |
|---|---|
| `crickbro_app` & `crickbro_ml_ro` exist + `LOGIN` | `NOT VERIFIED` |
| `NOSUPERUSER`, `NOCREATEDB`, `NOCREATEROLE`, `NOREPLICATION`, `NOBYPASSRLS` | `NOT VERIFIED` |
| `statement_timeout = '15s'` | `NOT VERIFIED` |
| `crickbro_app` `USAGE` (`t`) / `CREATE` (`f`) | `NOT VERIFIED` |
| `crickbro_ml_ro` `USAGE` (`t`) / `CREATE` (`f`) / `0` write privs | `NOT VERIFIED` |
| `PUBLIC` schema `USAGE` (`0` ACLs) & `anon`/`authenticated` | `NOT VERIFIED` |
| `0` unexpected memberships & `0` owned objects | `NOT VERIFIED` |

## 4. Verdict
**NO-GO (for Flyway)** until the read-only role-privilege query below is executed by the operator and all assertions report `PASS`.
