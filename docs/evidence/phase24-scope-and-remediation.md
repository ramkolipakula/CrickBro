# Phase 24-B — Dataset Scope Decisions, Unified Eligibility Contract & Remediation (Round 2)

**Phase:** 24 (`Stage 5.2`) — Sub-phase `24-B` (Remediation Round 2, No Live Ingestion)  
**Date:** 2026-12-25  
**Preservation Invariants:** `MatchEngine.java` untouched (`0` diff), Flyway `V1`–`V10` untouched (`0` diff), no `V11` migration, `crickbro.ml.enabled=false`, tournament simulation disabled, authentic Cricsheet archives **NOT** yet downloaded or validated, live Supabase **NOT** accessed, both uncommitted Phase 16 CI remediation files preserved.

---

## 1. Locked Dataset Scope & Handling Decisions

| Category | Criteria (Cricsheet `info` / `innings`) | Bucket | Persisted in `matches`? | `reconciledMatchIds`? | `mlEligibleMatchIds`? |
|---|---|---|---|---|---|
| **Curated IPL** | `gender == "male"`, `match_type == "T20"`, IPL event name, `team_type` absent or `"club"`, valid date, 6-ball, decisive `WIN` | `IPL` | Yes (`RECONCILED`) | Yes | **Yes** |
| **Curated T20I** | `gender == "male"`, `match_type == "IT20"` (or `T20` + `team_type == "international"`), valid date, 6-ball, decisive `WIN` | `T20I` | Yes (`RECONCILED`) | Yes | **Yes** |
| **Curated ODI** | `gender == "male"`, `match_type == "ODI"`, `team_type == "international"`, valid date, 6-ball, decisive `WIN` | `ODI` | Yes (`RECONCILED`) | Yes | **Yes** |
| **Curated `TIE` (`eliminator` / `bowl_out`)** | Curated bucket + valid `TIE` (verified tiebreaker winner in participating teams and matching Super Over winner if replayed) | Original bucket | Yes (`RECONCILED`, `outcome_type=TIE`, `winner_team=NULL`, summary text) | Yes | **No** (excluded from decisive-win ML) |
| **Other domestic / franchise T20** | `gender == "male"`, `match_type == "T20"`, `team_type == "club"`, non-IPL event | `T20_DOMESTIC` | Yes (`EXCLUDED`) | No | **No** |
| **ODM / List A** | `match_type == "ODM"` | `ODM` | Yes (`EXCLUDED`) | No | **No** |
| **Women's cricket** | `gender == "female"` | `WOMENS` | Yes (`EXCLUDED`) | No | **No** |
| **Test / Multi-day** | `match_type IN ("TEST", "MDM")` | `TEST` / `MDM` | Yes (`EXCLUDED`) | No | **No** |
| **Missing / unverified `gender` or `team_type`** | Missing/non-male `gender` or missing `team_type` on non-IPL T20 / ODI | `UNKNOWN` | Yes (`EXCLUDED`) | No | **No** |
| **`NO_RESULT` (validated) & zero-delivery (valid/absent date)** | Raw-vs-replay verified `NO_RESULT` or `events.isEmpty()` without `invalidDateFlagged` | Original bucket | Yes (`EXCLUDED`) | No | **No** |
| **Valid `absent_hurt` all-out** | `teamWickets + absentHurtCount >= 10` AND raw R/W/B/outcome/winner/margin verified (`MatchEngine` stays `IN_PROGRESS`) | Original bucket | Yes (`EXCLUDED`, never falsely `RECONCILED`) | No | **No** |
| **`deliveries[].replacements` / `runs.non_boundary`** | Replay & raw totals verified first, then unmodeled schema flag detected | Original bucket | Yes (`EXCLUDED`, reasons surfaced) | No | **No** |
| **Missing date with deliveries / invalid `info.dates`** | `invalidDateFlagged` OR (`matchDate == null && !events.isEmpty()`) | Original bucket | **No** (`UNSUPPORTED_EVENT`; no fabricated 1970 timestamps) | No | **No** |
| **Completed or incomplete D/L, revised `target.overs`, shortened 1st-innings revised target** | `outcome.method != null`, `target.overs != info.overs`, or early-ended inn1 with `target.runs != inn1+1` | Original bucket | **No** (`UNSUPPORTED_EVENT`) | No | **No** |
| **`info.missing` incomplete metadata** | Non-empty `info.missing` | Original bucket | **No** (`UNSUPPORTED_EVENT`, sorted field keys listed) | No | **No** |
| **Non-six-ball overs / innings-level `penalty_runs` / missing Super Over summary key / non-all-out incomplete `absent_hurt`** | `balls_per_over != 6`, `penalty_runs > 0`, missing `rawSuperOverSummaries` entry, etc. | Original bucket | **No** (`UNSUPPORTED_EVENT`) | No | **No** |
| **Malformed JSON / ambiguous or >120-char canonical identity** | `IllegalArgumentException` / `UnsupportedCricketRuleException` | Peeked bucket | **No** (`UNSUPPORTED_EVENT`, never `EXCLUDED`) | No | **No** |
| **Score/outcome/winner/margin/tiebreaker/corrupt-`NO_RESULT` mismatch or DB persistence failure** | Discrepancy, `InvalidMatchStateException`, `DataAccessException`, `SQLException`, unexpected error | Peeked bucket | **No** (`CRITICAL_MISMATCH`, never `EXCLUDED`) | No | **No** |

