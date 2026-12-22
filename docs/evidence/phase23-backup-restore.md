# Phase 23 Evidence Template — Isolated Backup, PITR & Restore Drill

**Status:** `NOT RUN — Awaiting Part C Recovery Authorization`
**Targets:** `RPO <= 5 minutes`, `RTO <= 30 minutes`, PITR retention `>= 7 days`

## 1. PITR & Logical Backup Baseline
- Supabase Pro PITR enabled (`>= 7` days retention): `<PENDING>`
- Pre-restore snapshot timestamp / logical `pg_dump` checksum: `<PENDING>`

## 2. Isolated Restore Execution
- Target isolated verification DB (`<ISOLATED_PROJECT_REF>`): `<PENDING>`
- Restore start / end timestamps & measured **RTO**: `<PENDING>`
- Measured **RPO**: `<PENDING>`

## 3. Post-Restore Verification
- `crickbro` schema & `V1`–`V10` `flyway_schema_history` checksums intact: `<PENDING>`
- `crickbro_app` & `crickbro_ml_ro` roles, grants, `pg_policies`, `ENABLE` + `FORCE RLS`, and `pg_db_role_setting` `statement_timeout=15s`: `<PENDING>`
- `scripts/supabase_preflight.sql` exit code on restored DB: `<PENDING>`
