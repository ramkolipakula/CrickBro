# CrickBro — `V11` / `V12` Independent Technical & Governance Review

**Date:** `2026-12-28`  
**Repository:** `ramkolipakula/CrickBro` | **Branch:** `main` | **HEAD:** `7349a304d4693e99bc584ef293ff5cec8b7f20c5`  
**Review Scope:** Independent technical audit of `V11__tier1_identity_tiebreaker_provenance.sql` (`10,535` B, SHA-256 `bc4418dd...`, Flyway CRC32 `637418543`), `V12__tier2_replacements_revised_balls_outcome_method.sql` (`7,797` B, SHA-256 `1756a2e4...`, Flyway CRC32 `-1138832539`), `CricsheetParser.java`, `ReplayService.java`, `HistoricalIngestionService.java`, `CricsheetReconciliationAdapter.java`, `V11IdentityAndTieBreakerIntegrationTest.java`, `V12Tier2IntegrationTest.java`, `Tier2HistoricalIngestionIntegrationTest.java`, `V1`–`V10`, and `V11_V12_GOVERNANCE_AND_RATIFICATION.md`.  
**Governance Decision Status:** **`OPTION A — V11 + V12 APPROVED TOGETHER (2026-12-28)`** *(explicit owner selection recorded in [V11_V12_OWNER_APPROVAL_RECORD.md](V11_V12_OWNER_APPROVAL_RECORD.md); NO live migration, commit, push, or deployment authorized; neither migration applied to staging or production)*.

---

## 1. Exact Schema Changes

### `V11` (Tier 1 — Identity, Tie-Breaker & Provenance)
- **`matches.tie_breaker_method` (`VARCHAR(24)`, nullable):** `CHECK` restricted to `NULL`, `'ELIMINATOR'`, or `'BOWL_OUT'`.
- **`matches.tie_breaker_winner` (`VARCHAR(120)`, nullable):** `CHECK` trimmed non-blank; must equal `LOWER(TRIM(team_a))` or `LOWER(TRIM(team_b))`; requires `outcome_type = 'TIE'`. Preserves legacy winner-only `TIE` records (`method IS NULL AND winner IS NOT NULL`).
- **`matches.canonical_match_key` (`VARCHAR(120) GENERATED ALWAYS AS (...) STORED`):** Computed unconditionally by PostgreSQL from `source`, `canonical_archive`, `cricsheet_match_id`, and `external_match_id`:
  - `CRICSHEET_ARCHIVE` + `cricsheet_match_id` → `LOWER(TRIM(cricsheet_match_id))`
  - `CRICSHEET_ARCHIVE` + `external_match_id ~ '^[1-9][0-9]{4,}_(?:v|rev)[1-9][0-9]*$'` → strips `_(?:v|rev)[1-9][0-9]*$`
  - Other canonical rows with non-blank `external_match_id` → `LOWER(TRIM(external_match_id))`
  - Else `NULL`
- **Format `CHECK` constraints (`NOT VALID` then `VALIDATE CONSTRAINT`):** rejects untrimmed/blank `cricsheet_match_id`/`external_match_id`, rejects leading-zero numeric `cricsheet_match_id` and `CRICSHEET_ARCHIVE` `external_match_id`.
- **3 source-scoped partial unique indexes (`WHERE canonical_archive = TRUE`):** `uq_matches_source_cricsheet_id`, `uq_matches_source_external_id_lower`, `uq_matches_source_canonical_key`.
- **`dataset_versions.coverage_json`:** Unchanged (`TEXT`). Comment documents application-enforced immutability only (no DB trigger in `V11`, no JSONB/GIN/shadow column).
- **Preflight abort block (`V11:26-108`):** Fail-closed `DO $$` aborts transaction before any DDL if invalid/blank/leading-zero IDs or duplicate/colliding canonical keys already exist.

