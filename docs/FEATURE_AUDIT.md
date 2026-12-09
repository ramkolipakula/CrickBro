# CrickBro — Repository Feature Audit

**Audit Date:** 2026-12-06  
**Audited Commit:** `fb0442b` (pre-Phase 1 baseline)  
**Audit Method:** Full inspection of all 186 tracked backend, frontend, database migration, configuration, and test files, plus execution of baseline Maven (`mvnw.cmd test`, `mvnw.cmd package -DskipTests`) and frontend (`npm test`, `npm run build`) suites.

---

## Baseline Build & Test Execution

| Suite | Command | Result | Notes |
|---|---|---|---|
| Backend Tests | `.\mvnw.cmd test` | **PASS** (36/36 tests, 0 failures, 0 errors, 0 skipped) | Uses EmbeddedPostgres fallback (`PostgresIntegrationTestSupport`) because Docker is not installed on host. Compiled with `jdk17-fallback` (OpenJDK 17.0.21 active; `pom.xml` targets Java 21 when JDK 21+ is active). |
| Backend Package | `.\mvnw.cmd package -DskipTests` | **PASS** (exit 0) | Produces `crickbro-backend-1.0.0-SNAPSHOT.jar`. |
| Frontend Tests | `npm test` (`vitest run`) | **PASS** (17 files, 33/33 tests) | Runs in jsdom with mocked `cricketApi` responses. |
| Frontend Build | `npm run build` (`tsc -b && vite build`) | **PASS** (exit 0) | TypeScript strict build + Vite bundle (`vendor-three` chunk is 1,066.85 kB). |

---

## Classification Legend

- **Implemented and verified:** End-to-end persistence/domain/API/UI implemented and verified by automated tests against real logic.
- **Implemented but incomplete:** Core structure exists, but missing required capabilities, format coverage, accuracy checks, or truthful UI wiring.
- **UI only:** Visual layout/controls exist without real backend persistence or domain logic.
- **Mock/demo only:** Driven by hardcoded fictional arrays, SVG animations, or client-only state.
- **Not implemented:** Capability does not exist yet in backend or frontend.
- **Blocked by external provider or infrastructure:** Requires external API key, media infrastructure, or credentials not configured in environment.

---

## Component-by-Component Audit (Explicitly Required Targets + Full Repo)

### 1. Backend Services & Domain Engine

