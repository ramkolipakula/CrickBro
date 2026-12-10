---
last_mapped_commit: d85dfe79ccd1265188c3628551d31b2ea7c2bb71
last_mapped_at: 2026-12-10
---
# External Integrations

**Analysis Date:** 2026-12-10

## APIs & External Services

**Live Cricket Telemetry:**
- **CricketData.org (`api.cricapi.com/v1`)** - Integrated via Spring `RestClient` in `backend/src/main/java/com/crickbro/cricketdata/CricketDataOrgProvider.java` and abstracted behind `CricketDataProvider`.
  - Endpoints consumed: `/currentMatches`, `/matches`, `/match_scorecard`, `/match_squad`, `/match_bbb`.
  - Caching & backoff: In-memory `CricketDataCacheService` (`AtomicReference` snapshot cache + `ConcurrentHashMap<String, CachedEntry<NormalizedMatchCentre>>`) with scheduled refreshes (`live-refresh-ms: 30000`, `upcoming-refresh-ms: 300000`, `recent-refresh-ms: 180000`, `match-centre-ttl-ms: 15000`, `failure-backoff-ms: 60000`).
  - Secret handling: `CRICKET_API_KEY` passed as URL query parameter `?apikey=...` (`CricketDataOrgProvider.java:240-243`); exceptions and notices are scrubbed by `redactApiKey()` and `sanitizeProviderMessage()`.
  - Operational constraint: When `CRICKET_API_KEY` is blank or matches placeholder values, provider is marked `UNCONFIGURED` and returns explicit empty lists with `FreshnessStatus.UNCONFIGURED` (`CricketDataCacheService.java:76-82`). Live provider calls were not executed during this static audit.

**Historical Cricket Data (Cricsheet):**
- **Manual JSON Import (`CricsheetParser`)** - Accepts Cricsheet-formatted JSON via `POST /api/replays/import`, `POST /api/replays/import/file`, and `POST /api/historical/import/batch` (`ReplayController.java`, `HistoricalController.java`).
- **Missing External Feed:** No automated Cricsheet HTTP fetcher, ZIP bundle extractor, scheduled downloader, or incremental checkpoint tracker exists (`CricsheetParser.java`).

**Unintegrated / Planned Services (`docs/EXTERNAL_SERVICES.md`):**
- **LLM Companion Provider (Gemini / OpenAI):** `NOT IMPLEMENTED`. `AiCompanionService.java` builds deterministic template replies grounded in DB/cache stats; there are zero external LLM HTTP calls.
- **LiveKit / WebRTC / TURN Media Server:** `NOT IMPLEMENTED`. `StreamingMatchmakingService.java` creates in-memory chat sessions with a simulated `'Rahul M. · IND'` peer and hardcoded YouTube-like mock highlight/stream URLs (`https://www.youtube.com/watch?v=live-crickbro-ind-aus`).
- **Voice STT / TTS (`AiChatScreen` / `ChatConversationScreen`):** `NOT IMPLEMENTED`. Mic/speaker buttons toggle local UI flags (`voiceListening`, `voiceSpeaking`) or offer a canned `'Use sample voice'` prompt.
- **Reel Video Media CDN / Storage:** `NOT IMPLEMENTED`. Reels reference 4 bundled static JPEG assets (`stadium_night`, `stadium_day`, `batsman_action`, `batsman_field`).

## Data Storage

**Primary Database (PostgreSQL / Supabase PostgreSQL):**
- Engine: PostgreSQL (`16-alpine` local Compose, `14.15` EmbeddedPostgres, Supabase PostgreSQL for remote deployment).
- Connection pool: HikariCP (`CrickBroHikariPool` max 10/min 2 by default; `CrickBroSupabasePool` max 5/min 1 under `supabase` profile in `application-supabase.yml:7-14`).
- Schema manager: Flyway (`V1__init_schema.sql` through `V4__stage1_query_indexes.sql`), `ddl-auto: validate` in Hibernate.
- Schema topology (13 tables total):
  - `matches`, `innings`, `ball_events`, `replay_sessions` (`V1` + `V2` alterations)
  - `players`, `player_aliases`, `player_matchup_stats`, `historical_tactical_events` (`V2`)
  - `reels`, `reel_comments`, `reel_user_states`, `ai_conversations`, `ai_messages`, `fan_connect_reports`, `user_preferences` (`V3`)
  - Query indexes added in `V4` (`idx_ball_events_bowler_player_id`, `idx_ball_events_lower_*`, `idx_matches_canonical_date_created`, etc.).