*(Shared cross-language bucket matrix verified by [bucket_classification_cases.json](../../ml/tests/fixtures/bucket_classification_cases.json) in both Java and Python tests.)*

---

## 2. Unified Count & ML Eligibility Contract

| Field / Layer | Exact Definition |
|---|---|
| `totalArchiveFiles` | Total files inspected (`= excludedRecords + duplicateRecords + unsupportedEventQuarantined + criticalMismatches + reconciledMatches`). |
| `persistedMatchesCount` (`importedCount` / `dataset_versions.matches_count`) | Rows persisted into `matches` by this batch (`= reconciledMatches + preservedExcludedMatches`). Retained for V6 schema backward compatibility. |
| `reconciledMatches` / `reconciledMatchIds` | Positively reconciled curated matches (`WIN` and validated `TIE`, valid date, 6-ball, no D/L / `info.missing` / `replacements` / `non_boundary`). |
| `preservedExcludedMatches` / `preservedExcludedMatchIds` (+ `preservedExclusionReasons`) | Valid records preserved in `matches` with `RecordStatus.EXCLUDED`; excluded from `reconciledMatchIds` and ML. |
| `unsupportedEventQuarantined` | Unpersisted records quarantined for unsupported cricket rules, unrepresentable schema gaps, missing/invalid dates with deliveries, `info.missing`, or malformed JSON/identity errors. |
| `criticalMismatches` | Unpersisted records failing R/W/B/outcome/winner/margin/tiebreaker/corrupt-`NO_RESULT` checks or DB integrity/persistence exceptions. |
| `mlEligibleMatches` / `mlEligibleMatchIds` | Exact decisive-win ML training population: `RECONCILED` + `match_date IS NOT NULL` + `outcome_type = 'WIN'` + valid `winner_team IN (team_a, team_b)` + format-compatible curated bucket (`IPL`/`T20I`↔`T20`, `ODI`↔`ODI`). |
| `db.py` (`CANONICAL_SNAPSHOT_SQL`, `CANONICAL_BOWLING_OVER_SQL`, `fetch_canonical_dataset_snapshot`) | Uses one atomic `REPEATABLE READ, READ ONLY` snapshot connection, strict role check (default expected role `crickbro_ml_ro`, overridable via `CRICKBRO_ML_EXPECTED_ROLE`; always rejects `rolsuper`, `rolbypassrls`, `rolcreatedb`, `rolcreaterole`, and table write privileges), per-row bucket scoping (no cumulative cross-row bleed; conflicts dropped fail-closed), format/bucket compatibility checks, and `dataset_snapshot_hash` over the exact returned `match_id`s. |
| `features.py` / `train_win_prob.py` | Rejects incompatible explicit `competition_bucket` (`INCOMPATIBLE_FORMAT_BUCKET`), excludes `TIE`/`DRAW`/`NO_RESULT`/`IN_PROGRESS`/`ABANDONED`, computes `DatasetOutcomeSummary.dataset_snapshot_hash` over exact included IDs, and records `format_dataset_snapshot_hash` + `snapshot_hash_mismatch_detected` in `evaluation_report.json`. |
| `HistoricalDatasetService` (`/api/historical/datasets`) | Exposes `matchesCount` (persisted total) alongside explicit `reconciledMatches`, `preservedExcludedMatches`, `unsupportedEventQuarantined`, `criticalMismatches`, and `mlEligibleMatches` fields parsed from `coverage_json`. |

