# Requirements: CrickBro Stage 1.5 — Stabilization & Security Foundation

**Defined:** 2026-12-10
**Core Value:** Every cricket match score, analytical statistic, tactical insight, and prediction surfaced to users must be backed by verified domain rules, honest error states, strict user-level security boundaries, and reproducible data.

## Stage 1.5 Requirements

Requirements for Stage 1.5 stabilization & security gate. Every requirement maps to an integer phase (`Phase 1`–`Phase 5`) in `.planning/ROADMAP.md`.

### Git Baseline & Packaging (`BASE`)

- [ ] **BASE-01**: Every modified tracked file (`32`) and untracked entry (`33` total: `12` non-`.planning/` + `21` `.planning/` docs) on `HEAD d85dfe7` undergoes exact file-by-file diff review (Task E) and is staged/committed ONLY via explicit file paths per approved commit group (never `git add .` / `-A` / `-u`), leaving `frontend design/` untouched, preserving `V1`–`V4`, and never claiming the working tree is clean while intentionally untouched entries remain.
- [ ] **BASE-02**: Production Spring Boot packaging isolates `io.zonky.test:embedded-postgres` so release/runtime JARs exclude embedded database binaries while `embedded-pg` local dev & test harnesses keep working (`@Profile("embedded-pg")`).
- [ ] **BASE-03**: Unused dependencies (`shared_preferences` in `frontend/pubspec.yaml` unless wired cleanly, or redundant stubs) are audited and stale project documentation (`README.md`, `docs/ARCHITECTURE.md`) aligns with Flutter + Spring Boot + Python Stage 2 direction without deleting user-owned archives.

### Backend Correctness, Bounded Queries & Validation (`BFIX`)

- [ ] **BFIX-01**: `TacticalEventExtractor`, `BowlingAllocationPredictor`, and `HistoricalTacticalService` share canonical `MatchPhase` & `DecisionCategory` constants/enums so historical tactical priors fire accurately instead of silently evaluating to `0.0`.
- [ ] **BFIX-02**: Remaining full-archive scans and N+1 loops in `PlayerMatchupService`, `BowlingAllocationPredictor`, `HistoricalTacticalService`, `WinProbabilityEvaluator` (bounded queries per batch of matches `O(1)` per batch / `O(M / B)` total instead of `O(M)` per-match N+1), and `PlayerDirectoryService` are replaced by bounded SQL-filtered queries and batched repository lookups.
- [ ] **BFIX-03**: `DiscoveryService.getPlayerProfile` uses `DismissalType.countsAsTeamWicket()` and `DismissalType.creditsBowler()`, handles `outs == 0` unbeaten average cleanly without returning total runs as batting average, and `HistoricalModels.ScenarioQueryRequest` supports 4-innings / >50-over Test match inputs cleanly.
- [ ] **BFIX-04**: Unbounded request fields (`AiChatRequest`, `CreateReelRequest`, `CreateCommentRequest`, `SendFanMessageRequest`, `ImportCricsheetRequest.sourceName`, `ReplayControlRequest.sourceName`, `UserPreferenceDto` lists) have explicit `@Size` bounds; `CricketDataOrgProvider` handles non-standard over strings safely; `StreamingMatchmakingService.sessions` evicts expired sessions; MDC `correlationId` appears in console log patterns.

### Security, Authentication & Supabase RLS (`SEC` / `RLS`)

