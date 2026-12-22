# Phase 23 Evidence Template — Live PgBouncer (`6543`), PostgREST Boundary & Application RLS

**Status:** `NOT RUN — Awaiting Part B Staging Authorization`
**Environment:** Staging Supabase (`<STAGING_PROJECT_REF>`)

## 1. PgBouncer Transaction Pooling (`6543`, `?prepareThreshold=0&sslmode=require`)
- `scripts/live_rls_smoke.sql` execution: `<PENDING>`
- `COMMIT` `set_config('app.current_user_id', ..., true)` cleanup verified: `<PENDING>`
- `ROLLBACK` `set_config('app.current_user_id', ..., true)` cleanup verified: `<PENDING>`
- Synthetic User A row visible to User A (`1`) and hidden from User B (`0`), then rolled back: `<PENDING>`
- Subsequent transaction does not inherit previous identity: `<PENDING>`
- Repeated transaction execution over PgBouncer port `6543`: `<PENDING>`
- `crickbro_ml_ro` `PRIVATE` match denial & write denial: `<PENDING>`

## 2. PostgREST Privilege Boundary Lockdown (`anon` & `authenticated` Denial)
*(Note: PostgREST requests are intentionally denied at the schema/table privilege boundary; `anon` and `authenticated` privileges are never granted.)*
- `GET /rest/v1/matches` (`anon` key): `<PENDING — expected 401/403/permission denied>`
- `GET /rest/v1/matches` (`authenticated` User A JWT): `<PENDING — expected denied at schema/table boundary>`
- `GET /rest/v1/saved_matches` (`authenticated` User B JWT): `<PENDING — expected denied at schema/table boundary>`

## 3. Application RLS Verification (`crickbro_app` via Spring Boot Staging API)
- User A creates `PRIVATE` match & `saved_matches` -> User B receives `403` / `0` rows: `<PENDING>`
