---
phase: 16-real-cricsheet-bulk-ingestion-and-data-quality-gate
plan: 01
subsystem: backend-ingestion-and-ml-eligibility
tags: [cricsheet, reconciliation, matchengine, data-quality, postgres, ml-eligibility]
requires: []
provides:
  - Read-only MatchEngine reconciliation adapter (CricsheetReconciliationAdapter)
  - Mutually exclusive terminal record statuses (EXCLUDED, DUPLICATE, UNSUPPORTED_EVENT, CRITICAL_MISMATCH, RECONCILED)
  - Denominator-invariant quality report persisted in dataset_versions.coverage_json
  - Canonical (source, external_match_id) duplicate and changed-hash conflict detection
  - Positive RECONCILED-only ML dataset eligibility filter in ml/src/crickbro_ml/db.py
affects:
  - Phase 17 Win Probability ML Training, Calibration & Promotion Gate
tech-stack:
  added: []
  patterns:
    - Read-only MatchEngine adapter for semantic cricket reconciliation
    - Advisory-locked (source, external_match_id) idempotency with changed-hash conflict rejection
    - JSONB reconciledMatchIds gate for read-only ML extraction
key-files:
  created:
    - backend/src/main/java/com/crickbro/historical/CricsheetReconciliationAdapter.java
    - backend/src/test/java/com/crickbro/historical/CricsheetReconciliationTest.java
    - backend/src/test/java/com/crickbro/historical/Phase16PostgresIntegrationTest.java
    - ml/tests/test_dataset_eligibility.py
  modified:
    - backend/src/main/java/com/crickbro/historical/HistoricalIngestionService.java
    - backend/src/main/java/com/crickbro/persistence/MatchRepository.java
    - ml/src/crickbro_ml/db.py
key-decisions:
  - "Preserved MatchEngine.java and Flyway V1-V10 untouched; no V11 migration added."
  - "Derived ML eligibility strictly from positive RECONCILED status persisted in dataset_versions.coverage_json -> reconciledMatchIds."
  - "Kept crickbro.ml.enabled=false and Stage 1 fallback active."
patterns-established:
  - "Reconciliation precedence: EXCLUDED -> DUPLICATE -> UNSUPPORTED_EVENT -> CRITICAL_MISMATCH -> RECONCILED."
  - "Denominator invariant: totalArchiveFiles == excludedRecords + duplicateRecords + unsupportedEventQuarantined + criticalMismatches + reconciledMatches."
duration: 1 session
completed: 2026-12-15
---

# Phase 16 Plan 01: Curated Cricsheet Bulk Ingestion & Data Quality Gate Summary

**Implemented read-only `MatchEngine` semantic reconciliation, canonical `(source, external_match_id)` duplicate/hash-conflict handling, denominator-invariant `coverage_json` reporting, and positive `RECONCILED`-only ML eligibility filtering.**

## What Was Implemented

1. **Read-Only `MatchEngine` Reconciliation Adapter (`CricsheetReconciliationAdapter.java`):**
   - Classifies curated format buckets (`IPL`, `T20I`, `ODI`, `UNKNOWN`) and enforces mutually exclusive terminal statuses (`EXCLUDED`, `DUPLICATE`, `UNSUPPORTED_EVENT`, `CRITICAL_MISMATCH`, `RECONCILED`).
   - Reconciles per-innings `runs`, `wickets`, `legal_balls`, match outcome, and multi-round Super Over deliveries through `MatchEngine.java` without modifying `MatchEngine.java`.
   - Enforces denominator invariants overall and per format (`totalArchiveFiles == excludedRecords + duplicateRecords + unsupportedEventQuarantined + criticalMismatches + reconciledMatches`).
2. **Ingestion Hardening & Canonical Identity (`HistoricalIngestionService.java`, `MatchRepository.java`):**
   - Added `findFirstBySourceAndExternalMatchIdAndCanonicalArchiveTrue` and PostgreSQL `pg_advisory_xact_lock` on `(CRICSHEET_ARCHIVE, externalMatchId)` to prevent concurrent duplicate inserts.
   - Detects same-identity changed-payload-hash conflicts and skips them as `DUPLICATE` with explicit conflict logging rather than overwriting canonical data.
   - Persists `dataset_versions.coverage_json` (including `reconciledMatchIds`, `byFormat`, `duplicateConflicts`, and `jobStatus`) even when all records in a batch are rejected (`FAILED`).
3. **ML Dataset Eligibility Gate (`ml/src/crickbro_ml/db.py`):**
   - Updated `CANONICAL_SNAPSHOT_SQL` to require `EXISTS (... dv.coverage_json::jsonb -> 'reconciledMatchIds' ? m.id::text)` and added `is_ml_eligible_record()`.
4. **Tests (`CricsheetReconciliationTest.java`, `Phase16PostgresIntegrationTest.java`, `test_dataset_eligibility.py`):**
   - Verified innings-level reconciliation, 1-run/1-wicket/outcome `CRITICAL_MISMATCH`, `UNSUPPORTED_EVENT` quarantine, Super Over replay, concurrent duplicate/hash-conflict safety, `crickbro_ml_ro` PostgreSQL query execution, and SQLite/Python `RECONCILED` eligibility filtering.

## Deviations & Environment Notes

- **PostgreSQL Test Environment:** `Phase16PostgresIntegrationTest` executed against `io.zonky.test.db.postgres.embedded.EmbeddedPostgres` (PostgreSQL 14.15, Flyway `V1`–`V10`, `crickbro_ml_ro` role bootstrapped in-test). Docker/Testcontainers was unavailable, and live Supabase was not run.
- **Uncommitted Working Tree:** All Phase 16 code and test changes remain uncommitted in the working tree awaiting user review/commit.
- **Bulk Real-Archive Execution:** Phase 16 establishes and verifies the ingestion/reconciliation pipeline and data-quality gate; bulk ingestion of a full external Cricsheet archive into a live/local PostgreSQL instance remains an operational step prior to real-data Phase 17 ML training.

## Verification Results

- `cd backend; .\mvnw.cmd test "-Dtest=CricsheetReconciliationTest,Phase16PostgresIntegrationTest,MatchEngineTest"`: **18/18 passed** (`MatchEngineTest`: 9, `CricsheetReconciliationTest`: 6, `Phase16PostgresIntegrationTest`: 3).
- `cd ml; py -m pytest -v`: **14/14 passed** (including 3 tests in `test_dataset_eligibility.py`).
- `git diff -- backend/src/main/java/com/crickbro/domain/MatchEngine.java backend/src/main/resources/db/migration/`: **empty** (`MatchEngine.java` and `V1`–`V10` untouched; no `V11`).
