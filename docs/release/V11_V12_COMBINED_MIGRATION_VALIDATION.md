# CrickBro — `V11` + `V12` Combined Independent Migration Validation

**Date:** `2026-12-28`  
**Owner Approval Status:** **`OPTION A — APPROVED TOGETHER (2026-12-28)`** ([V11_V12_OWNER_APPROVAL_RECORD.md](V11_V12_OWNER_APPROVAL_RECORD.md))  
**Live Execution Status:** **`NOT AUTHORIZED / NOT EXECUTED`**  
**Target Package:**
- `V11__tier1_identity_tiebreaker_provenance.sql` (`10,535` B, SHA-256 `bc4418dd3f894f54d41ac1d488c809810e52134fe8ad84a9edd5890c27023176`, Flyway `10.20.1` CRC32 `637418543`)
- `V12__tier2_replacements_revised_balls_outcome_method.sql` (`7,797` B, SHA-256 `1756a2e47e44ae35f44a602c71932f3ceffd95ef0c4c349d977807ad65a1f08d`, Flyway `10.20.1` CRC32 `-1138832539`)

---

## 1. Independent `V11` Validation Matrix (15 / 15 Criteria)

| # | Criterion | Status | Exact SQL / Code Verification |
|---:|---|---|---|
| 1 | Canonical match identity | **PASS** | `canonical_match_key VARCHAR(120) GENERATED ALWAYS AS (...) STORED` (`V11:119-132`); computed inside PostgreSQL so out-of-band SQL cannot bypass it |
| 2 | Normalization rules | **PASS** | Trimmed non-blank `cricsheet_match_id` & `external_match_id`; leading zeros (`^0[0-9]+$`) rejected for `cricsheet_match_id` & `CRICSHEET_ARCHIVE` `external_match_id`; `LOWER(TRIM(...))` synchronized with `MatchRepository.java:81-91` and `CricsheetParser` |
| 3 | Alias behavior | **PASS** | Strict regex `^[1-9][0-9]{4,}_(?:v|rev)[1-9][0-9]*$` strips only numeric revision suffixes (`1082591_v2` → `1082591`), preventing false prefix collisions (`2024-match-a` vs `2024-match-b`) |
| 4 | Tie-breaker representation | **PASS** | `tie_breaker_method IN ('ELIMINATOR','BOWL_OUT')`, `tie_breaker_winner` trimmed non-blank in `(team_a, team_b)`, requires `outcome_type='TIE'`, preserves legacy winner-only `TIE` (`method IS NULL AND winner IS NOT NULL`) & ordinary `TIE` (both `NULL`) |
| 5 | Provenance requirements | **PASS** | `dataset_versions.coverage_json` remains `TEXT` (no JSONB/GIN/shadow column); SQL `COMMENT` (`V11:227-228`) documents application-enforced immutability only |
| 6 | Existing record compatibility | **PASS** | Verified via `B1→B3→B5`: legacy rows upgraded intact; pre-`V11` `INSERT` omitting `canonical_match_key`/`tie_breaker_*` succeeds cleanly |
| 7 | Unique constraints | **PASS** | 3 source-scoped partial unique indexes (`WHERE canonical_archive = TRUE`): `uq_matches_source_cricsheet_id`, `uq_matches_source_external_id_lower`, `uq_matches_source_canonical_key` (`V11:214-224`); `MANUAL` row sharing `1082591` coexists cleanly |
| 8 | Indexes | **PASS** | Verified all 3 `V11` partial unique indexes exist in `pg_indexes` (`A6`) |
| 9 | Foreign-key relationships | **PASS** | No new FKs; preserves all `V1`–`V10` FKs referencing `matches(id)` |
| 10 | Nullability | **PASS** | `tie_breaker_method`, `tie_breaker_winner`, and generated `canonical_match_key` (for non-canonical or blank rows) are nullable |
| 11 | Idempotency | **PASS (Flyway)** | `ADD COLUMN IF NOT EXISTS` & `CREATE UNIQUE INDEX IF NOT EXISTS` are idempotent; `ADD CONSTRAINT` (`V11:137-198`) is standard one-shot Flyway DDL (re-running Flyway executes `0` migrations; raw re-execution outside Flyway would fail on duplicate constraint name, as expected) |
| 12 | Transaction safety | **PASS** | Executed inside Flyway's transaction; `C1` proved `V11 PREFLIGHT ABORT` rolls back cleanly with `0` `flyway_schema_history` rows and `0` partial columns |
| 13 | Locking implications | **PASS (noted)** | `SET LOCAL lock_timeout = '5s'; SET LOCAL statement_timeout = '60s';` (`V11:20-21`) + `NOT VALID`/`VALIDATE CONSTRAINT` (`V11:137-207`). **Honest caveat:** adding a `GENERATED ... STORED` column (`V11:119-132`) performs a table rewrite under `ACCESS EXCLUSIVE` lock, and `CREATE UNIQUE INDEX` inside Flyway acquires `SHARE` lock (blocks writes). Small/medium tables take milliseconds; large live tables require checking `matches` row count first (or `CONCURRENTLY` maintenance path documented in runbook) |
| 14 | Migration ordering | **PASS** | Strictly follows `V1`–`V10` and strictly precedes `V12` |
| 15 | Rollback feasibility | **PASS (with note)** | Flyway Community has no automatic undo. Pre-commit abort rolls back atomically (`C1`). Post-commit preferred rollback: revert app JAR while retaining additive `V11` schema, or restore pre-`V11` `pg_dump -Fc` (`D1`, `RTO=0.466s`) / Supabase PITR |

