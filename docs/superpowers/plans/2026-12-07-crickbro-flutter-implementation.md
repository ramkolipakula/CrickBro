# CrickBro Flutter Frontend + Spring Boot Integration Plan

> **For agentic workers:** Execute task-by-task using TDD (`superpowers:test-driven-development`) and `superpowers:verification-before-completion`.

**Goal:** Build a complete, responsive, light-theme Flutter frontend matching `frontend design/` and integrate it cleanly with the Spring Boot backend (including additive backend endpoints for ball-level insights, reels, grounded AI chat, anonymous fan streaming matchmaking, discovery, and preferences).

**Architecture:** Clean layered Flutter app in `d:\CrickBro\frontend` (`core/config`, `core/theme`, `core/network`, `data/models`, `data/services`, `data/mock`, `state`, `widgets`, `features/{opening,home,match_centre,reels,ai_chat,streaming,discovery}`) backed by Spring Boot 3.4.3 + PostgreSQL (Flyway V1–V3).

**Tech Stack:** Flutter 3 / Dart 3, Material 3, `go_router`, `provider`, `http`, `shared_preferences`, Spring Boot 3.4.3, Flyway, JUnit 5, `flutter_test`.

**Spec:** `docs/superpowers/specs/2026-12-07-crickbro-flutter-design.md`

---

## Global Constraints

- Brand colors strictly `#FFFFFF` (dominant white), `#FBFBFD` (canvas), `#CA023A` (crimson accent), `#E5E7EE` (hairline border), `#181A20` (primary ink), `#6B7280` (muted ink). Strict light theme only — no dark theme.
- Primary navigation has EXACTLY 4 destinations: `Home`, `Reels`, `AI Chat`, `Streaming`.
- Never hardcode `localhost` URLs inside widgets or services; centralize in `ApiConfig` (`--dart-define=CRICKBRO_API_BASE_URL`).
- Never silently pretend mock data came from backend; keep `SampleDataRepository` isolated and clearly labeled when used.
- Preserve all 45 existing Maven backend tests and do not make destructive DB changes.
- Verify everything with `flutter pub get`, `flutter analyze`, `flutter test`, `flutter build web`, `.\mvnw.cmd test`, `.\mvnw.cmd package -DskipTests`, and live backend + frontend API/browser checks.

## Review Focus

- **Required Run Rate & "Why This Ball Matters" math edge cases:** 1st innings (no target), chase completed (`runsRequired == 0`), 0 balls remaining, Test format (`oversPerInnings == null`), and selected historical ball vs live ball must all compute valid, non-NaN, non-contradictory text.
- **Unconfigured / Offline / Rate-limited Backend:** Flutter UI must surface honest `UNCONFIGURED` / `OFFLINE` / `RATE_LIMITED` states with retry and never crash on null optional fields (`venue`, `logoUrl`, `requiredRunRate`, `drawProbability`).
- **4-Tab Navigation State Preservation:** Navigating into Match Centre, Scorecard, Player Profile, or Chat Conversation and switching primary tabs must preserve scroll/state cleanly and maintain the 4-destination shell.
- **Reels & Fan Connect Lifecycle:** Rapid swipe/like/comment/upload and Search -> Connect -> Next -> End -> Report/Block transitions must never leak timers or mutate disposed `ChangeNotifier`s.
- **CORS & Multi-Platform Base URL:** Flutter Web on arbitrary localhost ports and Android emulator (`10.0.2.2:8080`) must resolve cleanly via `ApiConfig` and Spring Boot `WebConfig`.

---

### Task 1: Spring Boot Backend CORS + Ball Insights (`Why This Ball Matters`, `Probable Moves`, `Partnerships`, `FoW`)
**Files:**
- Modify: `backend/src/main/java/com/crickbro/config/WebConfig.java`
- Modify: `backend/src/main/resources/application.yml`
- Create: `backend/src/main/java/com/crickbro/intelligence/BallInsightService.java`
- Modify: `backend/src/main/java/com/crickbro/intelligence/IntelligenceController.java`
- Test: `backend/src/test/java/com/crickbro/intelligence/BallInsightServiceTest.java`

