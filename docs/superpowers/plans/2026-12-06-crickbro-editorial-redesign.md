# CrickBro — "The Art of the Match" Editorial Redesign Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Completely redesign the CrickBro frontend into a warm, light-theme, editorial Test-cricket intelligence platform while preserving all existing Spring Boot backend APIs, scoring/replay engine functionality, and automated test suites.

**Architecture:** Refactor the React + TypeScript + Tailwind CSS + Recharts frontend around a dedicated editorial design token system (`#F7F5EE` paper, `#FFFFFF` surface, `#123F32` forest green, `#7D9B63` pitch green, `#B64035` cricket red, `#18251F` ink, `#58625A` secondary ink, `#E3E4DA` hairline border), `DM Serif Display` + `Inter` + `JetBrains Mono` typography, an original fictional analyst SVG character ("Bro — The CrickBro Analyst"), a session-gated curtain-reveal opening experience, a liquid water-fill win-probability & pressure visualization, beginner terminology tooltips, and restructured navigation across Home (`/`), Matches (`/matches`), Match Centre (`/live/:matchId`), Intelligence (`/intelligence`), Historical Matches (`/scenarios`), and Match Lab / Simulation (`/simulation`, `/matches/new`, `/matches/:matchId`, `/replay`, `/replay/results`).

**Tech Stack:** React 19, TypeScript, Vite 6, Tailwind CSS 3, Recharts, Lucide React, Vitest + Testing Library, Spring Boot 3.4.3 backend.

---

## Global Constraints

- Strict light theme only (`#F7F5EE` background, `#FFFFFF` surfaces, `#123F32` forest green, `#B64035` cricket red). No dark dashboard theme, no purple gradients, no neon glows, no emoji icons.
- Preserve all existing backend endpoints, match engine, replay engine, and tests.
- Never hardcode fake live fixtures or fake historical matches; clearly label any fallback sample scenario on the Intelligence/Home preview as a **Sample Demonstration Scenario**.
- Never use unlicensed Virat Kohli photos/portraits/endorsements; use editorial text/statistics treatment with a neutral crest when Kohli appears in match data.
- Respect `prefers-reduced-motion`, WCAG AA contrast, semantic HTML, keyboard focus visibility, and tabular numerals (`tabular-nums`).

---

## Tasks

### Task 1: Design Tokens, Typography & Global CSS System
**Files:**
- Modify: `frontend/index.html`
- Modify: `frontend/tailwind.config.js`
- Modify: `frontend/src/index.css`
- Create: `frontend/src/styles/tokens.ts`

- [ ] Load `DM Serif Display`, `Inter`, and `JetBrains Mono` in `index.html`, remove `class="dark"`, and set light editorial body classes.
- [ ] Replace dark Tailwind palette in `tailwind.config.js` with `paper`, `surface`, `pitchSoft`, `oat`, `forest`, `forestMid`, `pitch`, `cricketRed`, `ink`, `inkMuted`, `hairline`, `amberClay`, and `fontFamily` (`serif`, `sans`, `mono`).
- [ ] Add CSS custom properties, `@media (prefers-reduced-motion)` scroll-entry reveal rules (Modern Web Guidance `scroll-entry-exit-effects`), liquid wave keyframes, focus-visible rings, and tabular numeral helpers in `index.css`.

### Task 2: Core Editorial Components & Visual Primitives
**Files:**
- Create: `frontend/src/components/AnalystCharacter.tsx`
- Create: `frontend/src/components/OpeningCurtain.tsx`
- Create: `frontend/src/components/BeginnerTooltip.tsx`
- Create: `frontend/src/components/LiquidVessel.tsx`
- Create: `frontend/src/components/MatchCard.tsx`
- Create: `frontend/src/components/StateFeedback.tsx` (LoadingSkeleton, EmptyState, ErrorState)
- Create: `frontend/src/components/KohliSpotlight.tsx`
- Create: `frontend/src/components/Navbar.tsx`
- Create: `frontend/src/components/Footer.tsx`
- Modify: `frontend/src/components/Layout.tsx`
- Modify: `frontend/src/components/DeliveryBadge.tsx`
- Modify: `frontend/src/components/ScorecardTable.tsx`

- [ ] Build `AnalystCharacter` ("Bro — The CrickBro Analyst") custom editorial SVG wearing a forest-green blazer with red-ball lapel seam emblem and tactical clipboard, supporting `hero | compact | empty | insight` variants.
- [ ] Build `OpeningCurtain` with morning Test-cricket pitch scene, red leather cricket ball, Bro greeting, `"Every match has a moment"`, `"Explore Matches"` & `"See How CrickBro Works"`, immediate Skip/Enter control, `sessionStorage` once-per-session gating, and reduced-motion bypass.
- [ ] Build `BeginnerTooltip` accessible click/hover/focus popover explaining cricket terms (`Required Run Rate`, `Current Run Rate`, `Wickets Remaining`, `Bowling Quota`, `Economy Rate`, `Win Probability`, `Match Pressure`, `Strike Rate`).
- [ ] Build `LiquidVessel` translucent glass water-fill meter tied directly to win probability % or pressure %.
- [ ] Build light-theme editorial `MatchCard` (with `LiveMatchCard` / `UpcomingMatchCard` formatting, team crests/logos, local time, countdown, venue, format, accessible non-color-only LIVE badge).
- [ ] Build `Navbar` (translucent paper glass `#F7F5EE/85`, logo + Home, Matches, Intelligence, Historical Matches + right-side Search modal/drawer + Match Lab link, responsive mobile menu popover) and `Footer` (branding, links, Cricsheet & CricketData.org attribution, estimate disclaimer).