| Component / File | Classification | Detailed Findings & Gaps |
|---|---|---|
| `CricketDataOrgProvider` | **Implemented but incomplete** (live calls require `CRICKET_API_KEY`) | Real REST integration with CricAPI v1 (`/currentMatches`, `/matches`, `/match_info`, `/match_scorecard`, `/match_bbb`, `/match_squad`). Keeps `CRICKET_API_KEY` server-side. Properly detects HTTP 429 and quota exhaustion (`hitsToday > hitsLimit`). **Gaps:** (1) `buildMatchCentre()` computes `target` only for `T20`/`ODI` `currentInningsNum == 2` using `inn1Runs + 1`, failing on Test 3rd/4th innings lead/targets; (2) `getBallByBall()` drops wides/noballs/byes/leg-byes breakdown and dismissal type; (3) does not expose historical player-vs-player endpoints (CricAPI v1 does not provide granular delivery-level H2H history). |
| `CricketDataCacheService` | **Implemented and verified** | Thread-safe in-memory caching for live/upcoming/recent buckets and match centres, scheduled refresh (`@Scheduled`), exponential failure backoff, and stale-cache preservation during rate limits or provider errors. When unconfigured, returns explicit `FreshnessStatus.UNCONFIGURED` with empty lists (never fabricates scores). |
| `MatchEngine` (`MatchState`, `InningsState`, `BallEvent`) | **Implemented but incomplete** | Pure, deterministic, immutable T20 ball-by-ball engine. Correctly handles wides, no-balls, byes, leg-byes, strike rotation, end-of-over swap, non-striker run-outs, bowler wicket credit, 10-wicket innings completion, chase target detection, and tie/win margin summaries. **Gaps:** Hardcoded to 2 innings (`innings1`, `innings2` only); no Test multi-innings (1..4), no declarations, no follow-on, no draw, no Test/4-day rules; `DismissalType` omits `retired hurt`, `retired out`, `obstructing the field`, `hit the ball twice`, `timed out`; `ExtraType` does not support `penalty` extras or combined `noball + legbye/bye` breakdown retention. |
| `CricsheetParser` | **Implemented but incomplete** | Parses Cricsheet v1.0.0/v1.1.0 JSON for `T20`/`IT20` only, skipping super overs and inferring `nextBatter`. **Gaps:** Explicitly rejects `ODI`, `ODM`, `TEST`, `MDM`; ignores `info.registry.people` (canonical player IDs), `info.event.name`, `info.season`, `info.outcome`, `innings[].declared`, `innings[].forfeited`, `wickets[].fielders`, `extras.penalty`; no batch/`.zip` import; no duplicate payload detection (`ReplayService.importCricsheetMatch` creates duplicate match rows if the same file is imported twice). |
| `BowlingQuotaCalculator` | **Implemented but incomplete** | Converts `NormalizedMatchCentre` and `MatchState` into `MatchSituation`. **Bugs/Gaps:** (1) `fromMatchCentre()` falls back `maxOvers` to `20` when `centre.maxOvers()` is `null` (which happens on `TEST` matches!), causing Test matches to be analyzed as 20-over T20s with a 4-over bowler cap; (2) `fromLocalMatchState()` classifies `maxOvers <= 20 ? T20 : ODI`, ignoring `TEST`; (3) `computeBowlerQualityScore()` returns `0.0` for unbowled squad players (`legalBallsBowled <= 0`), which outranks established bowlers having a tough spell (`quality < 0.0`). |
| `BowlingAllocationPredictor` | **Implemented but incomplete** | Searches up to 5 remaining overs respecting remaining quotas, `currentlyMidOver`, and no-consecutive-overs constraint, producing softmax-weighted sequences and per-over distributions. **Gaps:** Ignores batter-vs-bowler historical matchups, ignores historical tactical allocation patterns, assigns `0.0` baseline quality to unbowled squad players (allowing keepers/openers to rank above frontline bowlers), and misapplies limited-overs quotas to Test matches. |
| `KeyOverAnalyzer` | **Implemented but incomplete** | Dynamically scores remaining overs using expected runs, expected wickets, and simulated win-probability swing without hardcoding Over 19. **Gaps:** Uses T20-centric `avgBatterSr / 135.0` aggression factor (broken for ODI/Test), ignores batter-vs-bowler historical matchup evidence, and lacks historical phase outcome comparison. |
| `WinProbabilityService` | **Implemented but incomplete** | Transparent DLS-resource logistic baseline for T20/ODI with over-by-over trend and turning points. **Gaps:** (1) Reuses limited-overs formula for Test cricket (invalid for multi-innings Tests with draws); (2) No offline evaluation/backtesting pipeline (no Brier score, log loss, calibration bins, or format/phase metrics). |
| `HistoricalScenarioService` | **Implemented but incomplete** | Feature-based nearest-neighbor search across persisted PostgreSQL matches (`oversRemaining`, `wicketsRemaining`, `score`, `target`, `requiredRunRate`). **Gaps:** Loads ALL `ball_events` across all matches into memory (`findAllByOrderByMatchIdAscInningsNumberAscEventSequenceAsc()`) on every request; only supports T20/ODI (`<=20` vs `>20`); no Test support; no competition/season/date filters; no deduplication of repeated Cricsheet imports; no tactical event extraction. |
| `MatchService` & `ReplayService` | **Implemented and verified** | Pessimistic row-locked (`findByIdForUpdate`) idempotent ball submission with DB uniqueness constraints; async `FAST`, synchronous `STEP`, `FULL`, `DETERMINISTIC`, `PAUSE`, and `RESET` replay over Cricsheet JSON. **Gaps:** No duplicate-match detection on Cricsheet import; no batch Cricsheet import. |
| **Player Matchup Analytics (A2)** | **Not implemented** | No `players` / `player_aliases` identity model, no `ball_events` batter/bowler indexes, no matchup aggregation service, and no matchup REST API. |
| **Historical Tactical Decisions (A3)** | **Not implemented** | No structured tactical event model, no extraction of bowling changes / death-over reservations / acceleration / consolidation, and no precedent search endpoint. |
| **Win Prob Evaluation Pipeline (A6)** | **Not implemented** | No snapshot generator, Brier score, log loss, calibration check, or backtest report. |
| **AI Cricket Companion "Bro" (Module D)** | **Not implemented** | No backend LLM integration, no tool-calling endpoints (`get_current_match_state`, etc.), no STT/TTS, no conversation/message persistence. |
| **Live Creator Streaming (Module B)** | **Not implemented** | No media provider integration (LiveKit/Agora/Mux/IVS), no stream lifecycle, room/token creation, viewer presence, stream chat, or moderation tables/APIs. |
| **Random Fan Connections (Module C)** | **Not implemented** | No Spring WebSocket, no Redis presence/matchmaking queue, no WebRTC signaling, no matchmaking state machine, no block/report/safety enforcement. |
| **Auth / User Profiles (Phase 5)** | **Not implemented** | No authentication, user accounts, roles, or persistent creator/fan profiles. |

---

### 2. Database Schema (`V1__init_schema.sql`)