- [ ] Write failing unit & MockMvc tests in `BallInsightServiceTest` verifying:
  - exact RRR calculation (`runsRequired * 6.0 / ballsRemaining`)
  - dynamic `Why This Ball Matters` narrative updating between early chase, tight death over, and Test innings
  - partnerships & fall of wickets reconstruction from local `MatchState` deliveries
  - most probable moves generation with non-empty rationale
- [ ] Run `.\mvnw.cmd test -Dtest=BallInsightServiceTest` -> FAIL (class missing).
- [ ] Update `WebConfig.java` and `application.yml` to allow localhost port wildcard patterns (`http://localhost:*`, `http://127.0.0.1:*`).
- [ ] Implement `BallInsightService.java` and wire `GET /api/live-matches/{matchId}/ball-insights` & `GET /api/matches/{matchId}/ball-insights` on `IntelligenceController.java`.
- [ ] Run `.\mvnw.cmd test` -> PASS.

### Task 2: Flyway V3 Additive Migration & Backend Fan Engagement / AI / Streaming / Discovery Endpoints
**Files:**
- Create: `backend/src/main/resources/db/migration/V3__fan_engagement_and_ai.sql`
- Create: `backend/src/main/java/com/crickbro/social/ReelsController.java` + entities/repos/service (`ReelEntity`, `ReelCommentEntity`, `ReelUserStateEntity`, `ReelsService`)
- Create: `backend/src/main/java/com/crickbro/ai/AiCompanionController.java` + `AiCompanionService.java` + entities/repos (`AiConversationEntity`, `AiMessageEntity`)
- Create: `backend/src/main/java/com/crickbro/streaming/StreamingController.java` + `StreamingMatchmakingService.java` + `FanConnectReportEntity.java`
- Create: `backend/src/main/java/com/crickbro/discovery/DiscoveryController.java` + `DiscoveryService.java` + `UserPreferenceEntity.java`
- Modify: `backend/src/test/java/com/crickbro/SchemaMigrationTest.java`
- Test: `backend/src/test/java/com/crickbro/FanEngagementAndAiIntegrationTest.java`

- [ ] Write failing integration test `FanEngagementAndAiIntegrationTest` covering:
  - V3 Flyway tables created alongside V1/V2
  - Reels list, like/save toggle, comment post, upload reel, follow creator
  - AI Companion chat grounded against a persisted match (`responseMode == GROUNDED_ENGINE`, real score bullets)
  - Streaming Fan Connect join -> session -> message -> next -> report/block -> leave
  - Discovery search, team/player profile, and user preferences persistence
- [ ] Run `.\mvnw.cmd test -Dtest=FanEngagementAndAiIntegrationTest` -> FAIL.
- [ ] Implement V3 migration + JPA entities/repositories + services + REST controllers cleanly.
- [ ] Run full `.\mvnw.cmd test` -> PASS (0 failures).

### Task 3: Scaffold Flutter Project (`d:\CrickBro\frontend`), Assets, Design Tokens, Theme & Routing
**Files:**
- Create: `frontend/pubspec.yaml`, `frontend/analysis_options.yaml`, `frontend/web/index.html`, `frontend/assets/images/*`
- Create: `frontend/lib/core/config/api_config.dart`
- Create: `frontend/lib/core/theme/crick_theme.dart`
- Create: `frontend/lib/core/utils/cricket_math.dart`
- Create: `frontend/lib/core/network/api_client.dart`
- Create: `frontend/lib/core/router/app_router.dart`
- Test: `frontend/test/core/cricket_math_test.dart`, `frontend/test/core/api_config_test.dart`