### Task 3: Editorial Visual Redesign of Intelligence & Historical Panels
**Files:**
- Modify: `frontend/src/components/IntelligencePanel.tsx`
- Modify: `frontend/src/components/SimilarMatchesPanel.tsx`
- Create: `frontend/src/data/sampleScenario.ts` (clearly labeled demonstration scenario for preview/offline education only)

- [ ] Redesign `IntelligencePanel` with light editorial surfaces, `LiquidVessel` for live Win Probability, clear Pressure meter with plain-language explanation, `KeyOverCard`, `BowlingAllocation` scenarios with confidence badges & reasoning, Recharts area/bar charts styled in `#123F32`, `#7D9B63`, `#B64035`, and `#E3E4DA`, and Bro's tactical note.
- [ ] Redesign `SimilarMatchesPanel` with light editorial comparison cards showing historical match, matched state, runs scored/wickets lost afterward, final result, and similarity explanation.

### Task 4: Pages — Home, Matches Discovery, Match Centre, Intelligence, Historical Matches & Simulation Lab
**Files:**
- Create: `frontend/src/pages/HomePage.tsx`
- Create: `frontend/src/pages/IntelligencePage.tsx`
- Modify: `frontend/src/pages/LiveDiscoveryPage.tsx`
- Modify: `frontend/src/pages/LiveMatchCentrePage.tsx`
- Modify: `frontend/src/pages/HistoricalScenariosPage.tsx`
- Modify: `frontend/src/pages/DashboardPage.tsx`
- Modify: `frontend/src/pages/CreateMatchPage.tsx`
- Modify: `frontend/src/pages/MatchDetailsPage.tsx`
- Modify: `frontend/src/pages/HistoricalReplayPage.tsx`
- Modify: `frontend/src/pages/ReplayResultsPage.tsx`
- Modify: `frontend/src/App.tsx`

- [ ] Implement `HomePage` (`/`) with `OpeningCurtain`, asymmetric `EditorialHero` ("Cricket is more than the score."), real Live & Upcoming matches from `getLiveDashboard()`, CrickBro Intelligence preview (using real live match analysis when available or clearly labeled Sample Demonstration Scenario), Historical Comparison preview, and editorial Kohli feature callout if present in live/archive data (or neutral editorial explanation).
- [ ] Refactor `LiveDiscoveryPage` (`/matches`) with Live / Upcoming / Completed tabs, T20 / ODI / Test / Competition filters, freshness status bar, last successful update, loading skeletons, error retry, and editorial match cards.
- [ ] Refactor `LiveMatchCentrePage` (`/live/:matchId`) with plain-language match summary (`MatchSummary`), editorial `MatchScoreboard`, Kohli spotlight when active, and 5 working tabs (`Overview`, `Scorecard`, `Ball-by-ball`, `CrickBro Intelligence`, `Similar Historical Matches`) preserving all `data-testid` hooks.
- [ ] Implement `IntelligencePage` (`/intelligence`) connecting to any live match from `getLiveDashboard()` or local/replayed matches from `listMatches()`, plus clearly labeled Sample Scenario mode when no live match is available.
- [ ] Restyle `HistoricalScenariosPage` (`/scenarios`), `DashboardPage` (`/simulation`), `CreateMatchPage` (`/matches/new`), `MatchDetailsPage` (`/matches/:matchId`), `HistoricalReplayPage` (`/replay`), and `ReplayResultsPage` (`/replay/results`) into the cohesive light editorial design system.

### Task 5: Automated Tests & Build Verification
**Files:**
- Update/Add tests in `frontend/src/test/`

- [ ] Run `npm test` and fix/update any selectors if needed while preserving all existing test coverage.
- [ ] Add unit/integration tests for `HomePage`, `IntelligencePage`, `OpeningCurtain`, `BeginnerTooltip`, and `LiquidVessel`.
- [ ] Run `npm run build` and `.\mvnw.cmd test` to confirm clean build and 100% passing backend & frontend suites.

### Task 6: Live Application Startup, Chrome DevTools Verification & Visual Polish
- [ ] Start Spring Boot backend (`embedded-pg` profile) on port 8080 and import `sample-cricsheet-t20.json` (so real persisted match + historical replay + intelligence + historical similarity data exist in PostgreSQL alongside live provider status).
- [ ] Start Vite dev server on port 5173.
- [ ] Use Chrome DevTools MCP (`new_page`, `navigate_page`, `take_snapshot`, `take_screenshot`, `list_console_messages`, `list_network_requests`, `resize_page`) to inspect desktop (1440x900) and mobile (390x844) views across Home, Matches, Intelligence, Match Centre / Simulation, and Historical Matches.
- [ ] Fix any visual alignment, contrast, overflow, console, or network issues and capture final verification screenshots.
