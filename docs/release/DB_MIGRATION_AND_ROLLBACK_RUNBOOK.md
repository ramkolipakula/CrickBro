# CrickBro Database Migration & Rollback Runbook (`v1.0.0+1-rc1`)

**Target Schema:** `crickbro` (isolated from Supabase PostgREST `public` schema)  
**Migrations:** `V1`–`V10` (immutable, already verified byte-identical to baseline) → `V11` (Tier 1 identity/tie-breaker/provenance) → `V12` (Tier 2 replacements/revised balls/outcome method/non-boundary)  
**Live Status:** `NOT APPLIED` to staging (`mmvsqckeoklyopzjsedi`) or production. Owner-only execution.

---

## 1. Prerequisites (Owner-Only, Mandatory Before Any Live Migration)

1. Confirm **target project ref** explicitly (`mmvsqckeoklyopzjsedi` for staging; never confuse staging with production).
2. Confirm **automated daily backup + PITR** is enabled on the target Supabase project, AND take an explicit pre-migration logical backup (`pg_dump -Fc`) to encrypted off-host storage.
3. Verify backup restoreability on an isolated disposable database BEFORE running `V11`/`V12`. (Latest local reference drills on disposable PG `17.12` SCRAM: real Flyway `10.20.1` pre-`V11` dump `124,872` B, `RTO = 0.466s`; `verify_pg17_m7_m13.py` dump `137,735` B, `RTO = 0.626s`; see [V11_V12_DISPOSABLE_POSTGRES_VALIDATION.md](../evidence/V11_V12_DISPOSABLE_POSTGRES_VALIDATION.md).)
4. Never pass database passwords in CLI arguments (`-v pw=...`) or commit `.env` files. Use `.\scripts\invoke_supabase_bootstrap.ps1` / `.\scripts\supabase_preflight.ps1` secure stdin entry.
5. Verify maintenance window & locking risk per [V11_STAGING_LOCK_RISK_ASSESSMENT.md](V11_STAGING_LOCK_RISK_ASSESSMENT.md): `V11` sets `lock_timeout = '5s'` and `statement_timeout = '60s'`. Adding `canonical_match_key ... GENERATED ALWAYS AS (...) STORED` performs a **full table rewrite of `matches` under `ACCESS EXCLUSIVE` lock** (blocking all reads & writes); `ADD CONSTRAINT ... NOT VALID` takes brief metadata-only `ACCESS EXCLUSIVE`; `VALIDATE CONSTRAINT` takes `SHARE UPDATE EXCLUSIVE` (allows reads & writes); non-concurrent `CREATE UNIQUE INDEX` inside Flyway's transaction takes **`SHARE` lock** (allows reads, **blocks writes**).

---

## 2. Exact Execution Order (Direct Port 5432 Only — Never PgBouncer 6543)

### Step 1 — Read-Only Preflight Verification
```powershell
.\scripts\supabase_preflight.ps1 `
  -TargetSchema crickbro `
  -ExpectedProjectRef <project-ref> `
  -ExecuteSql
```
Confirm:
- Connected database and user match expectations.
- `PUBLIC`, `anon`, and `authenticated` have ZERO grants on schema `crickbro`.
- Existing `flyway_schema_history` matches `V1`–`V10` checksums (`scripts/test_flyway_crc32_compatibility.ps1` verified all 12 CRC32s locally against Flyway `10.20.1`).
- No unresolved failed Flyway rows (`success = false`).

### Step 2 — Role & Schema Bootstrap (Pre-Flyway)
```powershell
.\scripts\invoke_supabase_bootstrap.ps1 `
  -TargetSchema crickbro `
  -ExpectedProjectRef <project-ref>
