---
last_mapped_commit: d85dfe79ccd1265188c3628551d31b2ea7c2bb71
last_mapped_at: 2026-12-10
---
# Codebase Structure

**Analysis Date:** 2026-12-10

## Directory Layout

```
D:\CrickBro\
├── .env.example                       # Root environment template (DB, Supabase, Cricket API)
├── .gitignore                         # Ignores .env, target/, build/, .dart_tool/, IDE files
├── PRD.md                             # Stage 1 product requirements & acceptance criteria (391 lines)
├── README.md                          # Stale project setup doc (still references React + Vite)
├── progress.txt                       # 6-line Stage 1 status note
├── docker-compose.yml                 # Local Postgres 16 Alpine container definition
├── docs/                              # Architecture & audit markdown documentation
│   ├── ARCHITECTURE.md                # Outdated Stage 0/1 React+Spring architecture overview
│   ├── DATA_DICTIONARY.md             # Domain glossary & metrics documentation
│   ├── EXTERNAL_SERVICES.md           # Unconfigured vs integrated external provider matrix
│   ├── FEATURE_AUDIT.md               # Previous Stage 1 feature audit (modified in working tree)
│   ├── IMPLEMENTATION_ROADMAP.md      # Multi-stage roadmap (Stage 1 -> Stage 2 -> Stage 3)
│   └── TEST_RESULTS.md                # Historical Stage 1 test log snapshot
├── backend/                           # Spring Boot 3.4.3 Maven application
│   ├── .env.example                   # Backend-local environment template
│   ├── pom.xml                        # Maven build descriptor (Java 21 / jdk17-fallback)
│   ├── mvnw / mvnw.cmd                # Maven wrapper scripts
│   └── src/
│       ├── main/java/com/crickbro/    # 80+ Java source files across 11 packages
│       ├── main/resources/            # application*.yml & Flyway db/migration/V1..V4.sql
│       └── test/                      # 22 JUnit test classes & fixture/eval JSON datasets
├── frontend/                          # Active Flutter application (50 .dart files in lib/, 8 tests)
│   ├── pubspec.yaml                   # Flutter dependencies & 4 bundled static JPEG assets
│   ├── analysis_options.yaml          # Uses package:flutter_lints/flutter.yaml
│   ├── android/ / ios/ / web/ / ...   # Platform runners (AndroidManifest, build.gradle.kts, etc.)
│   ├── assets/images/                 # 4 static images used by reels & fallback banners
│   ├── lib/                           # Application source (core/, data/, features/, state/, widgets/)
│   └── test/                          # Unit & widget tests (8 test files, 18 test cases)
└── frontend design/                   # Orphaned Figma/React+Vite prototype exports (40+ subdirs/PNGs)
```

## Directory Purposes

- `backend/src/main/java/com/crickbro/api/` - Core match & replay controllers (`MatchController`, `ReplayController`), `GlobalExceptionHandler`, `PaginationHeaders`, and core DTOs (`api/dto/`).
- `backend/src/main/java/com/crickbro/domain/` - Framework-free cricket rules engine (`MatchEngine`, `MatchState`, `InningsState`, `BallEvent`, `Overs`, enums, exceptions).
- `backend/src/main/java/com/crickbro/persistence/` - JPA `@Entity` classes (`MatchEntity`, `InningsEntity`, `BallEventEntity`, `PlayerEntity`, `PlayerAliasEntity`, `PlayerMatchupStatEntity`, `HistoricalTacticalEventEntity`, `ReplaySessionEntity`) and core Spring Data repositories.
- `backend/src/main/java/com/crickbro/service/` - Core local match and replay services (`MatchService`, `ReplayService`, `CricsheetParser`, `ResourceNotFoundException`).
- `backend/src/main/java/com/crickbro/cricketdata/` - Live external provider integration (`CricketDataProvider`, `CricketDataOrgProvider`, `CricketDataCacheService`, `LiveMatchController`, `NormalizedMatchModels`).
- `backend/src/main/java/com/crickbro/historical/` - Historical Cricsheet batch ingestion, player resolution, tactical extraction, matchup analysis, and scenario search.
- `backend/src/main/java/com/crickbro/intelligence/` - Match & ball-level analytics (`WinProbabilityService`, `BowlingAllocationPredictor`, `BowlingQuotaCalculator`, `KeyOverAnalyzer`, `BallInsightService`, `WinProbabilityEvaluator`).
- `backend/src/main/java/com/crickbro/social/` - Reels entities/repos, demo seeder, controller (`ReelsController`), and `ReelsService`.
- `backend/src/main/java/com/crickbro/ai/` - AI conversation entities/repo, controller (`AiCompanionController`), and `AiCompanionService`.
- `backend/src/main/java/com/crickbro/discovery/` - User preference entity/repo, player/team aggregation, notifications, and search (`DiscoveryController`, `DiscoveryService`).
- `backend/src/main/java/com/crickbro/streaming/` - Anonymous fan matchmaking sessions (`StreamingMatchmakingService`), moderation reporting (`FanConnectReportEntity`), and watch-along metadata (`StreamingController`).
- `backend/src/main/java/com/crickbro/config/` - Spring wiring (`DomainConfig`, `WebConfig`, `EmbeddedPostgresConfig`, `RequestCorrelationFilter`).
- `backend/src/main/resources/db/migration/` - Flyway SQL scripts (`V1` through `V4`).
- `frontend/lib/core/` - App config (`ApiConfig`), HTTP wrapper (`ApiClient`), `GoRouter` tree (`app_router.dart`), visual theme (`crick_theme.dart`), and cricket math utils (`cricket_math.dart`).
- `frontend/lib/data/` - API client service (`CrickbroApiService`), JSON model classes (`match_models.dart`, `intelligence_models.dart`, `social_ai_models.dart`), and demo fallbacks (`SampleDataRepository`).
- `frontend/lib/state/` - Single global `AppState` ChangeNotifier (`app_state.dart`, 753 lines).
- `frontend/lib/features/` - Feature modules (`opening/`, `home/`, `match_centre/`, `discovery/`, `reels/`, `ai_chat/`, `streaming/`).
- `frontend/lib/widgets/` - Reusable UI widgets (`CrickCard`, `CrickShellScaffold`, `DeliveryChip`, `MomentumTrendChart`, `SegmentedTabs`, `TeamBadge`, `WagonWheelPainter`, `FeedStatusBanner`).