- [ ] Copy/bundle the 4 Unsplash cricket image assets referenced in `frontend design/` into `frontend/assets/images/` (with fallback SVG/custom painter support) and verify `pubspec.yaml` asset declarations.
- [ ] Write failing unit tests for `CricketMath` (overs formatting, CRR, RRR, chase status text, ball-impact calculation) and `ApiConfig` (default/override base URL, timeout).
- [ ] Implement `ApiConfig`, `CrickTheme` (light-only Material 3 with `#FFFFFF`, `#FBFBFD`, `#CA023A`, `#E5E7EE`, `tabularFigures` helpers, 4px spacing tokens), `CricketMath`, `ApiClient`, and `AppRouter` (4-tab `StatefulShellRoute` + sub-routes).
- [ ] Run `flutter pub get` and `flutter test test/core/` -> PASS.

### Task 4: Typed Models, Backend API Services, Isolated Sample Repository & App State
**Files:**
- Create: `frontend/lib/data/models/match_models.dart`
- Create: `frontend/lib/data/models/intelligence_models.dart`
- Create: `frontend/lib/data/models/social_ai_models.dart`
- Create: `frontend/lib/data/services/crickbro_api_service.dart`
- Create: `frontend/lib/data/mock/sample_data_repository.dart`
- Create: `frontend/lib/state/app_state.dart`
- Test: `frontend/test/data/crickbro_api_service_test.dart`

- [ ] Write failing tests using `http/testing.dart` (`MockClient`) verifying deserialization of `LiveDashboardResponse`, `NormalizedMatchCentre`, `TacticalIntelligenceReport`, `BallInsightReport`, `PlayerMatchupReport`, `Reels`, `AiChat`, `FanConnectSession`, and graceful error/timeout handling.
- [ ] Implement models, `CrickbroApiService`, `SampleDataRepository`, and `AppState` / feature controllers.
- [ ] Run `flutter test test/data/` -> PASS.

### Task 5: Opening Animation & Shared Design System Widgets
**Files:**
- Create: `frontend/lib/features/opening/opening_screen.dart`
- Create: `frontend/lib/widgets/crick_shell.dart` (responsive 4-tab bottom nav / navigation rail)
- Create: `frontend/lib/widgets/crick_card.dart`, `team_badge.dart`, `segmented_tabs.dart`, `delivery_chip.dart`, `state_feedback.dart`, `wagon_wheel_painter.dart`, `momentum_chart.dart`
- Test: `frontend/test/widgets/opening_and_nav_test.dart`

- [ ] Write failing widget tests verifying:
  - `OpeningScreen` renders white canvas + custom seam animation + transitions smoothly to Home (and supports Skip / reduced motion)
  - `CrickShell` renders strictly 4 destinations (`Home`, `Reels`, `AI Chat`, `Streaming`) and preserves tab state
- [ ] Implement `OpeningScreen` (`AnimationController` + custom cricket ball seam & pitch crease painter) and all reusable UI primitives.
- [ ] Run `flutter test test/widgets/opening_and_nav_test.dart` -> PASS.

### Task 6: Home, Fixtures, Search, Notifications, Settings, Series Hub, Points Table, Team & Player Profiles
**Files:**
- Create: `frontend/lib/features/home/home_screen.dart`
- Create: `frontend/lib/features/home/fixtures_screen.dart`
- Create: `frontend/lib/features/discovery/search_screen.dart`, `notifications_screen.dart`, `settings_screen.dart`, `series_hub_screen.dart`, `points_table_screen.dart`, `team_profile_screen.dart`, `player_profile_screen.dart`, `archive_explorer_screen.dart`
- Test: `frontend/test/features/home_and_discovery_test.dart`

- [ ] Write failing widget tests verifying Home filter chips (`Live`, `Upcoming`, `Completed`, `International`, `IPL`, `T20`, `ODI`, `Test`), search filtering, honest freshness banner, and navigation to Match Centre / Fixtures / Search / Notifications / Settings.
- [ ] Implement Home & all discovery/profile screens matching `Home.png`, `Fixtures.png`, `Search.png`, `Series Hub.png`, `Points Table.png`, `Player Profile.png`, `Player Stats.png`, `Notifications.tsx`, `Settings.tsx`, `Team-Profile.tsx`.
- [ ] Run `flutter test test/features/home_and_discovery_test.dart` -> PASS.

