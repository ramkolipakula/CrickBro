# CrickBro --- Product Requirements Document (PRD)

**Status:** Draft for implementation\
**Product:** CrickBro\
**Primary platforms:** Flutter mobile app, Spring Boot backend\
**Development database:** Supabase PostgreSQL\
**Execution model:** Ralph Loop (iterative, task-by-task implementation)

------------------------------------------------------------------------

## 1. Product Overview

CrickBro is a cricket analytics application that helps users explore
cricket matches, teams, players, statistics, and data-driven match
analysis. The Flutter application communicates with a Spring Boot
backend. The backend owns business logic, persistence,
authentication/authorization, and access to any ML prediction service.

The project has already been migrated to Flutter, connected to Spring
Boot, and pushed to GitHub. This PRD is intended to guide an autonomous
coding loop through repository inspection, gap analysis, and incremental
completion without replacing working code unnecessarily.

## 2. Product Goals

1.  Complete existing user-facing flows so visible controls work end to
    end.
2.  Replace mock or hardcoded production-facing data with real backend
    data.
3.  Connect the backend to Supabase PostgreSQL for development.
4.  Establish a reliable historical cricket data ingestion pipeline.
5.  Build an ML workflow that can be evaluated honestly on unseen
    matches.
6.  Improve security, maintainability, test coverage, and developer
    setup.
7.  Keep the application buildable and testable throughout
    implementation.

## 3. Non-Goals

-   Guaranteeing 95% prediction accuracy.
-   Rewriting the application from scratch.
-   Introducing microservices without a demonstrated need.
-   Scraping websites in violation of their terms or data licences.
-   Creating features that are not supported by the current product
    direction.
-   Treating mock data, static UI, or placeholder responses as completed
    functionality.
-   Exposing database credentials or privileged Supabase keys in the
    Flutter client.

## 4. Users and Core Use Cases

### Primary user

A cricket fan who wants to explore match information, player/team
statistics, and useful analytical insights.

### Core use cases

-   Browse available matches and match details.
-   Explore teams, players, competitions, and statistics where supported
    by the current app.
-   View analysis and predictions for eligible matches.
-   Review prior predictions or analysis if that feature exists in the
    current product.
-   Sign in and manage a profile if authentication is part of the
    current implementation.

The coding agent must verify the actual screens and feature scope from
the repository before adding new user journeys.

## 5. Architecture Requirements

### Required request flow

`Flutter → Spring Boot REST API → Supabase PostgreSQL`

If the ML code is Python-based or benefits from an isolated runtime:

`Flutter → Spring Boot → ML prediction service`

### Responsibilities

**Flutter** - Presentation, navigation, client-side state, input
validation, and API consumption. - Must not contain database credentials
or privileged service keys. - Must not be the source of truth for
cricket records or prediction results.

**Spring Boot** - REST API, business rules,
authentication/authorization, data validation, persistence, and
orchestration of ML requests. - Must validate requests and enforce
user-level access. - Must return consistent error responses.

**Supabase PostgreSQL** - Development relational database. - Stores
cricket data, application data, prediction records, and model metadata
as required.

**ML service / training environment** - Historical data preparation,
feature engineering, training, evaluation, model versioning, and
inference. - Do not introduce a separate service unless it is justified
by the existing implementation or runtime needs.

## 6. Functional Requirements

### FR-1: Repository audit

Before implementation, inspect the repository and produce a feature
inventory.

For each feature, classify it as: - Complete and verified - Partially
implemented - UI-only / mocked - Missing - Broken - Blocked by external
dependency

Include relevant file paths, evidence, dependencies, priority, and
acceptance criteria.

### FR-2: Flutter completion

-   Every visible button, menu item, and action must perform its
    intended function.
-   Every screen that needs data must use the backend API.
-   Remove mock data from production-facing flows, retaining it only in
    explicitly labelled development/demo fixtures or tests.
-   Provide loading, empty, error, and success states where applicable.
-   Handle expired sessions and API failures without crashing.
-   Validate user input.
-   Preserve the current visual design unless a change is required for
    usability or correctness.
-   Avoid broad redesigns unrelated to a verified requirement.

### FR-3: Backend API

-   Use appropriate REST conventions and HTTP status codes.
-   Keep business logic out of controllers where practical.
-   Use request/response DTOs rather than exposing persistence entities
    directly.
