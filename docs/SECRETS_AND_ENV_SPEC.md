# CrickBro — Production Secrets & Environment Specification

All production secrets must be injected via Cloud Secret Manager / Platform Env Vars / CI Encrypted Secrets — **never** baked into container images or committed to Git.

## 1. Spring Boot Backend (`SPRING_PROFILES_ACTIVE=supabase`)

| Variable | Required | Default (Prod Profile) | Sensitivity | Notes |
|---|---|---|---|---|
| `SUPABASE_DB_URL` | Yes | — | Secret/Config | `jdbc:postgresql://...pooler.supabase.com:6543/postgres?prepareThreshold=0&sslmode=require` |
| `SUPABASE_DB_USERNAME` | Yes | — | Config | `crickbro_app` (`NOSUPERUSER NOBYPASSRLS`) |
| `SUPABASE_DB_PASSWORD` | Yes | — | **Secret** | Generated high-entropy password |
| `SUPABASE_MIGRATION_URL` | Migrations | — | Secret/Config | Direct/Session port `5432` (`?sslmode=require`) for Flyway DDL owner |
| `SUPABASE_MIGRATION_USERNAME` | Migrations | — | Config | Schema owner role (never `crickbro_app`) |
| `SUPABASE_MIGRATION_PASSWORD` | Migrations | — | **Secret** | Migration owner password |
| `SUPABASE_JWKS_URI` | Yes | — | Config | `https://<project-ref>.supabase.co/auth/v1/.well-known/jwks.json` (`ES256`/`RS256`) |
| `SUPABASE_JWT_ISSUER_URI` | Yes | — | Config | `https://<project-ref>.supabase.co/auth/v1` |
| `CRICKBRO_DB_SCHEMA` | Yes | `crickbro` | Config | Target PostgreSQL schema |
| `CRICKBRO_CORS_ORIGINS` | Yes | — | Config | Explicit `https://` origin(s); no `*` or `localhost` |
| `CRICKBRO_PROXY_TRUST_ENABLED` | Yes | `true` | Config | Enables CIDR-based `TrustedProxyForwardedHeaderFilter` |
| `CRICKBRO_TRUSTED_PROXY_CIDRS` | Yes | `127.0.0.1/32` | Config | Explicit IPv4/IPv6 CIDRs (rejects `/0` wildcards) |
| `CRICKBRO_SWAGGER_ENABLED` | Yes | `false` | Config | Must remain `false` in prod |
| `CRICKBRO_ML_ENABLED` | Yes | `false` | Config | Remains `false` until Phase 28 Go/No-Go + `PromotionApproval` |
| `CRICKBRO_ML_BASE_URL` | If ML used | `http://ml:8000` | Config | Private VPC URL only |
| `CRICKBRO_REGISTRY_ADMIN_TOKEN` | Yes (with ML) | `""` | **Secret** | Shared bearer token for `/registry/refresh` & `/registry/rollback` |
| `CRICKBRO_TOURNAMENT_SIM_AUTH_TOKEN` | Yes (with ML) | `""` | **Secret** | Shared bearer token for `/predict/tournament-intelligence` |
| `CRICKET_API_KEY` | Optional | `""` | **Secret** | Server-side CricketData.org key |
| `CRICKET_API_POLLING_ENABLED` | Yes | `false` | Config | Default `false`; enable on at most 1 leader replica with valid budget |
| `CRICKET_API_DAILY_HARD_LIMIT` | If polling | `0` | Config | Fails closed for polling when `<= 0` |
| `CRICKET_API_RESERVE_HITS` | If polling | `20` | Config | Reserved for on-demand requests |

## 2. Python FastAPI ML Service (`ml/Dockerfile`)

| Variable | Required | Default | Sensitivity | Notes |
|---|---|---|---|---|
| `CRICKBRO_ML_ENABLED` | Yes | `false` | Config | Remains `false` until explicit Phase 28 promotion |
| `CRICKBRO_TOURNAMENT_SIM_ENABLED` | Yes | `false` | Config | Disabled by default |
| `CRICKBRO_MODEL_REGISTRY_PATH` | Yes | `/app/artifacts/registry.json` | Config | Atomic pointer file |
| `CRICKBRO_ARTIFACT_ROOT` | Yes | `/app/artifacts` | Config | Path-traversal confined root |
| `CRICKBRO_REGISTRY_POLL_INTERVAL_SECONDS` | Yes | `1.0` | Config | Multi-replica convergence polling |
| `CRICKBRO_REGISTRY_ADMIN_TOKEN` | Yes | — | **Secret** | Constant-time `hmac.compare_digest` check |
| `CRICKBRO_TOURNAMENT_SIM_AUTH_TOKEN` | Yes | — | **Secret** | Constant-time `hmac.compare_digest` check |
| `CRICKBRO_ML_RO_DSN` | Training only | — | **Secret** | Read-only `crickbro_ml_ro` PostgreSQL DSN (Port `5432`) |

## 3. Flutter Release Builds (`--dart-define`)

- `CRICKBRO_API_BASE_URL`: Required `https://` backend API URL (validated at runtime in `kReleaseMode`).
- `SUPABASE_URL`: Required `https://<project-ref>.supabase.co` URL.
- `SUPABASE_ANON_KEY`: Public Supabase anon key only (**never** `service_role` key).
- **Android Release Signing:** `frontend/android/key.properties` + `.jks` upload keystore injected ephemerally in CI only (excluded by `.gitignore` and `.dockerignore`).
