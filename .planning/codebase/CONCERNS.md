---
last_mapped_commit: d85dfe79ccd1265188c3628551d31b2ea7c2bb71
last_mapped_at: 2026-12-10
---
# Codebase Concerns

**Analysis Date:** 2026-12-10

## Tech Debt

- **Silent Error Masking Behind Demo Data Across Flutter UI:** `AppState.refreshHomeDashboard` (`frontend/lib/state/app_state.dart:112-123`), `AppState.loadMatchCentre` (`171-181`), `loadReels` (`240`), `InsightsTab` (`insights_tab.dart:67-113`), `TeamProfileScreen` (`team_profile_screen.dart:35-50,109`), and `ReelStageCard` (`reel_viewer_screen.dart:584-631`) catch HTTP/backend errors and silently substitute `SampleDataRepository` fixtures or fabricated numbers. `DataFeedStatus.error` (`app_state.dart:14`) is unreachable dead code.
- **Unfinished Features & Hardcoded UI Screens in Flutter:** `FixturesScreen` (`_dayOffset` buttons update label only without filtering `filtered`), `MatchPreviewScreen` (`58%/42%` win prob, `'W W L W W'`, local-only `_reminderSet`), `SeriesHubScreen` (hardcoded Border-Gavaskar Trophy), `PointsTableScreen` (hardcoded ICC Champions Trophy), `PlayerProfileScreen` (local-only `'Follow player'`), `AiChatScreen`/`ChatConversationScreen` (mock mic UI & no-op TTS `onToggleSpeak: () {}`), `SettingsScreen` (non-interactive profile chevron; 6/5 hardcoded pickers).
- **Single-Tenant / Demo Persona Baked into Database DDL & Services:** `V3__fan_engagement_and_ai.sql:81-91` and `DiscoveryService.java:357-365` auto-create default user `'Arjun Kapoor'` / `'arjun.k@email.com'` on `GET /api/preferences`; `reels.following_creator` (`V3:18`) mutates creator follow state globally for all users (`ReelsService.java:290-295`); Flutter hardcodes `'crickbro-flutter-client'` (`app_state.dart:23`).
- **Stale Documentation & Abandoned Artifacts:** `README.md` and `docs/ARCHITECTURE.md` still describe React 19 + Vite; `docs/FEATURE_AUDIT.md` mixes older and uncommitted Iteration-1/Stage-1 status claims; `frontend design/` holds 40+ orphaned React/Vite subprojects.
- **Unused Dependencies & Packaging Debt:** `io.zonky.test:embedded-postgres:2.1.0` sits in `compile` scope in `backend/pom.xml:77-80`; `shared_preferences: ^2.3.3` is declared in `frontend/pubspec.yaml:15` with zero imports across `frontend/lib/`.

## Known Bugs