-   Validate incoming requests.
-   Provide centralized exception handling and consistent error formats.
-   Support pagination for potentially large collections.
-   Add authorization checks to user-specific endpoints.
-   Avoid N+1 queries and unbounded result sets.
-   Document endpoints using the existing API documentation approach, or
    add OpenAPI if absent and appropriate.

### FR-4: Supabase database integration

-   Configure Spring Boot to connect to Supabase PostgreSQL using
    environment variables.
-   Use PostgreSQL JDBC and Spring Data JPA where compatible with the
    current backend.
-   Use Flyway for version-controlled schema migrations.
-   Do not rely on Hibernate `ddl-auto=update` as the schema migration
    strategy.
-   Use SSL for hosted database connections.
-   Configure connection pooling and a health check.
-   Keep local/development and production configuration separate.
-   Provide safe seed data for development.
-   Never commit credentials.

Required configuration should be documented and may include: -
`SUPABASE_DB_URL` - `SUPABASE_DB_USERNAME` - `SUPABASE_DB_PASSWORD`

Use the actual variable names consistently throughout the code and
documentation.

### FR-5: Database model

Inspect the current schema and implement only the entities needed by
verified product features. Candidate entities include:

-   User and user profile
-   Team
-   Player
-   Venue
-   Competition and season
-   Match
-   Innings
-   Delivery / ball event
-   Scorecard and statistics
-   Prediction and prediction result
-   Model version
-   Data ingestion job

Requirements: - Use stable internal IDs and preserve external source
IDs. - Enforce foreign keys and uniqueness. - Prevent duplicate
match/player/team records. - Add indexes for common lookup and join
paths. - Store timestamps consistently. - Track source provenance and
import status for ingested data. - Avoid unnecessary denormalization;
use derived tables/materialized views only when justified.

### FR-6: Historical cricket data

Evaluate Cricsheet as the initial source: https://cricsheet.org/

Use structured JSON data where available. Respect the source's current
licence and attribution requirements.

The ingestion pipeline must: 1. Import or download supported source
files reproducibly. 2. Validate file structure and required fields. 3.
Parse match metadata, teams, players, innings, deliveries, extras,
wickets, and available super-over information. 4. Map source identities
to stable database identities. 5. Detect duplicates and make re-runs
idempotent. 6. Handle incomplete or unsupported records without silently
corrupting data. 7. Record import status, source, dataset/version, and
timestamps. 8. Support incremental imports. 9. Produce a summary report.

The report must include: - Total imported matches - Matches by format,
competition, and year when available - Total deliveries - Matches with
incomplete or missing ball-by-ball data - Duplicate records detected -
Parsing failures and skipped files

Do not assume all historical matches have full ball-by-ball coverage.
Store coverage metadata and expose it to downstream analytics.

### FR-7: ML training and prediction

First inspect existing ML code and supported prediction features. Do not
create unrelated models.

For each supported task: - Define the prediction target. - Define
eligible input features and prediction timing. - Create a reproducible
data preparation pipeline. - Handle missing values explicitly. - Prevent
target leakage. - Split data chronologically into train, validation, and
test sets. - Keep all records from a match in the same split. - Compare
against a simple baseline. - Evaluate with task-appropriate metrics. -
Save model artifacts and metadata. - Record model version for each
prediction. - Make predictions reproducible where feasible.

For classification tasks, report appropriate metrics such as accuracy,
precision, recall, F1, log loss, Brier score, and calibration where
applicable. For regression tasks, report MAE and RMSE.

**Accuracy requirement:** Do not claim or optimize for a blanket 95%
accuracy target without evidence. Report actual performance on an
untouched chronological test set and explain limitations. A model is
accepted only if it beats a relevant baseline and its evaluation is
reproducible.

### FR-8: ML inference integration

-   Spring Boot validates prediction requests.
-   Required match and feature data are retrieved from trusted sources.
-   Input features are generated consistently with training.
-   The model/service returns a typed prediction response.
-   Prediction records include model version, input match, creation
    time, and relevant output.
-   Handle unavailable models, incomplete match data, and inference
    timeouts gracefully.
-   Do not present predictions as certainties.

### FR-9: Security and privacy