---

## 3. Canonical Match Identity, Hashing & Conflict Rules

- `CricsheetParser.normalizeMatchIdentity` strips directory prefixes and trailing `.json`, **throws** on blank/null or `> 120`-character stems (no invented `"cricsheet-<sha>"` fallback, no unsafe truncation), populates `cricsheetMatchId` for pure numeric stems, and exposes `numericPrefixCandidate` for renamed stems like `1082591_v2.json`.
- `HistoricalIngestionService` acquires sorted `pg_advisory_xact_lock(hashtextextended(?, 0))` across `CRICSHEET_ARCHIVE:<ext>`, `CRICSHEET_ID:<id>`, `CRICSHEET_ID:<numericPrefixCandidate>`, `CRICSHEET_MATCH_KEY:<date|format|sortedTeams|matchNumber>` (when `match_date` and `match_number` are present), and `SHA256:<canonicalSha>`.
- `dataset_versions.version_tag` uses a 32-hex-char (128-bit) manifest hash prefix; on `version_tag` collision, `manifest_sha256`, `matches_count`, and `ball_events_count` are verified, and mismatched collisions insert a disambiguated audit row rather than silently retaining stale `coverage_json`.
- Duplicate-only retries check exact 32-char tag → legacy 12-char tag → read-only lookup of the containing `CRICSHEET` `dataset_versions` row by persisted match IDs.
- **Explicit limitation:** Without a DB-level `UNIQUE` constraint (deferred `V11`), ingestion cannot be claimed globally duplicate-proof against out-of-band SQL writers or renamed unrelated stems lacking `match_number`.

---

## 4. Required Future Schema Changes (NOT Implemented — Requires Gated `V11` Approval)

1. `UNIQUE` / partial unique indexes on `matches(cricsheet_match_id)` and `matches(source, external_match_id)` (where `canonical_archive = TRUE`).
2. Per-innings revised-overs columns (e.g., `innings.target_overs` / `revised_overs`) to support completed D/L and rain-shortened matches accurately without feature distortion.
3. Structured `matches.tie_breaker_winner` and `matches.tie_breaker_method` (`ELIMINATOR` / `BOWL_OUT`) columns (currently `outcome_type = TIE`, `winner_team = NULL`, text only in `result_summary`).
4. Optional `ball_events.non_boundary` boolean and `replacements` table to model non-boundary 4s/6s and impact/concussion substitutions cleanly.
5. Nullable `ball_events.event_timestamp` (or separate match-time column) if dateless matches with deliveries must ever be persisted without fabricating timestamps.
6. `JSONB` column + GIN index for `dataset_versions.coverage_json` for real-volume `EXPLAIN ANALYZE` latency.

---

## 5. Remaining Deferred Limitations

- Authentic Cricsheet archives (`ipl_json.zip`, `t20s_json.zip`, `odis_json.zip`) have **not** been downloaded or validated; real-world reconciliation rate (`>= 99.5%`) remains unmeasured.
- `ball_events.batter_runs CHECK (BETWEEN 0 AND 6)` (`V1`) and `MatchEngine.java:430` reject rare 7+ batter-run overthrow deliveries (must quarantine as `UNSUPPORTED_EVENT` in Phase 24-C).
- Team/venue rename aliasing is deferred.
- `scripts/test_supabase_preflight_negative_local.ps1` Test B requires interactive local PostgreSQL password entry and was not re-executed in this run.
- `scripts/ingest_cricsheet_batches.*` and offline archive validation harness belong to Phase 24-C.
- `db.py` `read_only_connection` assumes default expected role name `crickbro_ml_ro` (configurable via `CRICKBRO_ML_EXPECTED_ROLE`); non-default role names still fail closed on `rolsuper`, `rolbypassrls`, `rolcreatedb`, `rolcreaterole`, write privileges on any relation in `current_schemas(false)` (excluding `pg_catalog`/`information_schema`), and recursive `pg_auth_members` role memberships.

