# CrickBro Database & RLS Security Setup (Stage 1.5)

## Task B Verification — Client Data Access Path
- **Verified against `frontend/lib/**/*.dart`:** Zero `supabase` or `postgrest` client packages or direct PostgREST calls exist in the Flutter codebase.
- All frontend data access flows exclusively through `CrickbroApiService` -> Spring Boot REST API -> PostgreSQL.
- Therefore, revoking direct schema and table privileges from Supabase PostgREST roles (`anon`, `authenticated`, `PUBLIC`) in Flyway `V5` breaks zero intended client access paths.

## Task C Verification — Connection Pooling & `crickbro_app` Provisioning
- **Observed `.env` DB configuration:** `SUPABASE_DB_URL` currently targets port `5432` (Direct / Session mode, `prepareThreshold` unset).
- **Transaction-local GUC under pooling:**
  - `RlsAwareJpaTransactionManager` executes `SELECT set_config('app.current_user_id', ?, true)` at transaction begin (`is_local = true`).
  - PostgreSQL automatically clears transaction-local GUCs on both `COMMIT` and `ROLLBACK` before the connection returns to HikariCP or PgBouncer.
  - If switching `SUPABASE_DB_URL` to Supabase PgBouncer Transaction Pooling (port `6543`), append `?prepareThreshold=0` (and `sslmode=require`) to the JDBC URL so server-side prepared statements do not collide across pooled backends.
- **Role separation (zero credentials in Flyway migrations):**
  - **Flyway / DDL Owner (`spring.flyway.user` / `SUPABASE_MIGRATION_USERNAME`):** Owns tables and executes `V1`–`V5` migrations.
  - **Application Runtime Role (`crickbro_app` via `SUPABASE_DB_USERNAME` / `SUPABASE_DB_PASSWORD`):** Must be provisioned **outside** Flyway with `NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS`.

### Provisioning `crickbro_app` on Supabase / PostgreSQL
Run once as the project owner / admin role (replacing `<STRONG_GENERATED_PASSWORD>` via secret manager, never committed to Git):

```sql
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
```

## Task D — Legacy `owner_user_id IS NULL` & Match Visibility Rules
1. **User-owned tables (`user_preferences`, `ai_conversations`, `ai_messages`, `reel_user_states`, `fan_connect_reports`):**
   - Pre-V5 rows created under unauthenticated `client_id` or `'Arjun Kapoor'` demo defaults have `owner_user_id IS NULL` (`reporter_user_id IS NULL`).
   - They are **never** auto-attributed to newly registered accounts. Under `V5` RLS, `owner_user_id IS NULL` rows are hidden from all end-user sessions (`SELECT`/`UPDATE`/`DELETE` denied).
2. **Reels (`reels`):**
   - Pre-V5 seeded demo reels have `owner_user_id IS NULL` and remain publicly readable (`SELECT`) while immutable to end users (`INSERT`/`UPDATE`/`DELETE` require `owner_user_id = current_app_user_id()`).
3. **Matches (`matches`, `innings`, `ball_events`, `replay_sessions`):**
   - Pre-V5 existing matches (canonical archives and Stage 1 matches) are backfilled to `visibility = 'PUBLIC'` with `created_by_user_id = NULL`.
   - All **new** user-created matches and replay imports default to `visibility = 'PRIVATE'` (`created_by_user_id = current_app_user_id()`). Publishing requires an explicit authenticated owner action (`POST /api/matches/{matchId}/publish`).