- [ ] **SEC-01**: Spring Security OAuth2 Resource Server validates Supabase-issued JWTs using the signing algorithm verified against target Supabase config (Task A — supporting `ES256`/`RS256` JWKS with rotation or verified configured algorithm, never assuming without evidence), enforcing `iss`, `aud = authenticated`, `exp`/`nbf`, and canonical UUID `sub`; `user_profiles.id` equals the verified `sub` UUID across all ownership columns without surrogate divergence or caller-supplied `clientId` trust.
- [ ] **SEC-02**: Access policy enforces **public read** for genuinely public canonical cricket data (`GET /api/live-matches/**`, public `GET /api/matches/**`, `GET /api/intelligence/**`, `GET /api/historical/**` read queries, `GET /api/discovery/**`, `GET /api/reels/**`, `/actuator/health`) and requires verified JWT (`401` when absent/invalid) for all state-mutating endpoints, historical imports, local match creation/scoring/replays, match publishing, matchmaking, reporting, private matches, and private user resources (`403` on cross-user access), preventing indirect leakage via intelligence/discovery/match/replay endpoints. Swagger UI & OpenAPI docs are disabled by default in production/Supabase profiles while preserved in local/dev.
- [ ] **RLS-01**: Additive Flyway migration (`V5`, keeping `V1`–`V4` untouched and existing V3 rows/PKs intact) creates `user_profiles` (`id = sub` UUID) and `creator_follows`, adds nullable `owner_user_id` (`REFERENCES user_profiles(id)`) to strictly user-owned tables (`user_preferences`, `ai_conversations`, `reel_user_states`, `fan_connect_reports`, creator `reels`), and adds `created_by_user_id` + `visibility` (`'PUBLIC'`/`'PRIVATE'`) on `matches` — defaulting new user-created matches and replay imports to `'PRIVATE'` with explicit authenticated publishing, leaving `canonical_archive = true` matches unowned and publicly readable while protecting `PRIVATE` matches AND their child tables (`innings`, `ball_events`, `replay_sessions`) against direct or indirect access, with legacy `owner_user_id IS NULL` handling explicitly documented (Task D).
- [ ] **RLS-02**: Runtime DB role `crickbro_app` (`NOSUPERUSER`, `NOCREATEDB`, `NOCREATEROLE`, `NOBYPASSRLS`) is provisioned securely outside Flyway migrations (separate from `spring.flyway.user` migration credentials, verifying target Supabase role provisioning & pooling behavior in Task C before implementation), Flyway `V5` grants schema/table DML + sequence access to `crickbro_app` while revoking direct PostgREST `anon` / `authenticated` / `PUBLIC` access (after confirming Flutter uses Spring Boot exclusively in Task B), applies `ENABLE` + `FORCE ROW LEVEL SECURITY` across user-owned tables plus `matches`/`innings`/`ball_events`/`replay_sessions`, propagates identity via transaction-local `set_config('app.current_user_id', ..., true)` reset on commit/rollback, and is tested directly under `crickbro_app`.

### Flutter Integration, Truthfulness & Release Hardening (`FLUT`)

- [ ] **FLUT-01**: Silent catch-to-`SampleDataRepository` / fabricated fallbacks are removed across `AppState`, `InsightsTab`, `TeamProfileScreen`, and `ReelStageCard`; real backend HTTP/transport failures activate `DataFeedStatus.error` and actionable retry UI without misrepresenting mock data as live.
- [ ] **FLUT-02**: Unbacked Stage 2 features (`MatchPreviewScreen`, `SeriesHubScreen`, `PointsTableScreen`, AI mic/speaker voice controls, simulated Fan Connect / static Reels) remain preserved cleanly and explicitly distinguish demo/planned preview states from real persisted actions — never emitting false `'Report recorded'` or persisted confirmations on error.
- [ ] **FLUT-03**: `MatchSummaryModel.fromLocalJson` and `MatchCentreModel.fromLocalDetailJson` consume authoritative `battingFirstTeam`, `striker`, `nonStriker`, and `currentBowler` fields from backend JSON; `CrickbroApiService` parses pagination headers; `FixturesScreen` `_dayOffset` filtering and `SettingsScreen` profile interaction work accurately without breaking controls.
- [ ] **FLUT-04**: Flutter authenticates via Supabase Auth session flow, stores session tokens securely (`flutter_secure_storage`), attaches `Authorization: Bearer <token>` on API calls, handles `401`/expired sessions gracefully, adds `<uses-permission android:name="android.permission.INTERNET"/>` to `android/app/src/main/AndroidManifest.xml`, hardens release build signing/HTTPS config, and retains verified `package:flutter/material.dart` imports without mass refactoring.

