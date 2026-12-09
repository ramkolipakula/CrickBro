# CrickBro — Fresh Flutter Frontend + Spring Boot Integration Design Specification

**Date:** 2026-12-07
**Stack:** Flutter (Dart, Material 3 customized) + Java Spring Boot 3.4.3 + PostgreSQL (Flyway)

---

## 1. Product Direction & Unslop Audit (`unslop` Polish Mode)

### Creative Direction
- **Product:** CrickBro — a mobile-first live cricket intelligence, analytics, short-form reels, AI cricket companion, and fan engagement application.
- **Character:** Editorial, analytical, calm, high-contrast.
- **World:** Crisp white matchday scorecard sheets with crimson ink annotations — daylight broadcast graphics paired with broadsheet sports typography.
- **Moments:**
  1. **Match Centre & "Why This Ball Matters":** Live score header, ball-impact analytical narrative, win-probability bars, momentum chart, bowling quota bars, wagon wheel, and pitch map.
  2. **Full-bleed Vertical Reels & Streaming Stage:** Rich cricket photography/motion clips anchored inside an otherwise restrained white/crimson shell.
- **Signature:** A 6-ball delivery strip (`1 · 4 · 0 · 1 · 2 · W`) using tabular numerals and crimson highlights for wickets/boundaries, plus a minimal crimson stitched-seam reveal in the opening animation.

### Unslop Polish Findings Applied to `frontend design/` Prototypes
1. **Palette discipline:** Preserve exact brand colors (`#FFFFFF` surfaces, `#FBFBFD` canvas, `#CA023A` crimson accent, `#FBF0F3` soft crimson tint, `#181A20` primary ink, `#6B7280` muted ink, `#E5E7EE` hairline borders). Strict light theme only.
2. **Copy refinement:** Replace greeting headlines (`Good evening, Arjun`) and all-caps tracked section headers (`LIVE NOW`, `CRICKBRO`) with crisp sentence-case editorial headers (`CrickBro`, `Live matches`, `Your cricket briefing`), reserving `#CA023A` badges solely for active `Live` status and primary actions. No exclamation marks or hype words.
3. **Icons:** Replace AI-slop sparkle (`Sparkles`) on `Match Insights` with a clean analytical line icon (`TrendingUp` / `Activity`), uniform stroke weight, zero emojis in UI chrome.
4. **Numeric typography:** Apply `tabularFigures` across every scorecard table, run rate, overs, NRR, and win probability percentage so columns align cleanly.
5. **Spacing & Radii:** Strictly 4px grid (`4, 8, 12, 16, 20, 24, 32`). Card radius `12`, control/tab/button radius `8`, subtle `1px` `#E5E7EE` borders with minimal neutral elevation, zero neon glows or hue-to-hue gradients.

---

## 2. Navigation & Information Architecture

### Primary Navigation (Strictly 4 Destinations)
State-preserving shell (`StatefulShellRoute.indexedStack` via `go_router`):
1. **Home** (`/home`)
2. **Reels** (`/reels`)
3. **AI Chat** (`/ai-chat`)
4. **Streaming** (`/streaming`)

Responsive shell:
- Mobile (`width < 720`): Frosted white `BottomNavigationBar` / custom 4-item bar matching `frontend design` (`minHeight: 64`, active `#CA023A`, inactive `#6B7280`, top `1px` `#E5E7EE` hairline).
- Tablet/Desktop (`width >= 720`): Left `NavigationRail` with the same 4 destinations (`Home`, `Reels`, `AI Chat`, `Streaming`) and centered readable content layout.

### Contextual Secondary Routes (Outside Primary Nav)
- Opening Sequence: `/opening` -> transitions smoothly into `/home`
- From Home Header: `/search` (Search), `/notifications` (Notifications), `/settings` (Profile & Settings), `/fixtures` (Full Fixtures Schedule)
- From Home / Fixtures / Archive: `/match/:source/:matchId` (Match Centre — Overview, Scorecard, Commentary, Insights), `/match-preview/:source/:matchId`, `/series` (Series Hub), `/points-table` (Points Table), `/team/:name` (Team Profile), `/player/:name` (Player Profile & Stats), `/archive` (Cricsheet Archive & Historical Scenario Explorer)
- From Reels: `/reels/viewer` (Full-screen vertical viewer), `/reels/creator/:handle` (Creator Profile)
- From AI Chat: `/ai-chat/conversation/:id` (Conversation Thread), `/ai-chat/analysis` (Structured Match Analysis & AI Answer)
- From Streaming: `/streaming/player/:id` (Stream Player), `/streaming/highlights` (Match Highlights)