- Data limitations: No `teams`, `venues`, `competitions`, `users`, `ml_model_versions`, or `predictions` tables; raw Cricsheet JSON payloads are discarded on ingest (only `payload_sha256` is saved on `matches`).

**In-Memory Ephemeral Stores:**
- `CricketDataCacheService` - Live/upcoming/recent match cache + rate-limit counters.
- `StreamingMatchmakingService` - Active anonymous fan matchmaking sessions (`ConcurrentHashMap<String, FanSessionState>`) + `blockedPeers` set; lost on server restart and unshared across instances.

**Object / File Storage:**
- None configured. Multipart uploads (`spring.servlet.multipart.max-file-size: 5MB`) are processed synchronously in memory (`byte[]` / `String` parsing).

## Authentication & Identity

**Current State (`NOT IMPLEMENTED`):**
- Zero Spring Security filters, zero JWT verification, zero Supabase Auth (`GoTrue`) integration, and zero database Row-Level Security (RLS) policies in `V1`-`V4`.
- All API routes under `/api/**` are unauthenticated.
- Pseudonymous client tracking relies on caller-supplied `clientId` query/body strings (Flutter defaults unconditionally to `'crickbro-flutter-client'` in `frontend/lib/state/app_state.dart:23`).
- `user_preferences` table defaults to demo persona `'Arjun Kapoor'` / `'arjun.k@email.com'` when missing (`V3__fan_engagement_and_ai.sql:81-91`, `DiscoveryService.java:357-365`).
- Supabase connection in `application-supabase.yml` / `.env.example` assumes direct privileged Postgres credentials (`postgres.<ref>`), which bypass RLS unless session roles/claims are explicitly set per request.

## Monitoring & Observability

- **Spring Boot Actuator** (`application.yml:68-80`): Exposes only `health` and `info`; `show-components: always`, `show-details: never`, readiness/liveness probes enabled, DB health indicator enabled.
- **Request Correlation** (`RequestCorrelationFilter.java`): Reads/generates `X-Correlation-Id`, validates via regex `^[A-Za-z0-9._:-]{1,128}$`, echoes header, binds `correlationId` into SLF4J MDC.
- **Gaps:** Default Spring Boot console log pattern does not render `%X{correlationId}` (no `logging.pattern` or Logback XML config present); no Prometheus/Micrometer metrics endpoint, distributed tracing, or centralized log aggregation; Flutter has no crash reporting or analytics SDK.

## CI/CD & Deployment

- **CI/CD Pipelines:** `NOT IMPLEMENTED` (no `.github/workflows`, Jenkinsfile, or release pipeline in repository).
- **Containerization:** Only `docker-compose.yml` for local PostgreSQL 16 exists; no `Dockerfile` for backend or Flutter web build/serve.
- **Mobile Release Readiness:** `frontend/android/app/build.gradle.kts` lacks release signing and `frontend/android/app/src/main/AndroidManifest.xml` lacks `INTERNET` permission.

## Environment Configuration

**Templates (`*env.example` only; `.env` not inspected):**
- Root `.env.example` & `backend/.env.example` define: `POSTGRES_*`, `SUPABASE_DB_URL`, `SUPABASE_DB_USERNAME`, `SUPABASE_DB_PASSWORD`, `SUPABASE_DB_SSLMODE`, `CRICKBRO_DB_SCHEMA`, `DB_POOL_MAX_SIZE`, `DB_POOL_MIN_IDLE`, `BACKEND_PORT`, `CRICKBRO_CORS_ORIGINS`, `CRICKBRO_SEED_DEMO_DATA`, `CRICKET_API_KEY`, `CRICKET_API_BASE_URL`, `CRICKET_API_PROVIDER`.
- Backend imports `.env` / `../.env` optionally via `spring.config.import` (`application.yml:7-10`). Note: PgBouncer transaction pooler (port `6543`) requires manual `prepareThreshold=0` query parameter on `SUPABASE_DB_URL` per comment in `.env.example:10`.

## Webhooks & Callbacks

- None implemented or consumed.

---

*External integrations analysis: 2026-12-10*
