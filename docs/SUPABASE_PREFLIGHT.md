# CrickBro Live Supabase Production Preflight Guide

## 1. Local `EmbeddedPostgres` vs. Live Remote Supabase
- Local `mvnw clean verify` runs against `EmbeddedPostgres` (or Testcontainers PostgreSQL) and validates Flyway `V1`–`V10`, `crickbro_app` `NOBYPASSRLS`, and Spring Security rules locally.
- **Local tests do NOT prove live remote Supabase configuration.** Before any live cutover, an operator must run the read-only preflight checks in `scripts/supabase_preflight.ps1` and `scripts/supabase_preflight.sql` against the target Supabase project.

## 2. Role Provisioning (Outside Flyway)
Provision `crickbro_app` (application runtime role) and `crickbro_ml_ro` (read-only Python ML training role) via Supabase SQL Editor / admin connection. Never commit credentials to Git or Flyway migrations, and never run `ALTER ROLE` or `GRANT` from `supabase_preflight.sql`.

```sql
-- Application runtime role (NOSUPERUSER NOBYPASSRLS)
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_app') THEN
        CREATE ROLE crickbro_app
            LOGIN
            PASSWORD '<STRONG_GENERATED_PASSWORD>'
            NOSUPERUSER
            NOCREATEDB
            NOCREATEROLE
            NOREPLICATION
            NOBYPASSRLS;
    END IF;
END
$$;

-- Mandatory for PgBouncer transaction pooling (port 6543)
ALTER ROLE crickbro_app SET statement_timeout = '15s';
```

For `crickbro_ml_ro`, provision with `NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS`, grant `USAGE` on schema `crickbro` and `SELECT` only on canonical read tables (`matches`, `innings`, `ball_events`, `teams`, `venues`, `competitions`, `seasons`, `ml_model_versions`, `ml_evaluations`), with zero `INSERT`/`UPDATE`/`DELETE`/`TRUNCATE`/`REFERENCES`/`TRIGGER` privileges. Because `matches`, `innings`, and `ball_events` enforce `FORCE ROW LEVEL SECURITY` (`V5`/`V9`) and `crickbro_ml_ro` never sets `app.current_user_id`, RLS blocks `crickbro_ml_ro` from reading `PRIVATE` matches.

## 3. Connection Pooling (`5432` vs. `6543`) & Timeout Bounds
- **Direct / Session Pooler (`5432`):** Standard JDBC URL with `?sslmode=require`.
- **PgBouncer Transaction Pooler (`6543`):** **Must** append `?prepareThreshold=0&sslmode=require` to `SUPABASE_DB_URL` so server-side prepared statements do not collide across pooled backend connections. (`supabase_preflight.ps1` strips JDBC-only parameters such as `prepareThreshold` automatically when invoking `psql`.)
- **PgBouncer Transaction-Pooling `statement_timeout` Limitation:** Hikari `connection-init-sql` (`SET statement_timeout = 15000`) runs only when Hikari opens a connection to PgBouncer and is not sufficient by itself across transaction-pooled server sessions. Role-level `ALTER ROLE crickbro_app SET statement_timeout = '15s';` is **required** in Supabase provisioning.
- **Timeout Bounds (`1000`–`60000` ms):**
  - `DB_QUERY_TIMEOUT_MS` (default `10000` ms) and `DB_STATEMENT_TIMEOUT_MS` (default `15000` ms) must be within `1000..60000` ms; `0`, negative, malformed, or excessive values fail `supabase_preflight.ps1`.
- **Transaction-local RLS GUC:** `RlsAwareJpaTransactionManager` runs `SELECT set_config('app.current_user_id', ?, true)` (`is_local = true`), which PostgreSQL clears on both `COMMIT` and `ROLLBACK`.

## 4. Production Profile Security Gate (`application-supabase.yml`)
When `SPRING_PROFILES_ACTIVE=supabase`:
1. `crickbro.security.jwt.allow-hs256` is locked to `false`.
2. `SUPABASE_JWKS_URI` (`ES256`/`RS256` with `kid`) and `SUPABASE_JWT_ISSUER_URI` are mandatory; startup fails closed (`IllegalStateException`) if either is missing.
3. `CRICKBRO_SWAGGER_ENABLED` defaults to `false` (`/swagger-ui.html` and `/v3/api-docs` disabled).
4. `HistoricalIngestionAuthorizationService` requires trusted Supabase JWT claim `app_metadata.role == 'admin'` (never `user_metadata`).
5. `CRICKBRO_CORS_ORIGINS` must not contain `*` or `localhost` / `127.0.0.1` (unless `-AllowLocalCors` is explicitly passed for local staging diagnostics).
6. `crickbro.ml.enabled` remains `false` until a real Cricsheet archive model passes evaluation and checksum gates.

## 5. Running the Automated Preflight
1. **Dry-run (`-DryRun`):** Validates env var presence, JDBC URL format, pooling/SSL flags, timeout bounds (`1000..60000` ms), CORS hygiene, and `CRICKBRO_ML_ENABLED=false` without making network calls to JWKS or executing `psql`:
   ```powershell
   .\scripts\supabase_preflight.ps1 -DryRun
   ```
2. **Backend-only verification (`-BackendOnly`):** Use when the staging Supabase project exists but the staging frontend has not yet been deployed. Enforces all backend checks (project-ref parity, pooling/SSL, timeouts, proxy CIDRs, polling/ML flags, JWKS, and SQL preflight when `-ExecuteSql` is passed), while reporting `CRICKBRO_CORS_ORIGINS` as `BLOCKED / NOT TESTED` if unset (still failing if an invalid localhost/wildcard origin is configured):
   ```powershell
   .\scripts\supabase_preflight.ps1 -TargetSchema crickbro -DryRun -BackendOnly -ExpectedProjectRef <project-ref>
   ```
   - **Backend-only vs. Complete Staging Acceptance:** `-BackendOnly` verifies backend/database readiness only; **complete staging acceptance** requires deploying the staging frontend, configuring an explicit `https://` `CRICKBRO_CORS_ORIGINS`, and passing the full preflight without `-BackendOnly`.
3. **Full live preflight (`-ExecuteSql`):** Fetches JWKS over HTTPS and executes read-only `scripts/supabase_preflight.sql` with `ON_ERROR_STOP=1`. Any failed Flyway, `crickbro_app`, `crickbro_ml_ro`, `FORCE ROW LEVEL SECURITY`, or `anon`/`authenticated`/`PUBLIC` check raises a PostgreSQL exception and exits non-zero:
   ```powershell
   .\scripts\supabase_preflight.ps1 -TargetSchema crickbro -ExecuteSql
   ```

## 6. Rollback Considerations
- Preflight scripts are 100% read-only and leave zero database state behind.
- Timeout settings (`DB_QUERY_TIMEOUT_MS`, `DB_STATEMENT_TIMEOUT_MS`) are env-overridable without code changes or migrations.