### `V12` (Tier 2 — Replacements, Revised Balls, Outcome Method, `non_boundary`)
- **New table `match_replacements`:** `id UUID PK`, `match_id FK -> matches(id) ON DELETE CASCADE`, composite FK `(match_id, innings_number, is_super_over, super_over_round) -> innings(...) ON DELETE CASCADE`, `event_sequence >= 1`, `replacement_index >= 0`, `scope IN ('MATCH','ROLE')`, lowercase trimmed `reason`, `role_name` required iff `scope='ROLE'`, `player_in_name` non-blank, nullable `player_in_id`/`player_out_id -> players(id) ON DELETE SET NULL`, unique `(match_id, innings_number, is_super_over, super_over_round, event_sequence, replacement_index)`, 2 lookup indexes (`idx_match_replacements_lookup`, `idx_match_replacements_reason`).
- **Security on `match_replacements`:** `ENABLE` + `FORCE ROW LEVEL SECURITY` with visibility-first `V9` policies (`p_match_replacements_read`, `p_match_replacements_write`); `REVOKE ALL` from `PUBLIC`, `anon`, `authenticated`; `GRANT SELECT, INSERT, UPDATE, DELETE` to `crickbro_app`; `GRANT SELECT` to `crickbro_ml_ro`.
- **`innings.revised_max_legal_balls` (`INTEGER`, nullable):** `CHECK (revised_max_legal_balls IS NULL OR (NOT is_super_over AND revised_max_legal_balls BETWEEN 1 AND 600))`. Never float cricket notation (`9.2 → 56`).
- **`matches.outcome_method` (`VARCHAR(24)`, nullable):** Strict allowlist `('D/L', 'Awarded')` (case-sensitive, trimmed; never `'DLS'` or `'VJD'`).
- **`ball_events.non_boundary` (`BOOLEAN NOT NULL DEFAULT FALSE`):** Metadata-only default in PG 11+ (zero table rewrite).

---

## 2. Data Contract Changes
- **Identity aliases & normalization:** Eliminated the unsafe `^([0-9]{4,})[_\-. ].+$` prefix collision bug (`2024-match-a` vs `2024-match-b`); `LOWER(TRIM(...))` is now synchronized across DB indexes, `MatchRepository`, `CricsheetParser.normalizeMatchIdentity()`, and `HistoricalIngestionService` advisory locks. Verified by `V11IdentityAndTieBreakerIntegrationTest`.
- **Revised overs & legal-ball semantics:** `CricsheetParser.parseTargetOversToLegalBalls()` parses JSON numeric and string values strictly via integer/decimal rules (`9.2→56`, `9.5→59`, `10.0→60`, `9.6` rejected). `HistoricalIngestionService` persists `innings.revised_max_legal_balls` **only when genuinely differing from `info.overs * balls_per_over`** (`6,847 / 7,437` chases stay `NULL`).
- **Replacement players:** Both `MATCH` (`651`) and `ROLE` (`410`) scopes persist deterministically across regulation and Super Over (`1473469.json`), with `ReplayService` registering players so FKs resolve when matched.
- **Outcome method:** Only evidence-backed `'D/L'` (`376`) and `'Awarded'` (`3`) accepted.
- **`non_boundary`:** `279` authentic boolean occurrences persisted without altering official `MatchEngine` scoring or `WinProbabilityService`.
- **ML isolation:** `ml/src/crickbro_ml/db.py` explicitly excludes `outcome_method IS NOT NULL`, `revised_max_legal_balls IS NOT NULL`, `non_boundary = TRUE`, and any match in `match_replacements` even if poisoned into `reconciledMatchIds`.

---

## 3. Dependencies Between `V11` and `V12`
- **`V12` depends strictly on `V11`** (migration ordering `V1..V10 → V11 → V12`, Flyway contiguous check enforced in `ci.yml`).
- **`V12` depends on `V1`–`V9`:** `innings` composite unique key `(match_id, innings_number, is_super_over, super_over_round)`, `players(id)`, `matches(visibility, created_by_user_id)`, `current_app_user_id()`.
- **`V12` + Bootstrap ordering:** Post-Flyway `supabase_bootstrap_roles.sql` re-run is required if `crickbro_ml_ro` did not yet exist when `V12` ran, so `crickbro_ml_ro` holds `SELECT` on `match_replacements`.
- **Code coupling:** Current uncommitted Java (`HistoricalIngestionService`, `ReplayService`, `MatchEntity`, `InningsEntity`, `BallEventEntity`) and Python (`ml/src/crickbro_ml/db.py`) expect `V11` and `V12` columns/tables.

---

