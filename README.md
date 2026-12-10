# CrickBro — Live Cricket Intelligence Platform

CrickBro combines a deterministic T20 match engine, server-side live cricket provider integration, tactical bowling & key-over intelligence, win probability modeling, and historical Cricsheet scenario matching.

---

## Architecture & Modular Structure

```text
CrickBro/
├── backend/                          # Spring Boot 3.4.3 REST API & Intelligence Engine
│   ├── src/main/java/com/crickbro/
│   │   ├── cricketdata/              # CricketDataProvider abstraction, CricketDataOrgProvider, caching & backoff
│   │   ├── intelligence/             # BowlingQuotaCalculator, BowlingAllocationPredictor, KeyOverAnalyzer, WinProbabilityService
│   │   ├── historical/               # Cricsheet ingestion, player directory, tactical & scenario search
│   │   ├── domain/                   # Pure cricket MatchEngine (T20, ODI, Test) & value objects
│   │   ├── persistence/              # JPA entities & Spring Data repositories (PostgreSQL)
│   │   ├── service/                  # MatchService, CricsheetParser, ReplayService
│   │   ├── social/ / ai/ / discovery/ / streaming/ # Reels, AI companion, discovery & fan connect
│   │   ├── api/                      # REST controllers, PaginationHeaders & GlobalExceptionHandler
│   │   └── config/                   # Scheduling, CORS, RequestCorrelationFilter, embedded-pg config
│   ├── src/main/resources/db/migration/
│   │   └── V1..V4 SQL migrations     # Flyway versioned PostgreSQL schema
│   └── pom.xml
├── frontend/                         # Flutter mobile/web/desktop app (Dart 3.14+ / Flutter 3.50+)
│   ├── lib/
│   │   ├── core/                     # ApiConfig (--dart-define=CRICKBRO_API_BASE_URL), ApiClient, GoRouter, CrickTheme
│   │   ├── data/                     # CrickbroApiService, models & isolated SampleDataRepository
│   │   ├── state/                    # AppState (ChangeNotifier)
│   │   ├── features/                 # opening, home, match_centre, discovery, reels, ai_chat, streaming
│   │   └── widgets/                  # Shared UI primitives & custom painters
│   └── pubspec.yaml
├── docker-compose.yml
├── .env.example
└── README.md
```

---

## Cricket Data Provider Evaluation & Configuration

### Selected Provider: **CricketData.org (CricAPI v1)**

- **Base URL:** `https://api.cricapi.com/v1`
- **Why CricketData.org was selected for Phase 2:**
  1. Direct REST integration using a single server-side API key (`CRICKET_API_KEY`) without requiring an intermediate third-party marketplace proxy.
  2. Broad coverage across IPL, international T20 (IT20), major T20 leagues, ODI, and Test matches via unified endpoints:
     - `GET /currentMatches` (live & recently completed matches, `teamInfo` logos, innings scores)
     - `GET /matches` (upcoming scheduled fixtures with `dateTimeGMT`)
     - `GET /match_info` (match metadata)
     - `GET /match_scorecard` (innings batting, bowling figures, fall of wickets)
     - `GET /match_bbb` (ball-by-ball delivery stream when available)
     - `GET /match_squad` (squads / playing XI)
  3. Explicit quota telemetry (`hitsToday`, `hitsLimit`) allowing CrickBro's cache layer to detect rate/quota exhaustion and preserve valid cached data.
- **Provider Limitations & Commercial Terms:**
  - **Free-tier quota:** 100 hits/day (with 10-second free-hit cache deduplication on identical requests). Higher-frequency live match polling requires a paid CricketData.org tier.
  - **Ball-by-ball availability (`match_bbb`):** Availability depends on tournament coverage and CricketData.org subscription tier; when unavailable, CrickBro gracefully degrades and marks `ballByBallAvailable: false` in the Match Centre.
  - **Data latency:** Free-tier updates may lag live broadcast feeds by several seconds.
  - **Extensibility:** Provider-specific JSON parsing is isolated inside `CricketDataOrgProvider` behind the `CricketDataProvider` interface (`getLiveMatches`, `getUpcomingMatches`, `getRecentMatches`, `getMatchDetails`, `getLiveScore`, `getBallByBall`, `getPlayingXI`) so additional providers (e.g., Cricbuzz RapidAPI) can be plugged in without modifying the intelligence engine.

### Server-Side API Key Configuration (Never Exposed to React)

Edit the root `.env` file (ignored by git via `.gitignore`) or copy `.env.example` and set your credentials:

```env
CRICKET_API_KEY=your_key
CRICKET_API_BASE_URL=https://api.cricapi.com/v1
CRICKET_API_PROVIDER=cricketdata
```

Spring Boot automatically imports `.env` / `../.env` via `spring.config.import` when starting from `backend/`. If `CRICKET_API_KEY` is omitted or left as `your_key`, the dashboard displays an explicit configuration banner (`FreshnessStatus: UNCONFIGURED`) and **never fabricates fake live scores or upcoming fixtures**.

---

## Running Locally on Windows (PowerShell)

### Option A: Zero-Docker Local Windows Mode (`embedded-pg` profile)

```powershell
# Terminal 1: Backend (optionally set $env:CRICKET_API_KEY="your_key" first)
cd backend
.\mvnw.cmd spring-boot:run -Pembedded-pg "-Dspring-boot.run.profiles=embedded-pg"
```

```powershell
# Terminal 2: Flutter Frontend
cd frontend
flutter pub get
flutter run --dart-define=CRICKBRO_API_BASE_URL=http://localhost:8080
```

### Option B: External PostgreSQL / Docker Compose

```powershell
docker compose up -d postgres
cd backend
.\mvnw.cmd spring-boot:run
```

- **Live Intelligence UI:** `http://localhost:5173`
- **Backend API:** `http://localhost:8080`
- **Swagger / OpenAPI UI:** `http://localhost:8080/swagger-ui.html`

---

## Running Automated Tests

All automated tests run deterministically offline using recorded CricketData.org JSON fixtures and EmbeddedPostgres / Testcontainers (no live external API key required):

```powershell
cd backend
.\mvnw.cmd test
.\mvnw.cmd package -DskipTests
```

```powershell
cd frontend
flutter analyze --no-fatal-infos --no-fatal-warnings --no-pub
flutter test --no-pub
flutter build web --no-pub
```

---

## Cricsheet Historical Data Import & Attribution

1. Download T20 match JSON files from [https://cricsheet.org/downloads/](https://cricsheet.org/downloads/) into an untracked folder (e.g., `datasets/`).
2. Import `.json` matches at `http://localhost:5173/replay` to populate historical replay and **Historical Scenario Search** (`/scenarios`).
3. Include attribution to Cricsheet (`https://cricsheet.org/`) per Cricsheet's licensing terms when redistributing derived datasets or analytics.
