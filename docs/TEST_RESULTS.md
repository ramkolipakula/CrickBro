# CrickBro — Test & Verification Results

## Baseline Verification (Pre-Phase 1 — Commit `fb0442b`)

### 1. Backend Maven Tests (`.\mvnw.cmd test`)
- **Result:** PASS (`Tests run: 36, Failures: 0, Errors: 0, Skipped: 0`)
- **Duration:** 23.457s
- **Environment:** OpenJDK 17.0.21 (`jdk17-fallback` Maven profile), EmbeddedPostgres 14.15 (Docker unavailable on host).
- **Baseline Suites:** `CricketDataCacheServiceTest` (2), `CricketDataOrgProviderTest` (3), `MatchEnginePropertyTest` (3), `MatchEngineTest` (9), `ErrorHandlingIntegrationTest` (3), `HistoricalReplayIntegrationTest` (1), `HistoricalScenarioIntegrationTest` (1), `MatchApiIntegrationTest` (1), `ReplayAndConcurrencyIntegrationTest` (3), `SchemaMigrationTest` (1), `CricsheetParserTest` (4), `MatchIntelligenceEngineTest` (4), `MatchServiceTest` (1).

### 2. Backend Package (`.\mvnw.cmd package -DskipTests`)
- **Result:** PASS (exit code 0, 3.236s)

### 3. Frontend Tests (`npm test`) & Production Build (`npm run build`)
- **Tests Result:** PASS (`Test Files: 17 passed (17), Tests: 33 passed (33)`)
- **Build Result:** PASS (`tsc -b && vite build`, exit code 0)

---

## Phase 1 Post-Implementation Verification (2026-12-06)

### 1. Backend Maven Tests (`.\mvnw.cmd test`)
- **Result:** PASS (`Tests run: 45, Failures: 0, Errors: 0, Skipped: 0`)
- **Duration:** 22.896s
- **Suites Passed:**
  - `CricketDataCacheServiceTest` (2/2)
  - `CricketDataOrgProviderTest` (3/3)
  - `MatchEnginePropertyTest` (3/3)
  - `MatchEngineTest` (9/9)
  - `TestMatchEngineTest` (4/4) — Test declarations, follow-on eligibility/enforcement, draw conclusion, innings defeat, 4-innings chase target
  - `ErrorHandlingIntegrationTest` (3/3)
  - `HistoricalReplayIntegrationTest` (1/1)
  - `HistoricalScenarioIntegrationTest` (1/1)
  - `MatchIntelligenceEngineTest` (6/6) — includes unbowled XI `-1.2` prior verification & Test unlimited-overs/draw-probability checks
  - `WinProbabilityEvaluationTest` (1/1) — backtests Brier score, log loss, ECE, 10 calibration bins, and format/phase splits on `datasets/eval/` offline pack
  - `MatchApiIntegrationTest` (1/1)
  - `PlayerMatchupAndTacticalIntegrationTest` (1/1) — batch archive import, SHA-256 duplicate skipping, full-name to Cricsheet ID resolution, bowler vs non-bowler dismissal separation, zero-dismissals vs missing-data distinction, format filters, tactical precedents, and `/api/intelligence/win-probability/evaluation`
  - `ReplayAndConcurrencyIntegrationTest` (3/3)
  - `SchemaMigrationTest` (1/1) — verifies Flyway V1 & V2 migrations cleanly against PostgreSQL
  - `CricsheetParserTest` (5/5) — T20, ODI, Test, registry people, declarations, extras breakdowns, fielders
  - `MatchServiceTest` (1/1)

### 2. Backend Package (`.\mvnw.cmd package -DskipTests`)
- **Result:** PASS (exit code 0, 2.279s)
- **Artifact:** `D:\CrickBro\backend\target\crickbro-backend-1.0.0-SNAPSHOT.jar`

### 3. Frontend Tests (`npm test`) & Production Build (`npm run build`)
- **Tests Result:** PASS (`Test Files: 18 passed (18), Tests: 36 passed (36)`, 12.71s)
- **Build Result:** PASS (`tsc -b && vite build`, exit code 0, 8.73s)
- **Phase 1 Coverage Added:**
  - Updated `Phase5WarRoom.test.tsx` to verify real `PlayerMatchupPanel`, `HistoricalTacticalPanel`, `WinProbabilityCalibrationPanel`, and absence of fabricated `Arjun Verma vs Mitchell Starc` stats.
  - Added `Phase1IntelligenceModules.test.tsx` (3 tests) verifying HTTP 200 unconfigured `HomePage` never fabricates `Arjun Verma` fixtures, `PlayerMatchupPanel` clearly distinguishes zero dismissals from missing historical data, and `CreateMatchPage` creates 4-innings Test matches with `daysScheduled`.

### 4. Live Stack & Headless Chrome End-to-End Verification
- **Live Servers Tested:** Packaged Spring Boot backend (`embedded-pg` profile on `:18080`) + Vite dev server (`:5174`), seeded via `/api/historical/import/batch` with 5 multi-format Cricsheet JSON fixtures (T20, ODI, TEST) + live Test match creation/ball/declaration workflow.
- **API Verification:**
  - Confirmed SHA-256 deduplication (`skippedDuplicateCount: 1`), `Virat Kohli` vs `Marco Jansen` real matchup resolution (`runs=6, balls=2, dismissals=1`), live Test `declare` transition from Innings 1 to Innings 2, and `/api/intelligence/win-probability/evaluation` (`matches=4, snaps=7, brier=0.4129, logLoss=1.493` on initial 4-eval pack before adding `sample-cricsheet-t20.json`).
- **Browser Check (Headless Chrome CDP across Desktop `1440x900` and Mobile `390x844`):**
  - Inspected routes `/`, `/intelligence`, `/scenarios`, `/replay`, `/matches/new`, `/simulation`.
  - **Console errors:** 0 across all desktop and mobile checks.
  - **HTTP >= 400 errors:** 0 across all desktop and mobile checks.
  - **Horizontal overflow (`scrollWidth - innerWidth`):** `0 px` on mobile (`390x844`), `<= 0` on desktop (`1440x900`).
  - **Screenshot visual verification catches fixed during inspection:** Removed 2-line wrapping duplicate `Match Lab` nav item in `Navbar.tsx` and mapped `CRICSHEET_ARCHIVE` badges/counters in `DashboardPage.tsx`, then re-verified both fixes live in headless Chrome.