### Task 7: Match Centre (Live Score, Scorecard, Commentary, "Why This Ball Matters", Matchups, Historical, Probable Moves, Wagon Wheel, Shot Map, Timeline)
**Files:**
- Create: `frontend/lib/features/match_centre/match_centre_screen.dart`
- Create: `frontend/lib/features/match_centre/match_preview_screen.dart`
- Create: `frontend/lib/features/match_centre/widgets/overview_tab.dart`
- Create: `frontend/lib/features/match_centre/widgets/scorecard_tab.dart`
- Create: `frontend/lib/features/match_centre/widgets/commentary_tab.dart`
- Create: `frontend/lib/features/match_centre/widgets/insights_tab.dart`
- Create: `frontend/lib/features/match_centre/widgets/why_this_ball_matters_card.dart`
- Test: `frontend/test/features/match_centre_test.dart`

- [ ] Write failing widget tests verifying:
  - Live header renders CRR, RRR, target, runs required, balls remaining, partnership, current bowler, and recent balls
  - Selecting a delivery in Commentary dynamically updates "Why This Ball Matters"
  - Scorecard displays Batting (R/B/4s/6s/SR), Bowling, Partnerships, and Fall of Wickets (supporting 1–4 innings)
  - Insights tab renders Win Probability, Momentum, Batter vs Bowler matchup lookup, Historical Situation Analysis, Most Probable Moves, Bowling Quota, Upcoming Overs, Match Timeline, and labeled Wagon Wheel / Shot Map
- [ ] Implement all Match Centre tabs and widgets matching `Live Match.png`, `Scorecard.png`, `Match Insights.png`, `Match Preview.png`, and `Commentary.tsx`.
- [ ] Run `flutter test test/features/match_centre_test.dart` -> PASS.

### Task 8: Reels, AI Chat & Streaming (Fan Connect + Watch Live & Highlights)
**Files:**
- Create: `frontend/lib/features/reels/reels_screen.dart`, `reel_viewer_screen.dart`, `creator_profile_sheet.dart`, `upload_reel_sheet.dart`
- Create: `frontend/lib/features/ai_chat/ai_chat_screen.dart`, `chat_conversation_screen.dart`, `ask_ai_analysis_screen.dart`, `ai_answer_screen.dart`
- Create: `frontend/lib/features/streaming/streaming_screen.dart`, `fan_connect_panel.dart`, `stream_player_screen.dart`, `match_highlights_screen.dart`
- Test: `frontend/test/features/reels_ai_streaming_test.dart`

- [ ] Write failing widget tests verifying:
  - Reels vertical swipe feed, like/comment/share/save/follow/search/upload interactions
  - AI Chat suggested prompts, match/player context selectors, voice mic state transitions (`idle -> listening -> speaking`), TTS playback stop toggle, and conversation flow
  - Streaming Fan Connect (`Start Connection -> Searching -> Connected -> Text/Voice/Video controls -> Mic/Camera toggles -> Next -> Report/Block -> Leave`) + Watch Live Stream Player & Match Highlights
- [ ] Implement Reels, AI Chat, and Streaming screens matching `Reels.tsx`, `Reel Viewer.png`, `Following-Feed.tsx`, `AI Chat.png`, `Chat Conversation.png`, `Ask AI Analysis.png`, `AI Answer.png`, `Streaming.png`, `Stream-Player.tsx`, and `Match-Highlights.tsx`.
- [ ] Run `flutter test test/features/reels_ai_streaming_test.dart` -> PASS.

### Task 9: Full End-to-End Verification, Live Server Integration Check & Cleanup
- [ ] Run `flutter analyze` (0 errors/warnings).
- [ ] Run full `flutter test` (all green).
- [ ] Run `flutter build web` (and `flutter build apk --debug` if Gradle/Android toolchain completes offline/online cleanly).
- [ ] Run full Spring Boot `.\mvnw.cmd test` and `.\mvnw.cmd package -DskipTests`.
- [ ] Boot packaged Spring Boot backend (`embedded-pg` profile) + serve built Flutter Web app and verify live API communication, CORS, Match Centre, Reels, AI Chat, and Fan Connect end-to-end (via headless Chrome / curl).