```
Creates/converges `crickbro_app` and `crickbro_ml_ro` with:
- `NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS`
- `statement_timeout = '15s'`
- **`search_path = crickbro, public`** *(added in `DEF-012` fix so PgBouncer-pooled `JdbcTemplate` queries resolve `ingestion_jobs` etc. without startup `options`!)*
- Zero object ownership and zero unexpected role memberships.
- `REVOKE ALL ON SCHEMA crickbro FROM PUBLIC, anon, authenticated`.

### Step 3 — Flyway Migration (`V1`–`V10` → `V11` → `V12`)
Run with direct port `5432` migration owner credentials (`SUPABASE_MIGRATION_URL`, `SUPABASE_MIGRATION_USERNAME`, `SUPABASE_MIGRATION_PASSWORD`) and `CRICKBRO_DB_SCHEMA=crickbro`:
- `V11` runs a **fail-closed `DO $$` preflight collision check** BEFORE any DDL mutation (tested locally on PG 17.12: `1082591` vs `1082591_v2` aborts cleanly with zero schema changes!).
- Check `matches` duplicate/invalid IDs read-only beforehand:
```sql
-- Pre-V11 collision & format audit (read-only)
SELECT source, LOWER(TRIM(external_match_id)) AS norm_id, COUNT(*)
FROM crickbro.matches
WHERE external_match_id IS NOT NULL
GROUP BY source, LOWER(TRIM(external_match_id))
HAVING COUNT(*) > 1;

SELECT source,
       regexp_replace(LOWER(TRIM(external_match_id)), '_(?:v|rev)[1-9][0-9]*$', '') AS canon_key,
       COUNT(*)
FROM crickbro.matches
WHERE external_match_id IS NOT NULL
  AND LOWER(TRIM(external_match_id)) ~ '^[1-9][0-9]{4,}_(?:v|rev)[1-9][0-9]*$'
GROUP BY source, canon_key
HAVING COUNT(*) > 1;
```

### Step 4 — Post-Flyway Bootstrap Convergence (Required for `V12` `match_replacements`)
Re-run `invoke_supabase_bootstrap.ps1` (passwords optional when roles exist) so `crickbro_ml_ro` receives `SELECT` on the newly created `crickbro.match_replacements` table.

### Step 5 — Post-Migration Verification SQL (Read-Only)
```sql
-- 1. Verify Flyway history V1..V12
SELECT installed_rank, version, description, checksum, success
FROM crickbro.flyway_schema_history
ORDER BY installed_rank;

-- 2. Verify V11 generated column & coverage_json type (must remain TEXT)
SELECT column_name, data_type, is_generated
FROM information_schema.columns
WHERE table_schema = 'crickbro'
  AND ((table_name = 'matches' AND column_name IN ('canonical_match_key', 'tie_breaker_method', 'tie_breaker_winner', 'outcome_method'))
    OR (table_name = 'innings' AND column_name = 'revised_max_legal_balls')
    OR (table_name = 'ball_events' AND column_name = 'non_boundary')
    OR (table_name = 'dataset_versions' AND column_name = 'coverage_json'));

-- 3. Verify RLS enabled & forced on match_replacements
SELECT relname, relrowsecurity, relforcerowsecurity
FROM pg_class c
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'crickbro' AND relname = 'match_replacements';

-- 4. Verify search_path and statement_timeout on runtime & ML roles
SELECT rolname, rolconfig
FROM pg_roles
WHERE rolname IN ('crickbro_app', 'crickbro_ml_ro');

-- 5. Verify zero anon/authenticated/PUBLIC privileges on crickbro tables
SELECT grantee, table_name, privilege_type
FROM information_schema.role_table_grants
WHERE table_schema = 'crickbro'
  AND grantee IN ('PUBLIC', 'anon', 'authenticated');
