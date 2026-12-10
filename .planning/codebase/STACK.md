---
last_mapped_commit: d85dfe79ccd1265188c3628551d31b2ea7c2bb71
last_mapped_at: 2026-12-10
---
# Technology Stack

**Analysis Date:** 2026-12-10

## Languages

**Primary:**
- **Java 21 target (`jdk17-fallback` active on JDK 17)** - Spring Boot backend services, domain engine, ingestion, intelligence heuristics, and tests (`backend/pom.xml:15-31`). Verified local build environment runs OpenJDK `17.0.21.0.2`.
- **Dart `^3.14.2` / Flutter `3.50.2`** - Cross-platform client app targeting Android, iOS, web, Windows, macOS, and Linux (`frontend/pubspec.yaml:6-8`). Verified local SDK `Flutter 3.50.2` (`Dart 3.14.2`).
- **PostgreSQL SQL (Flyway DDL)** - Versioned database migrations `V1` through `V4` (`backend/src/main/resources/db/migration/*.sql`).

**Secondary / Legacy Prototype:**
- **TypeScript / TSX / HTML / CSS** - Unwired Vite + React UI design screen prototypes stored inside `frontend design/` (`frontend design/*/package.json`, `components.json`). Not executed or served by the active application.

## Runtime

**Backend Environment:**
- **Spring Boot `3.4.3`** (`backend/pom.xml:7-10`)
- **Java `17.0.21.0.2`** (falls back via Maven profile `jdk17-fallback` matching `[17,21)` at `backend/pom.xml:20-31`)
- **Maven Wrapper (`mvnw` / `mvnw.cmd`)** (`backend/pom.xml`, `backend/mvnw.cmd`)

**Frontend Environment:**
- **Flutter `3.50.2` (channel stable)** / **Dart `3.14.2`** (`frontend/pubspec.yaml:6-8`)
- **Package Manager:** `pub` (`frontend/pubspec.yaml`, `frontend/pubspec.lock`)

**Database Runtime:**
- **PostgreSQL `16-alpine`** for Docker local development (`docker-compose.yml:3`)
- **PostgreSQL `14.15`** via `io.zonky.test:embedded-postgres:2.1.0` for `dev` profile and JUnit integration tests (`backend/pom.xml:17,77-80`)
- **Supabase Managed PostgreSQL** (`application-supabase.yml:1-22`, external managed PostgreSQL)

## Frameworks

**Backend (`backend/pom.xml`):**
- `spring-boot-starter-web` - Servlet REST controllers, Jackson JSON, Tomcat HTTP server (`backend/pom.xml:35-38`)
- `spring-boot-starter-data-jpa` - Hibernate ORM (`ddl-auto: validate`, `open-in-view: false` in `backend/src/main/resources/application.yml:31-33`)
- `spring-boot-starter-validation` - Jakarta Bean Validation across request DTOs and controller parameters (`backend/pom.xml:39-42`)
- `spring-boot-starter-actuator` - Health and info endpoints (`/actuator/health`, `/actuator/info` in `application.yml:69-80`)
- `springdoc-openapi-starter-webmvc-ui:2.8.5` - Swagger UI at `/swagger-ui.html` and OpenAPI spec at `/v3/api-docs` (`backend/pom.xml:69-73`, `application.yml:62-66`)
- `flyway-core` & `flyway-database-postgresql` - Schema migrations (`backend/pom.xml:53-62`, `application.yml:37-42`)

**Frontend (`frontend/pubspec.yaml`):**
- `flutter` SDK - UI widget tree and rendering (`frontend/pubspec.yaml:11-12`)
- `go_router: ^14.6.2` - Declarative route tree and `StatefulShellRoute.indexedStack` bottom navigation (`frontend/lib/core/router/app_router.dart`)
- `provider: ^6.1.2` - `ChangeNotifierProvider` centralized state container `AppState` (`frontend/lib/main.dart`, `frontend/lib/state/app_state.dart`)
- `http: ^1.2.2` - REST HTTP client wrapped in `ApiClient` (`frontend/lib/core/network/api_client.dart`)
- `lucide_icons_flutter: 4.0.5` - Iconography (`frontend/pubspec.yaml:16`)
- `shared_preferences: ^2.3.3` - Declared in `frontend/pubspec.yaml:15`, currently unused across `frontend/lib/`

