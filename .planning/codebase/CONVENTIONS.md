---
last_mapped_commit: d85dfe79ccd1265188c3628551d31b2ea7c2bb71
last_mapped_at: 2026-12-10
---
# Coding Conventions

**Analysis Date:** 2026-12-10

## Naming Patterns

**Java (`backend/`):**
- Classes & records: `PascalCase` (`MatchEngine`, `MatchDtos`, `HistoricalIngestionService`).
- Controllers end in `Controller`; services end in `Service` or domain-specific noun (`CricsheetParser`, `TacticalEventExtractor`, `WinProbabilityEvaluator`); JPA entities end in `Entity` (placed either under `com.crickbro.persistence.*` for core cricket tables or inside feature packages for `ai`, `discovery`, `social`, `streaming`); repositories end in `Repository`.
- Methods & variables: `camelCase`. Constants: `UPPER_SNAKE_CASE`.
- Package convention inconsistency: Earlier code uses horizontal layer packages (`api`, `service`, `domain`, `persistence`), whereas newer modules (`social`, `ai`, `discovery`, `streaming`, `historical`) bundle controllers, services, entities, repositories, and DTO records inside single feature packages.

**Dart (`frontend/`):**
- Files: `snake_case.dart` (`match_centre_screen.dart`, `crickbro_api_service.dart`).
- Types/widgets/enums: `PascalCase` (`CrickCard`, `FeedStatusBanner`, `DataFeedStatus`).
- Private widget helpers/painters: leading underscore (`_MomentumPainter`, `_SwingChip`).

## Code Style

**Backend:**
- Uses Java 17 compatible language features (`records`, switch expressions, `var` locally, pattern variables) alongside standard Spring dependency injection (constructor injection throughout all services and controllers).
- No automated formatting/lint plugin (Checkstyle/Spotless/ErrorProne) is configured in `backend/pom.xml`.
- Validation inconsistency: Newer endpoints annotate controllers with `@Validated` and DTO records with `@Size`/`@Min`/`@Max`/`@Pattern`/`@Email`, but several request records (`AiChatRequest`, `CreateReelRequest`, `CreateCommentRequest`, `SendFanMessageRequest`, `ImportCricsheetRequest.sourceName`, `ReplayControlRequest.sourceName`) still omit string length bounds.

**Frontend:**
- Configured with `package:flutter_lints/flutter.yaml` in `frontend/analysis_options.yaml`.
- Uses `CrickColors`, `CrickSpacing`, `CrickTextStyles`, and `CrickTheme.buildLightTheme()` (`frontend/lib/core/theme/crick_theme.dart`) for centralized theme tokens.
- Verified `flutter analyze --no-pub` on local SDK `Flutter 3.50.2` / `Dart 3.14.2` exits with code `1` due to `46` info-level `deprecated_member_use` notices (`package:flutter/material.dart` deprecated after `v3.47.0-0.0.pre` in favor of `package:material_ui/material_ui.dart`), with zero non-material warnings or errors.

## Import Organization

- **Java:** Feature/application imports first, standard Spring/Jakarta imports next, `java.*` imports grouped; explicit class imports rather than wildcard imports.
- **Dart:** `dart:*` imports, `package:crickbro/...` absolute package imports, then `package:flutter/...` and third-party packages.

## Error Handling

- **Backend:** Throws explicit domain/service exceptions (`ResourceNotFoundException`, `UnsupportedCricketRuleException`, `InvalidMatchStateException`, `ProviderException`, `ProviderRateLimitException`, `IllegalArgumentException`) caught centrally by `@RestControllerAdvice` (`GlobalExceptionHandler.java`). External provider error strings pass through `redactApiKey()` and `sanitizeProviderMessage()` to prevent secret leakage.
- **Frontend:** `ApiClient` raises `ApiException`, but `AppState` (`frontend/lib/state/app_state.dart`) and feature tabs (`InsightsTab`, `TeamProfileScreen`, `ReelStageCard`) catch exceptions and silently render `SampleDataRepository` fixtures or hardcoded metrics instead of surfacing actionable errors.

## Logging

- **Backend:** SLF4J `LoggerFactory.getLogger(...)` in key orchestration classes (`CricketDataOrgProvider`, `CricketDataCacheService`, `AiCompanionService`, `GlobalExceptionHandler`, `PostgresIntegrationTestSupport`).
- **Correlation:** `RequestCorrelationFilter` sets `X-Correlation-Id` and populates SLF4J MDC key `correlationId`, though default logging configuration in `application.yml` omits a custom log pattern exposing `%X{correlationId}`.
- **Frontend:** Uses no structured logger; network errors are typically swallowed silently.

## Comments

- Backend domain and analytics classes rely on short Javadoc/class headers explaining cricket rules, resource limits, and data caveats (`CricketDataCacheService`, `MatchEngine`, `WinProbabilityService`).
- Several stale comments/docs remain in repository markdown files (`README.md`, `docs/ARCHITECTURE.md`) referencing React/Vite instead of Flutter.

## Function Design

- **Oversize Service Methods & Large Widgets:** Multiple classes pack parsing, querying, aggregation, DTO records, and sample fallbacks into 400–750+ line files (`MatchEngine.java`: 757 lines, `CricketDataOrgProvider.java`: 745 lines, `ReplayService.java`: 603 lines, `PlayerMatchupService.java`: 596 lines, `BallInsightService.java`: 529 lines, `DiscoveryService.java`: 499 lines; Flutter `app_state.dart`: 753 lines, `reel_viewer_screen.dart`: 759 lines, `home_screen.dart`: 746 lines, `fan_connect_panel.dart`: 634 lines, `sample_data_repository.dart`: 939 lines).
- **DTO Placement Inconsistency:** Core API DTOs live cleanly in `com.crickbro.api.dto.*`, while newer feature DTO records are nested inside `*Service.java` classes (`ReelsService`, `AiCompanionService`, `DiscoveryService`, `StreamingMatchmakingService`, `BallInsightService`, `HistoricalTacticalService`), mixing service implementation with wire contracts.

## Module Design

- Pure Java domain module (`com.crickbro.domain`) maintains clean isolation from Spring/JPA, constructed in `DomainConfig`.
- Historical analytics (`com.crickbro.historical`) and intelligence (`com.crickbro.intelligence`) cross-couple directly to JPA repositories without intermediate read-model/query-repository boundaries, leading to repeated full-table loads across services.

---

*Coding conventions analysis: 2026-12-10*