---

## 3. Spring Boot Backend Integration & Non-Destructive Additions

### Existing Endpoints Consumed
- `GET /api/live-matches/dashboard` (`LiveDashboardResponse`)
- `GET /api/live-matches/{matchId}` (`NormalizedMatchCentre`)
- `GET /api/live-matches/{matchId}/ball-by-ball` (`List<NormalizedBallEntry>`)
- `GET /api/live-matches/{matchId}/intelligence` & `GET /api/matches/{matchId}/intelligence` (`TacticalIntelligenceReport`)
- `GET /api/live-matches/{matchId}/similar-matches` & `GET /api/matches/{matchId}/similar-matches` (`HistoricalScenarioSearchResponse`)
- `GET /api/live-matches/{matchId}/tactical-precedents` & `GET /api/matches/{matchId}/tactical-precedents` (`TacticalPrecedentsResponse`)
- `GET /api/historical/matchups`, `GET /api/historical/players`, `GET /api/historical/facets`, `POST /api/historical/scenarios/search`
- `GET /api/matches`, `GET /api/matches/{matchId}`, `POST /api/matches`, `POST /api/matches/{matchId}/events`, `POST /api/replays/import`, `POST /api/historical/import/batch`

### Additive Backend Enhancements (Backward-Compatible)
1. **CORS (`WebConfig.java`):** Support `allowedOriginPatterns` (`http://localhost:*`, `http://127.0.0.1:*` in local defaults) so Flutter Web runs cleanly on any local dev port.
2. **Match Insights & Ball Impact (`com.crickbro.intelligence`):**
   - `GET /api/live-matches/{matchId}/ball-insights` and `GET /api/matches/{matchId}/ball-insights`
   - Computes mathematically exact `Why This Ball Matters` (considering current score, overs remaining, target, exact `RRR = runsRequired * 6 / ballsRemaining`, wickets remaining, batter/bowler, remaining bowling quotas, and `WinProbabilityService` boundary/dot/wicket sensitivity), **Most Probable Moves**, **Partnerships**, **Fall of Wickets**, and **Innings Progression / Momentum**.
3. **Flyway `V3__fan_engagement_and_ai.sql` (strictly additive tables):**
   - `reels`, `reel_comments`, `reel_user_states`, `ai_conversations`, `ai_messages`, `fan_connect_reports`, `user_preferences`.
4. **Reels API (`com.crickbro.social`):** Feed tabs (`for_you`, `following`, `trending`), search, category filter, create reel, like, save, share, comments, report, follow creator.
5. **AI Companion API (`com.crickbro.ai`):** Grounded Q&A over live/local matches and historical matchups using `MatchIntelligenceService` & `PlayerMatchupService` (plus optional OpenAI/Gemini key hook when configured, transparently reporting `GROUNDED_ENGINE` vs `LLM_CONNECTED`), persisted conversation history.
6. **Streaming & Fan Connect API (`com.crickbro.streaming`):** Watch-along hub + anonymous fan matchmaking queue (`join`, `session`, `message`, `next`, `leave`, `report`, `block`), honestly documenting LiveKit/WebRTC media transport configuration dependency.
7. **Discovery & Preferences API (`com.crickbro.discovery`):** Unified search, player/team profile aggregation from PostgreSQL + live feed, series/points summary, notifications, and persisted user preferences.

---

## 4. Data Truthfulness & Fallback Rules

- Real Spring Boot API data is always fetched first via centralized `ApiConfig` (`--dart-define=CRICKBRO_API_BASE_URL=...`, defaulting sensibly per platform: `http://localhost:8080` on web/desktop, `http://10.0.2.2:8080` on Android emulator).
- Provider status (`FRESH`, `STALE_CACHE`, `RATE_LIMITED`, `UNCONFIGURED`, `OFFLINE`) is surfaced honestly in a subtle status bar.
- Separate `SampleDataRepository` holds offline/illustrative demonstration data (strictly isolated from production `ApiClient` parsing) and is only used when the backend is unreachable or when explicitly showing an illustrative spatial chart (`Illustrative Shot Projection — spatial coordinates unavailable from feed`).
- Cricket analytics math (CRR, RRR, runs required, balls remaining, Why This Ball Matters narrative) is always computed consistently with the displayed scorecard.