## 4. Compatibility, Ordering & Rollback Assessment
- **Existing-data compatibility (`V1`–`V10` → `V11`):** Pre-`V11` JAR `INSERT` statements remain compatible because `canonical_match_key` is `GENERATED ALWAYS AS (...) STORED` and `tie_breaker_*` are nullable. Any legacy row with untrimmed/blank/leading-zero IDs or alias collisions will abort `V11` cleanly *before* DDL mutation.
- **Backward compatibility (`V11` → `V12`):** All `V12` additions are additive (`CREATE TABLE IF NOT EXISTS`, nullable columns, metadata-only `DEFAULT FALSE`). Pre-`V12` queries continue working unchanged.
- **Existing archive compatibility:** `7,600` authentic Cricsheet files (`1,061` replacements, `279` `non_boundary`, `590` revised `target.overs`, `376` `'D/L'`, `3` `'Awarded'`) produce `0` parse/constraint failures; `Phase24` `89.7282%` gate remains unchanged (`REVIEW_REQUIRED`).
- **Migration ordering:** Pre-migration `pg_dump -Fc` + isolated restore verification → `supabase_preflight.ps1` → `invoke_supabase_bootstrap.ps1` (pre) → Flyway `V1..V10 → V11 → V12` (direct port `5432`) → `invoke_supabase_bootstrap.ps1` (post) → read-only verification SQL.
- **Rollback considerations:** Flyway Community has **no automatic undo**. Mid-transaction DDL failure rolls back cleanly inside PostgreSQL. After commit, preferred rollback for app-only bugs is reverting the application binary while keeping additive `V11`/`V12` schema intact. Removing `V11`/`V12` after live writes requires restoring pre-migration `pg_dump -Fc` or Supabase PITR.

---

## 5. Required Staging Validation (If Approved)
1. Live read-only collision & format audit SQL (duplicate `(source, cricsheet_match_id)`, `LOWER(TRIM(external_match_id))`, computed `canonical_match_key`, blank/leading-zero IDs).
2. `flyway_schema_history` check (`V1`–`V10` CRC32 match before applying `V11`/`V12`).
3. Lock-duration check (`matches` row count vs `lock_timeout = '5s'`).
4. Post-migration check: `relrowsecurity=true`, `relforcerowsecurity=true` on `match_replacements`, `0` grants to `PUBLIC`/`anon`/`authenticated`, `search_path=crickbro, public` on `crickbro_app`/`crickbro_ml_ro`, `coverage_json` type = `text`.

---

## 6. Risk Analysis & Explicit Owner Decision Table

| Option | Risks | Code & CI Impact | Recommendation Status |
|---|---|---|---|
| **Option A: Approve `V11` + `V12`** | Synchronous `VALIDATE CONSTRAINT` / index build locks on large live tables (`lock_timeout='5s'`); Flyway Community no-undo requires backup/PITR before live apply; `match_replacements` requires post-Flyway bootstrap grant check. | Zero code rework; matches all verified tests (`248` BE, `88` ML, `9` PG17, `18` preflight, `12` Flyway history check). | **Technically Recommended** *(pending owner decision — NOT approved here)* |
| **Option B: Approve `V11` only** | Leaves Tier 2 fields (`match_replacements`, `non_boundary`, `revised_max_legal_balls`, `outcome_method`) unpersisted; requires careful revert so `V11` identity & tie-breaker code stays intact. | Requires removing `V12`, reverting Tier 2 write paths, `Tier2HistoricalIngestionIntegrationTest`, `V12Tier2IntegrationTest`, Tier 2 SQL filters in `db.py`, updating `ci.yml` (`1..11`) and re-running full regression. | Viable conservative fallback if owner wants smaller DDL surface |
| **Option C: Reject both pending redesign** | Retains DB-layer suffix-alias exposure (`1082591` vs `1082591_v2` protected only by app advisory lock) and drops Tier 2 persistence; delays RC significantly. | Major revert across parser/ingestion/entity/ML/CI/tests + full re-verification. | Not recommended technically; preserves `.docx` literal restriction |

**Owner Decision Recorded (`2026-12-28`):** The project owner explicitly selected **Option A — Approve `V11` and `V12` together** as one coordinated migration package. **Limitations:** does NOT authorize live/staging/production migration execution, Git commit/push/branch/PR, deployment, credential rotation, or ML/tournament simulation enablement. Validated locally with real Flyway `10.20.1` + disposable PG `17.12` (`14/14 PASS`) in [V11_V12_DISPOSABLE_POSTGRES_VALIDATION.md](../evidence/V11_V12_DISPOSABLE_POSTGRES_VALIDATION.md).

**Technical justification for Option A:** Both migrations are strictly separated by tier, strictly additive, fail-closed before DDL, backed by real Flyway `10.20.1` + PG `17.12` SCRAM + Embedded PG `14.15` tests, keep `V1`–`V10` and `MatchEngine`/`WinProbabilityService` untouched, keep `coverage_json` as `TEXT`, and keep ML disabled (`89.7282% < 99.5%`).