---

## 2. Independent `V12` Validation Matrix (14 / 14 Criteria)

| # | Criterion | Status | Exact SQL / Code Verification |
|---:|---|---|---|
| 1 | Revised-overs representation | **PASS** | `innings.revised_max_legal_balls INTEGER` (`V12:125-138`); never float cricket notation; persisted only when genuinely differing from `info.overs * balls_per_over` |
| 2 | Legal-ball semantics | **PASS** | `CricsheetParser.parseTargetOversToLegalBalls()` (`CricsheetParser.java:687-741`) uses `BigDecimal.toPlainString()` + `^([0-9]+)(?:\.([0-5]\|0+))?$` + exact integer `overs * 6L + balls` in `[1..600]`: **`9.2 → 56`**, **`9.5 → 59`**, **`10.0 → 60`**, **`9.6 → rejected`**, `0`/`601`/Super Over rejected (`B5`, `B6`, `CricsheetParserTest` `9/9`, `Tier2HistoricalIngestionIntegrationTest` `7/7`) |
| 3 | Replacement-player representation | **PASS** | `match_replacements` (`V12:24-54`) stores `scope IN ('MATCH','ROLE')`, lowercase trimmed `reason`, `role_name` iff `scope='ROLE'`, `player_in_name` non-blank, nullable `player_in_id`/`player_out_id` (`ON DELETE SET NULL`), composite FK to `innings(match_id, innings_number, is_super_over, super_over_round)` (`V6:64`), unique `(match_id, innings_number, is_super_over, super_over_round, event_sequence, replacement_index)` |
| 4 | Outcome-method allowlist | **PASS** | `CHECK (outcome_method IS NULL OR (outcome_method = TRIM(outcome_method) AND outcome_method IN ('D/L','Awarded')))` (`V12:147-154`); `'DLS'` and `'VJD'` rejected (`B6`, `SQLSTATE=23514`) |
| 5 | Non-boundary information | **PASS** | `ball_events.non_boundary BOOLEAN NOT NULL DEFAULT FALSE` (`V12:159-160`); metadata-only default (zero table rewrite on PG 11+); zero impact on `MatchEngine` scoring |
| 6 | Historical ingestion compatibility | **PASS** | `Tier2HistoricalIngestionIntegrationTest` `7/7 PASS` (authentic Cricsheet ZIP fixtures, Super Over replacement, malformed rollback, 4-thread concurrency, revised-balls rule) |
| 7 | Existing data compatibility | **PASS** | Existing `ball_events` rows automatically read `non_boundary = FALSE`; existing `matches`/`innings` read `NULL` for `outcome_method`/`revised_max_legal_balls` (`B5`) |
| 8 | Constraints & indexes | **PASS** | Composite FK, unique event+index, 2 lookup indexes (`idx_match_replacements_lookup`, `idx_match_replacements_reason`), forced `V9` visibility-first RLS, explicit revokes/grants (`A6`, `B6`) |
| 9 | Nullability & defaults | **PASS** | `revised_max_legal_balls`, `outcome_method`, `role_name` (when `MATCH`), `team_name`, `player_out_name`, `player_in_id`, `player_out_id` nullable; `non_boundary NOT NULL DEFAULT FALSE`; zero fabricated values |
| 10 | Provenance | **PASS** | Replacement rows retain `event_sequence`, `replacement_index`, raw `reason`, and source player names; schema presence NEVER auto-promotes Tier 2 matches into ML (`ml/src/crickbro_ml/db.py` has 20 explicit Tier 2 exclusion references) |
| 11 | Idempotency | **PASS (Flyway)** | `CREATE TABLE IF NOT EXISTS`, `CREATE INDEX IF NOT EXISTS`, `DROP/CREATE POLICY`, `ADD COLUMN IF NOT EXISTS`; `ADD CONSTRAINT` (`V12:128,147`) is one-shot Flyway DDL |
| 12 | Transaction safety | **PASS** | Runs inside Flyway transaction with `SET LOCAL lock_timeout = '5s'; SET LOCAL statement_timeout = '60s';` |
| 13 | Locking implications | **PASS** | `CREATE TABLE`, nullable columns, and PG 11+ `DEFAULT FALSE` avoid table rewrites; `NOT VALID` + `VALIDATE CONSTRAINT` minimizes lock duration |
| 14 | Rollback feasibility | **PASS (with note)** | Flyway Community has no automatic undo. Preferred rollback for app-only bugs: revert binary while retaining additive `V12` schema; full schema revert uses pre-migration `pg_dump -Fc` or Supabase PITR |

