# Phase 23 Evidence Template — Live JWT / JWKS & Authorization Verification

**Status:** `NOT RUN — Awaiting Part B Staging Authorization`
**Environment:** Staging Spring Boot + Staging Supabase Auth (`<STAGING_PROJECT_REF>`)

| Test Case | Expected Status | Observed Status | Notes |
|---|---|---|---|
| Valid `ES256`/`RS256` Supabase JWT | `200 OK` | `<PENDING>` | — |
| Expired JWT (`exp` in past) | `401 Unauthorized` | `<PENDING>` | JSON `ApiErrorResponse` |
| Wrong `iss` claim | `401 Unauthorized` | `<PENDING>` | — |
| Wrong `aud` claim (`!= authenticated`) | `401 Unauthorized` | `<PENDING>` | — |
| Unknown `kid` in JWT header | `401 Unauthorized` | `<PENDING>` | — |
| JWKS `kid` rotation refresh | `200 OK` | `<PENDING>` | Zero-downtime refresh |
| Regular user -> `/api/historical/ingestion-jobs` | `403 Forbidden` | `<PENDING>` | — |
| Spoofed `user_metadata.role="admin"` -> admin endpoint | `403 Forbidden` | `<PENDING>` | — |
| Trusted `app_metadata.role="admin"` -> admin endpoint | `200 OK` | `<PENDING>` | — |