---

## 6. Phase 24-B Final Defect Closure (2026-12-25)

- **Scope A (order-independent canonical identity):** Added `MatchRepository.findCanonicalByExternalIdPrefix` and `findCanonicalByNaturalMatchKeyWithoutNumber`. `HistoricalIngestionService` resolves leading numeric stem prefixes regardless of upload order (`1082591_v2.json` before `1082591.json` and concurrent races) while rejecting 10x numeric false collisions (`1082591` vs `10825910`), applies a secondary content natural key when `match_number` is absent (skipping collisions when both sides carry distinct pure numeric official Cricsheet IDs), and retries `disambigTag` inserts with `ON CONFLICT (version_tag) DO NOTHING`.
- **Scope B (Python ML snapshot consistency & real PostgreSQL integration):** `fetch_canonical_bowling_snapshot()`, `fetch_canonical_bowling_rows()`, and `fetch_canonical_ball_rows()` share the same atomic `REPEATABLE READ, READ ONLY` snapshot and `_filter_rows_by_snapshot_metadata()` exclusion of `incompatible_or_conflicting_bucket_ids`. Expanded `_VERIFY_READ_ONLY_ROLE_SQL` to check all relations in `current_schemas(false)` plus recursive `pg_auth_members`. Added `ml/tests/test_postgres_integration.py` verifying real `psycopg2` access as `crickbro_ml_ro` over `scram-sha-256` against disposable local **PostgreSQL 17.12** (Flyway `V1`–`V10` applied in `crickbro` schema). Note: PostgreSQL **16** / CI SCRAM compatibility remains untested here and must not be inferred from PostgreSQL 17.12 or EmbeddedPostgres 14.15.
- **Scope C (artifact provenance):** `train_win_prob.py` now persists `effective_metadata` identically in both `manifest.json` and `evaluation_report.json` (verified in `ml/tests/test_reproducibility_and_artifacts.py`).
- **Scope D (remaining correctness fixes):**
  - `validateAbsentHurtAllOutOutcome()` now requires BOTH regulation innings 1 and 2 to have genuinely concluded before preserving as `EXCLUDED`; early-stopped innings quarantine as `UNSUPPORTED_EVENT`.
  - `zeroDeliveries` with non-empty `superOverDeliveries` quarantines as `UNSUPPORTED_EVENT`.
  - `computeJobStatus(imported, failed, hashConflicts)` marks changed-payload duplicate conflicts as `FAILED` (0 imported) or `COMPLETED_WITH_ERRORS` (>0 imported), records `cricsheet-rej-*` rejection-audit rows with `duplicateConflicts`, and skips the clean duplicate-only retry branch.
  - Replaced `LIMIT 200` in `findContainingDatasetVersionForHashes()` with PostgreSQL `jsonb_exists_all` across all `CRICSHEET` `dataset_versions` rows; unlinked clean duplicate-only retries now fail explicitly (`FAILED`) instead of completing with `dataset_version_id = NULL`.
  - `CricsheetParser` validates every entry in `info.dates` (flagging `invalidDateFlagged` on any invalid entry) and rejects conflicting `outcome.eliminator` vs `outcome.bowl_out`.
  - Case-insensitive `winner_team` matching aligned in `db.py` (`LOWER(TRIM(...))`) and `features.py` (`_is_valid_winner`).
- **Unresolved/Deferred:** `L-NEW-2` (permissive `UNKNOWN` fallback for pre-Phase-24 rows lacking `reconciledMatchBuckets` in `build_point_in_time_dataset`), `V11` DB `UNIQUE` constraints on canonical IDs, structured tiebreaker columns, revised overs columns, `replacements`/`non_boundary` schema modeling, and PostgreSQL 16 CI verification.