---

## 3. Full Application Compatibility Matrix

| Component | Compatibility Status | Direct Verification |
|---|---|---|
| **Flutter frontend (`frontend/lib/**`)** | **COMPATIBLE** | `0` direct references to `V11`/`V12` DB/internal field names (`canonical_match_key`, `tie_breaker_*`, `revised_max_legal_balls`, `outcome_method`, `non_boundary`, `match_replacements`); existing API DTOs unchanged; `116/116` tests PASS in `rc-phase2` |
| **Spring Boot backend (`MatchEntity`, `InningsEntity`, `BallEventEntity`, `MatchRepository`)** | **COMPATIBLE** | `canonical_match_key` mapped `insertable = false, updatable = false`; `tie_breaker_*`, `outcome_method`, `revised_max_legal_balls` nullable; `non_boundary` defaults `false`; `InningsEntity`/`BallEventEntity` preserve `@SQLRestriction("is_super_over = false")`; `40/40` targeted tests PASS (`248/248` full suite in `rc-phase2`) |
| **Older pre-`V11`/`V12` clients & SQL writers** | **COMPATIBLE** | Verified in `B5`: `INSERT` omitting `V11`/`V12` columns succeeds and auto-generates `canonical_match_key` + `non_boundary = FALSE` |
| **`HistoricalIngestionService`, `CricsheetParser`, `CricsheetReconciliationAdapter`** | **COMPATIBLE** | `CricsheetParserTest` `9/9`, `CricsheetReconciliationTest` `12/12`, `Phase24CricsheetIntegrationTest` `6/6`, `Tier2HistoricalIngestionIntegrationTest` `7/7` PASS |
| **Python ML (`ml/src/crickbro_ml/db.py`)** | **COMPATIBLE** | Explicitly excludes `outcome_method IS NOT NULL`, `revised_max_legal_balls IS NOT NULL`, `non_boundary = TRUE`, and any match in `match_replacements` (`20` references); `ml/tests` **`88/88 PASS`** (`CRICKBRO_REQUIRE_PG_TESTS=true`, PG `17.12`); `CRICKBRO_ML_ENABLED=false` across all 8 configs |
| **Protected deterministic engine (`MatchEngine.java`, `WinProbabilityService.java`)** | **BYTE-IDENTICAL** | `0` edits (`2268fa13...`, `bf5bb369...`) |
| **Baseline migrations (`V1`–`V10`)** | **BYTE-IDENTICAL** | All 10 SHA-256 hashes unchanged |
| **Tournament simulation** | **DISABLED** | `CRICKBRO_TOURNAMENT_SIM_ENABLED=false` across all 8 configs |

---

## 4. Defect Check Summary
- **Duplicate canonical identities:** Blocked by preflight `DO $$` (`V11:58-106`) + 3 partial unique indexes (`C1`, `B6`).
- **Identity collisions / unsafe normalization:** Eliminated (strict numeric suffix regex only).
- **Destructive updates:** Zero (`V11` and `V12` are strictly additive).
- **Unbounded table locks:** Guarded by `SET LOCAL lock_timeout = '5s'; SET LOCAL statement_timeout = '60s';`.
- **Missing indexes:** Zero (`5/5` verified in `A6`).
- **Table rewrite caveat:** `V11` `canonical_match_key ... STORED` rewrites `matches` once during migration — explicitly flagged for live staging `matches` row-count inspection before execution.