- **Tactical Prior String Mismatch Silently Disables Historical Calibration:** `TacticalEventExtractor.java:311-355` persists categories `"DEATH_BOWLER_DEPLOYED"` / phase `"MIDDLE_OVERS"`, whereas `BowlingAllocationPredictor.java:335-347` filters for `"STRIKE_BOWLER_DEATH"`, `"DEATH_BOWLING_OPTION"`, and `"TEST_MIDDLE"`. `HistoricalTacticalService.java:336-347` also switches on obsolete strings (`"OPENING_NEW_BALL"`, `"MIDDLE_OVERS_CONTROL"`). As a result, `strikeBowlerDeathShare` always evaluates to `0.0`.
- **Flutter Local Match Adapter Mismatches Batting Order & Strike State:** `MatchCentreModel.fromLocalJson` / `fromLocalDetailJson` (`frontend/lib/data/models/match_models.dart:149, 590`) assigns innings team via `i.isOdd ? teamA : teamB` (fails when `teamB` bats first or on Test follow-on), picks first 2 non-out batters instead of tracking `striker`/`nonStriker`, and uses `bowling.last` instead of active mid-over bowler.
- **Discovery Batting Average & Dismissal Bugs:** `DiscoveryService.java:206` computes `avg = outs > 0 ? ... : runs` (reporting unbeaten runs as batting average when 0 outs), and `197-201` counts non-bowler dismissals (`RETIRED_OUT`, `OBSTRUCTING_THE_FIELD`) toward bowler wickets.
- **Scenario Search Validation Rejects Test Cricket:** `HistoricalModels.ScenarioQueryRequest` (`HistoricalModels.java:17-18`) enforces `@Min(1) @Max(2) int inningsNumber` and `@Max(50) double oversRemaining`, blocking 3rd/4th innings and >50-over Test queries even though `V2` and `MatchEngine` support 4 innings and Test declarations.
- **Provider Ingestion Edge Bugs:** `CricketDataOrgProvider.java:368` throws `NumberFormatException` on non-numeric over strings (`"12"` vs `"12.3"` assumption); `getBallByBall` (`187-198`) collapses extras and dismissal kinds; `currentBatters` (`576-583`) infers crease batters from first 2 non-out rows.
- **Release Android Network & Signing Bugs:** `frontend/android/app/src/main/AndroidManifest.xml` omits `android.permission.INTERNET` (only present in `debug/AndroidManifest.xml`), breaking HTTP calls in Android release builds; `build.gradle.kts:36` signs release builds with debug keys; base URL defaults to cleartext `http://10.0.2.2:8080`.
- **`flutter analyze` Failure on Current SDK:** `flutter analyze --no-pub` exits `1` with `46` `deprecated_member_use` infos (`package:flutter/material.dart` deprecated on Flutter `3.47+` / observed `3.50.2`).

## Security Considerations

- **Complete Absence of Authentication & Authorization (CRITICAL):** Zero Spring Security, zero JWT signature verification, zero Supabase Auth (`GoTrue`), and zero DB Row-Level Security (RLS) in `V1`–`V4`. All `/api/**` endpoints (match mutation, Cricsheet import, reel publishing/reporting, AI conversations, matchmaking, preferences, evaluation) are publicly open without authentication or ownership checks (`clientId` is caller-forged; `ai_conversations` lacks even `client_id`).
- **Over-Privileged Supabase Schema / Connection Model:** `application-supabase.yml` expects direct DB admin credentials (`postgres.<ref>`) that bypass Supabase RLS, while default `CRICKBRO_DB_SCHEMA=public` (`application.yml:36`) exposes tables without RLS DDL.
- **Incomplete Bean Validation Bounds:** While some Stage 1 DTOs add `@Size`, `AiChatRequest`, `CreateReelRequest`, `CreateCommentRequest`, `SendFanMessageRequest`, and `ImportCricsheetRequest.sourceName` accept unbounded strings; `UserPreferenceDto` collection sizes/elements lack validation bounds.
- **API Key in Query String:** `CricketDataOrgProvider` sends `CRICKET_API_KEY` via `?apikey=...` query string (mitigated locally by `redactApiKey()` / `sanitizeProviderMessage()`, still exposed to upstream/proxy access logs).

## Performance Bottlenecks

- **Full-Archive In-Memory Joins in Analytics Services:**
  - `PlayerMatchupService.analyzeMatchup()` (`PlayerMatchupService.java:120-138`) loads all `canonical_archive = true` matches then fetches all `player_matchup_stats` rows via `findByMatchIdIn(...)` before filtering by batter/bowler in Java. Called per active pair in loops from `BowlingAllocationPredictor.java:297`, `KeyOverAnalyzer.java:109`, and `HistoricalTacticalService.java:191`.
  - `HistoricalTacticalService.searchInternal()` (`120-150`) loads all canonical matches and `historical_tactical_events` before scoring in memory, plus triggers repeated `analyzeMatchup` full scans per precedent.
  - `WinProbabilityEvaluator.evaluateArchive()` (`WinProbabilityEvaluator.java:88-115`) executes N+1 `innings` + `ball_events` queries per canonical match across all archive rows.