## Key File Locations

- **Backend Entrypoint:** `backend/src/main/java/com/crickbro/CrickBroApplication.java`
- **Backend Match Engine:** `backend/src/main/java/com/crickbro/domain/MatchEngine.java`
- **Backend Live Cache:** `backend/src/main/java/com/crickbro/cricketdata/CricketDataCacheService.java`
- **Backend Config:** `backend/src/main/resources/application.yml`, `application-supabase.yml`, `application-dev.yml`
- **Database Schema Migrations:** `backend/src/main/resources/db/migration/V1__init_schema.sql`..`V4__stage1_query_indexes.sql`
- **Frontend Entrypoint & Routing:** `frontend/lib/main.dart`, `frontend/lib/core/router/app_router.dart`
- **Frontend State & API Client:** `frontend/lib/state/app_state.dart`, `frontend/lib/data/services/crickbro_api_service.dart`

## Naming Conventions

- **Backend Packages:** Feature-sliced for newer modules (`ai`, `discovery`, `social`, `streaming`, `historical`, `intelligence`, `cricketdata`) mixed with layer-sliced packages for core engine (`api`, `service`, `domain`, `persistence`, `config`).
- **Database Tables & Columns:** `snake_case` tables (`ball_events`, `player_matchup_stats`) and constraints (`uq_*`, `idx_*`), mapped via JPA `@Column(name = "...")`.
- **Flutter Files:** `snake_case.dart` aligned with primary widget/class names (`home_screen.dart` -> `HomeScreen`).

## Where to Add New Code

- **Spring Security / Auth (Stage 2 prerequisite):** New `com.crickbro.security` package + Flyway `V5+` user/profile & RLS migrations; update `backend/pom.xml`, `WebConfig.java`, and all clientId-based services (`ReelsService`, `DiscoveryService`, `AiCompanionService`, `StreamingMatchmakingService`).
- **Async Data Ingestion & Job Tracking:** Separate ingestion worker package or external worker service persisting job state in a new PostgreSQL `ingestion_jobs` table + raw payload storage, replacing synchronous 5MB multipart handlers.
- **ML Inference / Feature Store (Stage 2+):** Dedicated Python training/serving service + schema tables (`ml_model_versions`, `predictions`, normalized `teams`/`venues`/`competitions`), invoked via typed HTTP/gRPC client from `com.crickbro.intelligence`.
- **Flutter Feature Extensions:** Add screen under `frontend/lib/features/<domain>/`, route inside `frontend/lib/core/router/app_router.dart`, and avoid routing backend failures into `SampleDataRepository`.

## Special Directories

- `frontend design/` - Unintegrated Vite/React/Tailwind UI design references & static PNG screenshots left over from the pre-Flutter prototype; safe to archive or exclude from production builds once Flutter parity is signed off.
- `.planning/codebase/` - Audit/mapping documentation generated by `/gsd-map-codebase`.

---

*Codebase structure analysis: 2026-12-10*