-   No secrets in source control, app bundles, logs, or API responses.
-   No privileged Supabase service-role key in Flutter.
-   Validate authentication tokens server-side if Supabase Auth is used.
-   Enforce authorization for user-owned data.
-   Validate and sanitize inputs.
-   Configure CORS deliberately.
-   Use secure production configuration.
-   Avoid logging sensitive user data.
-   Review dependencies for known vulnerabilities where tooling is
    available.

### FR-10: Observability and reliability

-   Provide structured logs for backend errors and ingestion jobs.
-   Include request correlation IDs where practical.
-   Expose application and database health checks.
-   Handle transient external API/database failures with bounded retries
    where safe.
-   Do not retry non-idempotent operations blindly.
-   Add timeouts to external service calls.
-   Record ingestion and ML job status.

## 7. Non-Functional Requirements

### Performance

-   Avoid unbounded database queries.
-   Paginate large lists.
-   Add indexes based on real query patterns.
-   Cache only where correctness and invalidation are understood.
-   Measure performance before introducing complex optimization.

### Maintainability

-   Follow the repository's established conventions unless they are
    demonstrably harmful.
-   Keep changes small and reviewable.
-   Avoid duplicate implementations.
-   Keep configuration externalized.
-   Document setup and operational commands.

### Reliability

-   Application should fail gracefully when APIs, database, or ML
    inference are unavailable.
-   Data ingestion must be restartable and idempotent.
-   Model training must be reproducible from documented data and code
    versions.

## 8. Testing and Acceptance Criteria

### Flutter

-   Unit tests for important state and business logic.
-   Widget tests for critical screens and states.
-   API integration tests or mocked contract tests.
-   Verify loading, empty, error, and success states.

### Spring Boot

-   Unit tests for service logic.
-   Controller/API tests for validation and response codes.
-   Repository tests against PostgreSQL-compatible behavior.
-   Migration tests.
-   Authorization tests for protected endpoints.

### Data pipeline

-   Parser tests for normal and edge-case innings/deliveries.
-   Duplicate and idempotency tests.
-   Invalid-file handling tests.
-   Reconciliation checks against source scorecards where possible.

### ML

-   Feature pipeline tests.
-   Leakage checks.
-   Chronological split verification.
-   Baseline comparison.
-   Reproducible evaluation report.
-   Model loading and inference tests.

### Definition of Done

A task is complete only when: 1. The relevant code is implemented. 2.
The feature works end to end where applicable. 3. Tests have been run
and results reported. 4. No placeholder behavior remains in the
completed scope. 5. Documentation/configuration is updated. 6. No
secrets are introduced. 7. The app/backend builds successfully, or any
pre-existing build failure is clearly documented with evidence.

## 9. Ralph Loop Execution Instructions

Work in small, bounded iterations.

At the start of each iteration: 1. Read this PRD. 2. Inspect the
repository and current Git status. 3. Read the existing implementation
and project instructions. 4. Identify the highest-priority incomplete
requirement that can be completed safely. 5. Define a narrow task and
its acceptance criteria.

During the iteration: - Implement only that task and necessary
dependencies. - Preserve unrelated changes. - Add or update tests. - Run
relevant tests/builds. - Fix failures caused by the change. - Update the
task checklist and progress notes.

At the end of the iteration: - Summarize changed files. - Report tests
and exact results. - Record blockers and remaining work. - Commit only
if the project's workflow explicitly expects the loop to commit; use a
clear commit message. - Do not mark a task complete without
verification.

Prioritize in this order: 1. Build blockers and security issues 2.
Repository audit and architecture gaps 3. Backend/database foundation 4.
Critical API and Flutter integration 5. Historical data ingestion 6. ML
pipeline and evaluation 7. Remaining UX, reliability, documentation, and
optimization

Do not repeatedly revisit completed tasks unless new evidence shows they
are broken.

## 10. Final Project Report

When the implementation scope is complete, report:

-   Features completed
-   Features still incomplete
-   Files and major modules changed
-   Database migrations added
-   Historical data coverage and ingestion counts
-   ML task definitions and test metrics
-   Tests/builds executed and their results
-   Security issues addressed
-   Known limitations
-   Exact instructions to run the project locally

Never fabricate successful tests, data counts, API availability, or ML
metrics.