### Cross-Stack Verification & Gates (`TEST`)

- [ ] **TEST-01**: Backend & Flutter tests cover tactical prior regression, bounded SQL query counts, `401`/`403` auth boundaries, actual `NOBYPASSRLS` Postgres RLS enforcement across two users, HTTP `200` + `401`/`503` Flutter widget rendering paths, and `fromLocalDetailJson` Team-B-bats-first parsing.
- [ ] **TEST-02**: JaCoCo (`backend`), `flutter test --coverage` (`frontend`), warning/error-gating analyzer verification (`flutter analyze --no-fatal-infos --no-pub`), and CI workflow run reproducibly from clean workspace as Stage 1.5 exit gate.

## Stage 2 Requirements (`v2` — Deferred, Not Executed in Stage 1.5)

Tracked to preserve full product architecture continuity while strictly outside Stage 1.5:

- **DATA-01**: Canonical `V6` cricket schema (`teams`, `venues`, `competitions`, `seasons`, `match_squads`, Super Over innings model, relaxed `batter_runs` range, raw Cricsheet JSON archive storage, `ingestion_jobs`).
- **DATA-02**: Async streaming/worker Cricsheet bulk ingestion pipeline supporting `balls_per_over`, multi-day dates, `powerplays`, `replacements`, and incremental dataset checkpoints.
- **ML-01**: Python ML pipeline with causal point-in-time feature extraction, match-grouped chronological train/val/test split, leakage guardrails, Brier/log-loss calibration, `ml_model_versions` registry, and FastAPI/gRPC inference integrated with Spring Boot.
- **MEDIA-01**: Real LLM companion integration, native STT/TTS, LiveKit/TURN Fan Connect transport, and object-storage video CDN for Reels.

## Traceability

| Requirement | Phase | Status |
|---|---|---|
| BASE-01 | Phase 1 (`Stage 1.5.0`) | Pending Approval |
| BASE-02 | Phase 1 (`Stage 1.5.0`) | Pending Approval |
| BASE-03 | Phase 1 (`Stage 1.5.0`) | Pending Approval |
| BFIX-01 | Phase 2 (`Stage 1.5.1`) | Pending Approval |
| BFIX-02 | Phase 2 (`Stage 1.5.1`) | Pending Approval |
| BFIX-03 | Phase 2 (`Stage 1.5.1`) | Pending Approval |
| BFIX-04 | Phase 2 (`Stage 1.5.1`) | Pending Approval |
| SEC-01 | Phase 3 (`Stage 1.5.2`) | Pending Approval |
| SEC-02 | Phase 3 (`Stage 1.5.2`) | Pending Approval |
| RLS-01 | Phase 3 (`Stage 1.5.2`) | Pending Approval |
| RLS-02 | Phase 3 (`Stage 1.5.2`) | Pending Approval |
| FLUT-01 | Phase 4 (`Stage 1.5.3`) | Pending Approval |
| FLUT-02 | Phase 4 (`Stage 1.5.3`) | Pending Approval |
| FLUT-03 | Phase 4 (`Stage 1.5.3`) | Pending Approval |
| FLUT-04 | Phase 4 (`Stage 1.5.3`) | Pending Approval |
| TEST-01 | Phase 5 (`Stage 1.5.4`) | Pending Approval |
| TEST-02 | Phase 5 (`Stage 1.5.4`) | Pending Approval |

**Coverage:**
- Stage 1.5 requirements: 17 total
- Mapped to phases: 17
- Unmapped: 0

---
*Requirements defined: 2026-12-10*
*Last updated: 2026-12-10 after Stage 1.5 plan definition*