- **Unindexed Substring Search & In-Memory Paging:** `PlayerDirectoryService.searchPlayers()` (`148-168`) uses leading-wildcard `LIKE '%norm%'` (defeating B-tree index `idx_players_normalized_name`) and slices pages in Java.
- **Unbounded Collections & Non-Paginated Endpoints:** `StreamingMatchmakingService.sessions` grows unbounded in memory without TTL eviction; `DiscoveryService.search()` hard-caps `.limit(15)` without pagination; `MatchController` / `DiscoveryService` endpoints on local/provider details lack event paging inside `MatchCentre` payloads.

## Fragile Areas

- **Unbounded 7+ Batter Runs & Super Overs Rejected by Core Schema/Engine:** `V1__init_schema.sql:38` and `MatchEngine.java:430` enforce `batter_runs BETWEEN 0 AND 6` (failing on rare 7+ overthrow runs); `V2:65-80,103,133` restrict `innings_number BETWEEN 1 AND 4` without Super Over modeling (`CricsheetParser.java:113-118` skips `super_over: true` innings).
- **Missing Uniqueness & Foreign-Key Integrity in Historical Tables:** `matches.cricsheet_match_id` and `matches.payload_sha256` have non-unique indexes (allowing duplicate inserts under concurrent ingestion; `cricsheet_match_id` is passed as `null`); FKs on `ball_events.*_player_id` and `player_matchup_stats.*_player_id` (`V2:83-86,104-105`) lack `ON DELETE` rules, blocking player merges/deletes; raw Cricsheet JSON is discarded on ingest.
- **Stateless Scaling Blockers:** `ReplayService.scheduledFutures`, `CricketDataCacheService` snapshots, and `StreamingMatchmakingService.sessions` live strictly in JVM memory.

## Scaling Limits

- Synchronous 5MB multipart Cricsheet batch import (`application.yml:11-14`) cannot scale to full Cricsheet archives (thousands of matches / hundreds of thousands of deliveries) without async queue + streaming parser + PostgreSQL `COPY`/batch insert.
- `CrickbroApiService` ignores backend pagination headers (`X-Page`, `X-Total-Elements`, `X-Total-Pages`) and only requests page `0`.

## Dependencies at Risk

- `io.zonky.test:embedded-postgres:2.1.0` shipped in `compile` scope bloat & native binary surface (`backend/pom.xml:77-80`).
- No automated vulnerability scanning (OWASP Dependency-Check / Dependabot / `pub outdated`) configured in CI/build.

## Missing Critical Features

- **Real ML Infrastructure (`NOT IMPLEMENTED`):** No Python pipeline, no training dataset builder, no time-based / match-grouped train-validation split, no leakage guardrails, no model registry/artifact versioning, no calibration/inference service (`WinProbabilityService` is hand-tuned heuristics evaluated against 4 synthetic JSON fixtures).
- **Normalized Core Cricket Entities (`NOT IMPLEMENTED`):** No `teams`, `venues`, `competitions`, `seasons`, `match_squads`, `users`, or `ingestion_jobs` tables.
- **Real Media & Live Fan Comms (`NOT IMPLEMENTED`):** No HLS/WebRTC video streams, no TURN/LiveKit signaling (uses fake simulated peer `'Rahul M. · IND'`), no real speech-to-text/TTS, and UI lacks routes for local match scoring, Cricsheet upload, `TacticalPrecedents`, and evaluation dashboards.

## Test Coverage Gaps

- Zero coverage reporting configured (no JaCoCo, no Flutter LCOV).
- Zero live Supabase TLS/pooler integration tests in automated suite; Testcontainers falls back silently to `EmbeddedPostgres 14.15` when Docker is absent.
- Zero Flutter widget tests exercise HTTP `200` real API payloads or error states (all 5 widget test files inject HTTP `503` mocks).
- Zero tests cover Super Overs, retired hurt/retired out vs not-out wickets, >6 runs per delivery, Cricsheet bulk batch >5MB, concurrency races across `StreamingMatchmakingService`, or authentication/RLS enforcement.

---

*Concerns analysis: 2026-12-10*
