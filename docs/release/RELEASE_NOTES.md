# CrickBro Release Notes — `v1.0.0+1-rc1`

**Release Candidate Identifier:** `crickbro-v1.0.0+1-rc1`  
**Base Source Commit:** `7349a304d4693e99bc584ef293ff5cec8b7f20c5` (branch `main`, uncommitted RC working tree preserved cleanly — see `git status` and Milestone 16 inventory)  
**Date:** `2026-12-26`  
**ML Status:** **DISABLED** (`CRICKBRO_ML_ENABLED=false`, zero models promoted)  
**Tournament Simulation:** **DISABLED** (`CRICKBRO_TOURNAMENT_SIM_ENABLED=false`)

## Summary of Changes Since `7349a304d469`

### Data Integrity, Identity & Offline Archive Determinism
- **Phase 24-D v2 harness provenance (`OfflineArchiveHarness`, `OfflineArchiveHarnessCli`):** Bumped to `phase24d-manifest-v2` / `phase24d-quality-report-v2` with `HARNESS_VERSION=2.0.0`, `PARSER_VERSION=cricsheet-parser-v2`, `CLASSIFICATION_RULE_VERSION=phase24d-rules-v2`, `--source-commit`, variable `runMetadata`, and stripped `deterministicContentSha256`. Verified double-run byte-identical determinism across all 7,600 authentic Cricsheet files.
- **V11 Tier 1 migration (local only — NOT applied to live Supabase):** Canonical match key generated column (`Hybrid A + C`), strict positive-integer regex scoped to `source = 'CRICSHEET_ARCHIVE'`, case-insensitive trimmed uniqueness, fail-closed `DO $$` collision preflight, `tie_breaker_method` / `tie_breaker_winner`, provenance schema versioning.
- **V12 Tier 2 migration (local only — NOT applied to live Supabase):** `match_replacements` table with forced RLS, `innings.revised_max_legal_balls`, `matches.outcome_method` strict allowlist (`'D/L'`, `'Awarded'`), `ball_events.non_boundary`, non-leakage filters in `ml/src/crickbro_ml/db.py`.
- **Exact cricket notation parsing (`DEF-003` fixed):** Replaced floating-point overs conversion with exact `BigDecimal.toPlainString()` + regex legal-ball conversion in `CricsheetParser` and `CricsheetReconciliationAdapter`.
- **Bootstrap role `search_path` fix (`DEF-012` fixed):** Discovered during live full-stack E2E testing against `CRICKBRO_DB_SCHEMA=crickbro`; updated `scripts/supabase_bootstrap_roles.sql` to set `ALTER ROLE crickbro_app SET search_path = <schema>, public` and `ALTER ROLE crickbro_ml_ro SET search_path = <schema>, public` for PgBouncer-safe `JdbcTemplate` execution.

### Security, CI/CD & Reliability
- **`SecurityConfig.java` (`DEF-006` fixed):** Populates `correlationId` from SLF4J `MDC` on `401`/`403` JSON error responses.
- **`.github/workflows/ci.yml` (`DEF-005`, `DEF-007` fixed):** Pinned Flutter `3.50.4`; added PostgreSQL `16` and `17` SCRAM service-container `postgres-matrix` job.
- **`.github/workflows/release-build.yml`:** Pinned Flutter `3.50.4`; enforced single final `if: ${{ always() }}` gate requiring all 3 Trivy scans (`trivy-backend`, `trivy-ml`, `trivy-web`) to pass without silent skips.
- **`docker-compose.prod.yml` (`DEF-010` fixed):** Added explicit CPU/memory limits to `ml`, `backend`, and `frontend-web`.
- **ML test harness (`DEF-001` fixed):** Parameterized `CRICKBRO_EXPECTED_PG_MAJOR` (16 or 17) and updated migration checks to V1–V12; fixed Windows `WinError 6` redirected stdin handles (`stdin=subprocess.DEVNULL`).
- **Environment templates:** Added `.env.local.example`, `.env.ci.example`, `.env.staging.example`, `.env.production.example` (placeholders only; ML & tournament simulation `false`).

### Frontend Truthfulness & UX
- **Streaming Hub truthfulness (`DEF-008` fixed):** Removed silent fake live-stream fallback (`"India vs Australia"`, `"Gill's fluent 90"`, `"1.8M views"`); surfaces real loading/error+Retry/empty states and restricts sample items strictly to explicit Demo Preview mode.
- **Settings version alignment (`DEF-009` fixed):** Updated displayed version `'CrickBro · v2.4.1'` → `'CrickBro · v1.0.0+1'` matching `pubspec.yaml`.

### Explicitly Unchanged / Protected
- `backend/src/main/java/com/crickbro/domain/MatchEngine.java`: **0 diff** (SHA-256 unchanged).
- `backend/src/main/java/com/crickbro/intelligence/WinProbabilityService.java`: **0 diff** (SHA-256 unchanged).
- Flyway `V1`–`V10`: **0 diff** (SHA-256 unchanged).

### Known Open Conditions (Why Not `GO`)
- Phase 24 reconciliation rate is `89.7282%` (< `99.5%` required threshold) → Phase 24 `REVIEW_REQUIRED`, Phase 25 ML promotion `BLOCKED`.
- Live Supabase staging (`mmvsqckeoklyopzjsedi`), PG 16 live server execution, Docker container builds, Trivy CLI, and Gitleaks CLI were unavailable / unauthorized locally and remain pending owner/CI execution.