| Table / Area | Classification | Detailed Findings & Gaps |
|---|---|---|
| `matches`, `innings`, `ball_events`, `replay_sessions` | **Implemented but incomplete** | Clean Flyway PostgreSQL schema with idempotency constraints (`uq_ball_events_match_idempotency`, `uq_ball_events_match_innings_seq`). **Gaps:** `innings_number CHECK (IN (1,2))` blocks Test innings 3 & 4; `overs_per_innings` cannot be NULL for Test; missing `format`, `competition`, `season`, `outcome_type`, `winner_team`, `result_summary`, `payload_sha256`, `canonical_archive`; missing `declared`/`follow_on` on `innings`; missing `players`, `player_aliases`, `player_matchup_aggregates`, `historical_tactical_events`; missing `(batter, bowler)` indexes on `ball_events`. |

---

### 3. Frontend Pages & Key Components

| Page / Component | Classification | Detailed Findings & Gaps |
|---|---|---|
| `HomePage` (`/`) | **Implemented but incomplete** | Renders hero, featured match poster, and 4 horizontal rails. **Critical issue:** When backend returns `configured: false` or empty `liveMatches` (200 OK), lines 45–50 silently overwrite the real response with `MOCK_LIVE_DASHBOARD` (`Arjun Verma on 99*`) without flagging fallback! Also `TUNNEL_HIGHLIGHTS`, `TUNNEL_TRENDING_MOMENTS`, `TUNNEL_STORIES` contain static fictional copy. |
| `LiveDiscoveryPage` (`/matches`) | **Implemented but incomplete** | Category tabs, format filters, competition filter, freshness telemetry, and unconfigured banner work when backend responds. **Issue:** Silently switches to `MOCK_LIVE_DASHBOARD` on network catch (flagged via `Simulated feed` badge, though the banner could be misread as real matches if user doesn't notice). |
| `LiveMatchCentrePage` (`/live/:matchId`) | **Implemented but incomplete** | Real scorecard, bowling quota, ball-by-ball, win probability, key over, Momentum River, and Kohli spotlight. **Issues:** (1) On API failure for a real `matchId`, `catch` silently replaces it with `MOCK_MATCH_CENTRE` (`India vs Australia`); (2) includes client-only `"LIVE EVENT TRIGGER"` fake ball buttons directly inside live match view; (3) `WagonWheelAndPitchMap` renders static `SAMPLE_SHOT_TRAJECTORIES` even on live/real matches because provider/Cricsheet lacks spatial coordinates, without clearly labeling it illustrative; (4) lacks Test 4-innings / draw / declaration display and real batter-vs-bowler matchup lookup. |
| `IntelligencePage` (`/intelligence`) | **Implemented but incomplete** | Connects to live and local matches via `getLiveIntelligence` / `getLocalIntelligence`, plus clearly labeled Sample Chase mode. **Critical issue:** Embeds `HeadToHeadFightCard`, which displays **100% hardcoded fictional numbers** (`Arjun Verma vs Mitchell Starc`, `198.4 Death Strike Rate`, `183.3 Pace Strike Rate`). Lacks real batter-vs-bowler historical analytics, tactical decision precedents, and win-probability calibration/backtesting UI. |
| `HistoricalScenariosPage` (`/scenarios`) | **Implemented and verified (T20/ODI only)** | Real search form connected to `/api/historical/scenarios/search` and local archive list. Missing Test support, competition/season/date filters, tactical precedent explorer, and matchup search navigation. |
| `HistoricalReplayPage` (`/replay`, `/replay/:matchId`) & `ReplayResultsPage` | **Implemented and verified (T20 only)** | Real Cricsheet upload/paste import, step/fast/full/reset controls, polling, and reconstructed scorecards + event log. Missing ODI/Test import, `.zip`/batch import, and duplicate import feedback. |
| `DashboardPage` (`/simulation`), `CreateMatchPage` (`/matches/new`), `MatchDetailsPage` (`/matches/:matchId`) | **Implemented and verified (T20/limited-overs)** | Full custom match creation, idempotent ball scoring, scorecard updates, intelligence, and similar match tabs. Missing Test match creation/declaration/follow-on/draw controls. |
| `OpeningCinemaScene` | **Implemented (UX showcase)** | 13.5s GSAP + Three.js/R3F stadium intro with audio unlock gate, `Skip`, reduced-motion static fallback, and `Navbar` replay hook. (`OpeningCurtain` also exists as unused legacy component.) |
| `ReelsPage` (`/reels`) | **Mock/demo only** | Pure SVG ball-flight animation over 3 hardcoded fictional clips (`CRICKET_REELS`). Zero real live streaming, zero media SDK, zero chat/moderation. |
| `BroZonePage` (`/bro-zone`) | **Mock/demo only** | Local React `useState` wave buttons, fictional `SHOT_CALLS`, hardcoded poll (`Hazlewood / Cummins / Starc`), and local-only `Dugout Chatter`. Zero WebSocket, WebRTC, matchmaking, or safety controls. |
| `PlayerBiopicPage` (`/players`, `/players/:playerId`) | **Mock/demo only** | Hardcoded fictional profile (`Arjun Verma`) and static `Mitchell Starc` profile with hardcoded curves/milestones. |
| `TrophyCabinetPage` (`/cabinet`) | **Mock/demo only** | Hardcoded `INITIAL_TROPHIES` with local-only unlock state (`useState`). |
| `Navbar` & `Layout` | **Implemented but incomplete** | Note that `tailwind.config.js` switched colors to dark `"Stadium at Night"`, while Section 9 of the specification highlights beginner clarity, avoiding unexplained metrics, and eliminating vague scene navigation labels (`The Tunnel`, `War Room`, `Bro Zone`) or unexplained stats. |

---

## Summary Priority Matrix & Post-Phase 1 Status

1. **Phase 1 Completed & Verified (2026-12-06):**
   - `MatchEngine`, `MatchState`, `InningsState`, `BallEvent`: **Implemented and verified** for **T20**, **ODI**, and **Test (4 innings)** — includes `declareInnings`, `enforceFollowOn`, `concludeAsDraw`, `concludeNoResult`, `concludeLimitedOversInnings` (rain/DLS curtailment), `RETIRED_HURT` vs `RETIRED_OUT`, Law 37 dismissals, `PENALTY` extras, and bowler wicket-credit attribution.
   - `CricsheetParser`, `PlayerDirectoryService`, `HistoricalIngestionService`, `ReplayService`: **Implemented and verified** across `T20`, `IT20`, `ODI`, `ODM`, `TEST`, `MDM`, `registry.people`, competition/season metadata, SHA-256 deduplication (`canonical_archive`), and multi-file/`.zip` batch archive import (`POST /api/historical/import/batch`).
   - **Player Matchup Analytics (`A2`) — `PlayerMatchupService`:** **Implemented and verified** (`GET /api/historical/matchups`, `GET /api/historical/facets`, `GET /api/historical/players`) with format, competition, season, and date-range filters, explicit distinction between `zeroDismissalsInObservedData` and `!hasHistoricalData`, format breakdowns, dataset coverage, and Cricsheet attribution.
   - **Historical Tactical Precedents (`A3`) — `TacticalEventExtractor` & `HistoricalTacticalService`:** **Implemented and verified** (`POST /api/historical/tactical-decisions/search`, `/api/live-matches/{id}/tactical-precedents`, `/api/matches/{id}/tactical-precedents`) with strictly observational evidence, available bowlers, pre/post outcomes, matchup context, and explicit missing-data disclosure.
   - **Intelligence Upgrades (`A4`, `A5`, `A6`, `A7`):** Fixed `CricketDataOrgProvider` Test 4th-innings chase target, fixed `BowlingQuotaCalculator` Test nullable `maxOvers` and `-1.2` unbowled XI prior, integrated H2H matchup & historical pattern signals + format-aware baselines in `BowlingAllocationPredictor` and `KeyOverAnalyzer`, added Test multi-innings win/draw/loss estimation in `WinProbabilityService`, and built `WinProbabilityEvaluator` (`GET /api/intelligence/win-probability/evaluation`) computing Brier score, log loss, 10-bin calibration / ECE, and format/phase splits.
   - **Frontend Phase 1 (`HomePage`, `LiveMatchCentrePage`, `IntelligencePage`, `CreateMatchPage`, `MatchDetailsPage`, `DashboardPage`, `HistoricalReplayPage`, `HistoricalScenariosPage`, `BeginnerTooltip`):** Removed silent `MOCK_LIVE_DASHBOARD` swap on healthy empty/unconfigured responses, stopped swallowing live match centre errors into fake matches, replaced hardcoded fake `HeadToHeadFightCard` stats in `IntelligencePage` with real `PlayerMatchupPanel` + `HistoricalTacticalPanel` + `WinProbabilityCalibrationPanel`, restricted interactive shockwave simulation strip to simulated mode, added Test match creation/declaration/follow-on/draw UI, and added `.zip`/multi-file batch archive upload.
2. **Remaining Planned Phases (Still Mock/Demo or Not Implemented — Scoped for Phases 2–5):**
   - `ReelsPage` (Module B Live Creator Streaming): still **Mock/demo only** (planned Phase 3 — LiveKit).
   - `BroZonePage` (Module C Random Fan Connections): still **Mock/demo only** (planned Phase 4 — WebSocket + Redis + WebRTC).
   - **AI Cricket Companion "Bro" (Module D):** still **Not implemented** (planned Phase 2 — Server-side LLM tool-calling + voice).
   - `PlayerBiopicPage`, `TrophyCabinetPage`: still **Mock/demo only** (static showcase pages).
   - Auth & User Profiles: still **Not implemented** (planned Phase 5).
