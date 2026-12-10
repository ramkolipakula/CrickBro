# CrickBro Supabase JWT Verification Specification (Stage 1.5)

## Task A Verification — Target JWT Configuration
- **Observed `.env` state:** `SUPABASE_JWT_ISSUER_URI`, `SUPABASE_JWKS_URI`, `SUPABASE_URL`, and `SUPABASE_JWT_SECRET` are not yet populated in the local `.env` file, so live remote `.well-known/jwks.json` inspection could not be executed offline.
- **Supported algorithms & key rotation:**
  - Supabase Auth projects issue asymmetric JWTs (`ES256` ECDSA P-256 or `RS256` RSA) verifiable via `https://<project-ref>.supabase.co/auth/v1/.well-known/jwks.json` (legacy projects may use `HS256`).
  - `SecurityConfig` configures `NimbusJwtDecoder.withJwkSetUri(jwksUri)` with explicit `JWSAlgorithm.ES256` and `JWSAlgorithm.RS256` support, bounded `3s` connect / `5s` read timeouts, and Nimbus `RemoteJWKSet` automatic `kid` cache-miss JWKS refresh for zero-downtime key rotation.
  - `HS256` symmetric secret fallback (`SUPABASE_JWT_SECRET`) is **blocked in `supabase` and `prod` profiles** unless `jwksUri` is configured; it is permitted only for local/test environments.
- **Mandatory claims validation (`OAuth2TokenValidator<Jwt>`):**
  1. `exp` and `nbf` enforced with `<= 30s` clock skew.
  2. `iss` must exactly equal `SUPABASE_JWT_ISSUER_URI` (`https://<project-ref>.supabase.co/auth/v1`).
  3. `aud` must contain `"authenticated"`.
  4. `sub` must parse strictly as a `java.util.UUID` (1:1 canonical mapping `jwt.sub == user_profiles.id == app.current_user_id`).
- **Startup fail-fast:** When `crickbro.security.jwt.enabled=true` (default), startup fails fast if neither `jwksUri` (required in `supabase`/`prod`) nor a valid non-empty local/test secret is configured.