**Testing:**
- Backend: `spring-boot-starter-test` (JUnit 5, AssertJ, Mockito, MockMvc, `MockRestServiceServer`), `org.testcontainers:junit-jupiter`, `org.testcontainers:postgresql`, `io.zonky.test:embedded-postgres:2.1.0` (`backend/pom.xml:75-101`)
- Frontend: `flutter_test` SDK, `flutter_lints: ^6.0.0`, `http/testing.dart` (`MockClient`)

**ML & Data Engineering Stack:**
- **NOT IMPLEMENTED:** Zero Python runtime, scikit-learn, XGBoost, LightGBM, PyTorch, pandas, Parquet/feature-store, or external inference service exists anywhere in the repository (`backend/pom.xml`, root tree). Current "predictions" use pure-Java deterministic/heuristic algorithms (`WinProbabilityService`, `BowlingAllocationPredictor`, `KeyOverAnalyzer`).

## Key Dependencies

**Critical Backend Dependencies:**
- `org.postgresql:postgresql` (`runtime` scope in `backend/pom.xml:63-67`)
- `io.zonky.test:embedded-postgres:2.1.0` - Declared in **`compile` scope** (`backend/pom.xml:77-80`), packaging Windows/Linux/macOS Postgres binaries inside production artifacts unless separated
- `org.springframework.boot:spring-boot-starter-security` - **Absent** (no authentication, RBAC, or JWT validation library installed)

**Critical Frontend Dependencies:**
- `http`, `go_router`, `provider`, `lucide_icons_flutter` (`frontend/pubspec.yaml:10-16`)
- Missing real-media dependencies: no `video_player`, `speech_to_text`, `flutter_tts`, `flutter_secure_storage`, or `livekit_client` / WebRTC SDK

## Configuration

**Backend Properties (`backend/src/main/resources/`):**
- Base config: `application.yml` (port `SERVER_PORT:8080`, HikariCP pool `10/2`, `open-in-view: false`, `ddl-auto: validate`, Flyway `public`, multipart max `5MB`, CORS origins `http://localhost:*,http://127.0.0.1:*,http://[::1]:*`, optional `.env` / `../.env` import)
- Dev profile: `application-dev.yml` (`crickbro.seed.demo-data: true`) + `EmbeddedPostgresConfig` (`@Profile("dev")` random localhost EmbeddedPostgres on port `0`)
- Supabase profile: `application-supabase.yml` (`CrickBroSupabasePool` pool `5/1`, `sslmode=require`, `CRICKBRO_DB_SCHEMA:crickbro`, Flyway `create-schemas: true`)

**Frontend Configuration:**
- Build-time `--dart-define=API_BASE_URL=...` (`frontend/lib/core/config/api_config.dart:7-29`), defaulting to `http://10.0.2.2:8080` on Android and `http://localhost:8080` on web/desktop, HTTP timeout `15s`

## Platform Requirements

**Development:**
- JDK 17+ (JDK 21 preferred per `pom.xml:15`)
- Docker Desktop (optional for `docker-compose.yml` or Testcontainers; falls back to `EmbeddedPostgres` when Docker daemon is unavailable)
- Flutter SDK (`3.50.2` verified locally; `flutter analyze` currently flags 46 info-level `package:flutter/material.dart` deprecations on `>=3.47`)

**Production (Intended vs Actual):**
- Intended: Spring Boot JAR connecting to Supabase PostgreSQL + Android/Web/Desktop Flutter builds
- Actual blocking gaps: `embedded-postgres` in `compile` scope; `frontend/android/app/src/main/AndroidManifest.xml` omits `android.permission.INTERNET` (only `debug/AndroidManifest.xml` has it); `frontend/android/app/build.gradle.kts:36` signs release builds with debug keys

---

*Stack analysis: 2026-12-10*