```

### Step 6 — Runtime Smoke Verification (PgBouncer Pooler Port 6543)
- Point backend at `SUPABASE_DB_URL` (`pooler...:6543/postgres?prepareThreshold=0&sslmode=require`) with `crickbro_app` and `SPRING_PROFILES_ACTIVE=supabase`.
- Verify `/actuator/health` returns `UP`.
- Verify `CRICKBRO_ML_ENABLED=false` and `CRICKBRO_TOURNAMENT_SIM_ENABLED=false`.
- Note `DEF-011` (Low): `p_ml_predictions_write` (V9) permits authenticated RLS writes on `PUBLIC` matches; API layer currently restricts writes. Plan hardening in a future `V13`.

---

## 3. Recovery & Rollback Procedures (3 Strictly Distinct Mechanisms)

1. **Transaction Rollback During a Failed Migration (Automatic, Pre-Commit Only):**
   - Because Flyway executes `V11` and `V12` inside PostgreSQL DDL transactions, any `V11 PREFLIGHT ABORT`, `lock_timeout` (`5s`), `statement_timeout` (`60s`), or constraint error **prior to commit** rolls back the failing migration atomically, leaving `flyway_schema_history` without that version and zero partial columns (verified in Phase 3 check `C1`).
   - Resolve the root cause (e.g., colliding rows or active blocking query), re-run read-only preflight, then retry.
2. **Application Rollback After a Successful Migration (Preferred for App-Only Defects):**
   - Roll back the backend/frontend container image tag while **retaining the additive `V11`/`V12` schema intact**.
   - Pre-`V11`/`V12` writes that omit `canonical_match_key`, `tie_breaker_*`, `outcome_method`, `revised_max_legal_balls`, and `non_boundary` remain compatible; any write attempting duplicate/untrimmed/leading-zero `CRICSHEET_ARCHIVE` IDs is intentionally rejected by `V11` constraints.
3. **Database Restore / Supabase PITR (Manual, Post-Commit Schema Reversal — NOT Automatic Flyway Rollback):**
   - **Flyway Community does NOT provide automatic undo migrations.** `pg_restore` and Supabase PITR are **manual disaster-recovery procedures**, NOT automatic Flyway rollback.
   - **NEVER** drop `V11`/`V12` tables or columns ad-hoc on live data after new writes exist.
   - Prerequisites: pre-migration encrypted `pg_dump -Fc` with verified SHA-256 + tested restore on an isolated DB, OR verified active Supabase PITR recovery window.
   - Procedure: halt ingress/app writes → restore dump or PITR to an **isolated target database** → verify pre-migration `flyway_schema_history` (`V1`–`V10`, `0` `V11`/`V12` rows), row counts, and application health → execute DNS/connection cutover only with explicit owner approval.
- **ML Rollback:** Not applicable while `CRICKBRO_ML_ENABLED=false` (no model promoted).

---

## 4. Complete Staging Deployment & Acceptance Runbook (Owner-Only — NOT Executed)

1. **Governance & CI Preconditions:**
   - Ratify keeping `V11` and `V12` via [V11_V12_GOVERNANCE_AND_RATIFICATION.md](V11_V12_GOVERNANCE_AND_RATIFICATION.md) (resolving the `Full_App_Completion_and_Release_Plan (1).docx` vs `execution_plan.md` authorization note; see 18-row gate tracker in [STAGING_ACCEPTANCE_BLOCKER_MATRIX.md](STAGING_ACCEPTANCE_BLOCKER_MATRIX.md)).
   - Commit the verified working tree to a review branch (`release/v1.0.0-rc1`) and verify remote CI passes per [CI_RELEASE_GATE_AUDIT.md](CI_RELEASE_GATE_AUDIT.md): `ci.yml` (`integrity`, `ml`, `backend`, `postgres-matrix` PG `16`/`17`, `frontend`) and `release-build.yml` (`verify-and-scan` incl. `gitleaks` & 3× `trivy-*`, `postgres-matrix` PG `16`/`17`, `upload-artifact`).
2. **Environment Variables & Secret Management:**
   - Populate secrets strictly from a secret manager using `.env.staging.example`.
   - Required secrets: `SUPABASE_DB_URL` (`6543`, `prepareThreshold=0&sslmode=require`), `SUPABASE_DB_USERNAME` (`crickbro_app.<ref>`), `SUPABASE_DB_PASSWORD`, `SUPABASE_MIGRATION_URL` (`5432`, `sslmode=require`), `SUPABASE_MIGRATION_USERNAME`, `SUPABASE_MIGRATION_PASSWORD`, `CRICKBRO_ML_RO_DSN` (`crickbro_ml_ro`), `CRICKBRO_REGISTRY_ADMIN_TOKEN`, `CRICKBRO_TOURNAMENT_SIM_AUTH_TOKEN`.
   - Required public/runtime config: `SUPABASE_URL`, `SUPABASE_JWKS_URI`, `SUPABASE_JWT_ISSUER_URI`, `SUPABASE_JWT_AUDIENCE=authenticated`, `SUPABASE_ANON_KEY`, `CRICKBRO_API_BASE_URL` (HTTPS), `CRICKBRO_CORS_ORIGINS` (exact HTTPS staging origin), `CRICKBRO_PROXY_TRUST_ENABLED=true`, `CRICKBRO_TRUSTED_PROXY_CIDRS` (verified ingress CIDRs).
   - Mandatory OFF defaults: `CRICKBRO_ML_ENABLED=false`, `CRICKBRO_TOURNAMENT_SIM_ENABLED=false`, `CRICKBRO_SEED_DEMO_DATA=false`, `CRICKBRO_SWAGGER_ENABLED=false`, `CRICKET_API_POLLING_ENABLED=false`.
3. **Supabase Auth, JWT/JWKS & CORS:**
   - Confirm `SPRING_PROFILES_ACTIVE=supabase` (enforces `ES256`/`RS256` JWKS + issuer check; forbids `HS256`).
   - Confirm staging frontend HTTPS origin is configured in Supabase Auth Redirect URLs and `CRICKBRO_CORS_ORIGINS`.
   - Provision one controlled non-privileged staging user and one operator user (do NOT reuse admin credentials in frontend).
4. **Backup, PITR, Bootstrap & Migrations:**
   - Verify automated backup + PITR active on `mmvsqckeoklyopzjsedi`; capture pre-migration `pg_dump -Fc` and test restore on isolated DB.
   - Execute Section 2 Steps 1–5 strictly in order on direct port `5432`.
5. **Service Deployment Order:**
   - Deploy **Python ML service** (`ml/Dockerfile`, internal network ONLY — never exposed publicly; `CRICKBRO_ML_ENABLED=false`, `CRICKBRO_TOURNAMENT_SIM_ENABLED=false`, `CRICKBRO_ML_RO_DSN` set to `crickbro_ml_ro`). Verify `/health`.
   - Deploy **Spring Boot backend** (`backend/Dockerfile`, `SPRING_PROFILES_ACTIVE=supabase`, `CRICKBRO_ML_BASE_URL=http://ml:8000`, `crickbro_app` via port `6543`). Verify `/actuator/health` = `UP` and `/actuator/health/liveness` = `UP`.
   - Deploy **Flutter HTTPS web bundle** (`frontend/Dockerfile`, built with exact staging HTTPS `--dart-define=CRICKBRO_API_BASE_URL=...`, `SUPABASE_URL=...`, `SUPABASE_ANON_KEY=...`; verify `0` loopback strings in `main.dart.js`). Note `PV-003`: evaluate replacing `'unsafe-eval'` with `'wasm-unsafe-eval'` in `frontend/nginx.conf` against the real nginx container before production cutover.
6. **Post-Deployment Staging Acceptance Checklist:**
   - Unauthenticated guest: load `/home`, `/archive`, `/streaming` (honest empty state), `/intelligence/calibration` (`ML Disabled`, `Promoted Models: 0`), confirm `0` startup `401` errors.
   - Real Supabase Auth user: Sign In interactively, verify Settings shows email + `Sign Out`, verify session reload restore, save/unsave match, notifications, AI chat, token refresh, sign out, and expired-token `401` clear.
   - Operator RBAC: confirm non-operator `POST /api/historical/import/batch` returns `403`, unauthenticated `GET /api/historical/ingestion-jobs` returns `401`, operator sees real ingestion jobs.
   - Verify ML fallback (`200 OK` deterministic) and zero secrets in backend/ML logs.
