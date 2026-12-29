# CrickBro — `V11` / `V12` Governance Conflict Analysis & Ratification Package

**Date:** `2026-12-28`  
**Repository:** `ramkolipakula/CrickBro` | **Branch:** `main` | **HEAD:** `7349a304d4693e99bc584ef293ff5cec8b7f20c5`  
**Governance Status:** **`OPTION A — V11 + V12 APPROVED TOGETHER (2026-12-28)`** *(explicit owner decision recorded in [V11_V12_OWNER_APPROVAL_RECORD.md](V11_V12_OWNER_APPROVAL_RECORD.md); NO live migration, push, commit, or deployment authorization)*  
**Live Database Status:** **`NOT AUTHORIZED / NOT APPLIED`** to staging (`mmvsqckeoklyopzjsedi`) or production.

---

## 1. Exact Conflicting Authorization Statements

| Source Document | Location | Exact Quote (Verbatim) | Effect |
|---|---|---|---|
| `CrickBro_Full_App_Completion_and_Release_Plan (1).docx` | Section 5, P82 | `"V1–V10 are immutable. No V11 or V12 SQL is authorized by this plan alone. First finalize canonical match identity and review the migration design; then request explicit authorization before creating/applying any migration."` | Prohibits creating or applying `V11`/`V12` without explicit authorization after design review |
| `CrickBro_Full_App_Completion_and_Release_Plan (1).docx` | Section 11, P145 | `"- Do not create/apply V11 or V12 migrations until the design is finalized and I explicitly authorize that work."` | Explicit prohibition pending owner authorization |
| `CrickBro_Full_App_Completion_and_Release_Plan (1).docx` | Section 12, P150 | `"V11/V12 design and implementation are not authorized; V1–V10 remain immutable."` | Lists `V11`/`V12` authorization as an open release blocker |
| `execution_plan.md` | L98 | `"- Create migration files after the relevant design gate passes."` | Authorized local SQL creation inside the repo once M4/M5/M6 design gates passed |
| `execution_plan.md` | L739, L745 | `"# PART 4 — FINAL V11/V12 DESIGN AND IMPLEMENTATION"` / `"Do not begin V11 SQL until this gate passes."` | Gate-based progression to local `V11` SQL after M4 passed |
| `execution_plan.md` | L1009, L1155 | `"- V11 created only after design approval."` / `"- V12 created only after its own design review."` | Separates Tier 1 (`V11`) and Tier 2 (`V12`) into gated local creation milestones |
| `docs/evidence/v11-migration-design-proposal.md` | L3, L11 | `"Status: PROPOSAL ONLY (Revision 3, Phase 24-D Step 8) — NOT IMPLEMENTED."` / `"Recording these decisions does NOT authorize creating V11/V12 SQL, changing code/CI, or accessing live Supabase."` | Recorded human design Decisions 1–7 but explicitly withheld SQL creation authorization |
| `docs/evidence/m4-canonical-identity-decision.md` | L3, L120 | `"Status: PASS — READY FOR V11 TIER 1 IMPLEMENTATION"` / `"Verdict: APPROVED for local V11 implementation and disposable PG17 verification (live staging/production application remains owner-only after backup/PITR and live preflight)."` | Earlier autonomous milestone artifact declared local `V11` ready after M4 design review — **NOT** explicit owner approval under the `.docx` plan |
| `docs/release/DB_MIGRATION_AND_ROLLBACK_RUNBOOK.md` | L5, L131 | `"Live Status: NOT APPLIED to staging (mmvsqckeoklyopzjsedi) or production. Owner-only execution."` / `"Ratify keeping V11 and V12 (resolving the Full_App_Completion_and_Release_Plan (1).docx vs execution_plan.md authorization note)."` | Correctly flags the conflict as awaiting owner ratification |
| `docs/release/CRICKBRO_RELEASE_CANDIDATE.md` | L92 | `"Full_App_Completion_and_Release_Plan (1).docx forbade creating V11/V12 without explicit approval; execution_plan.md authorized local creation after M4. Neither applied live."` | Correctly preserves the conflict without assuming approval |

**Root Cause of Conflict:** Two planning specifications ran in sequence (`execution_plan.md` authorized gated local creation of `V11`/`V12` after M4 design review; `CrickBro_Full_App_Completion_and_Release_Plan (1).docx` explicitly required owner authorization **before creating or applying** `V11`/`V12`). Prior autonomous execution followed `execution_plan.md` and created `V11`/`V12` locally without obtaining separate written owner authorization under the `.docx` restriction.

---

## 2. Actual File & Environment Status of `V11` and `V12`

| Artifact / Environment | Status | Details |
|---|---|---|
| `V1`–`V10` SQL files | **Immutable / Unmodified** | Byte-identical to baseline `7349a304d4693e99bc584ef293ff5cec8b7f20c5` (all 10 SHA-256 hashes verified) |
| `backend/src/main/resources/db/migration/V11__tier1_identity_tiebreaker_provenance.sql` | **Local Untracked File Only** | `10,535` bytes, SHA-256 `bc4418dd...` (see `ARTIFACT_CHECKSUMS.txt`), Flyway `10.20.1` CRC32 `637418543` |
| `backend/src/main/resources/db/migration/V12__tier2_replacements_revised_balls_outcome_method.sql` | **Local Untracked File Only** | `7,797` bytes, SHA-256 `1756a2e4...` (see `ARTIFACT_CHECKSUMS.txt`), Flyway `10.20.1` CRC32 `-1138832539` |
| Git repository (`main` at `7349a304d469`) | **Not Committed / Not Pushed** | Neither `V11` nor `V12` is staged, committed, or pushed to GitHub |
| Embedded PostgreSQL `14.15` (Maven tests) | **Applied in Ephemeral Test DBs Only** | Destroyed after test JVM exits |
| Local Disposable PostgreSQL `17.12` SCRAM | **Applied in Ephemeral Test DBs Only** | Used by `verify_pg17_m7_m13.py`, `test_postgres_integration.py`, and `run_selenium_e2e_and_m13.py`; host `postgresql-x64-17` service untouched |
| Live Supabase Staging (`mmvsqckeoklyopzjsedi`) | **`NOT APPLIED` (Unverified)** | No live connection executed; migration history requires read-only preflight before any live step |
| Production | **`NOT APPLIED` (Unauthorized)** | No production access or execution |

---

## 3. Technical Review & Backward-Compatibility Verification

### 3.1 `V11` — Tier 1 Identity, Tie-Breaker & Provenance
- **Scope separation:** Strictly Tier 1 (`matches` identity/tie-breaker columns + `dataset_versions.coverage_json` `TEXT` comment). No Tier 2 columns/tables mixed in.
- **Fail-closed preflight (`V11:26–108`):** `DO $$` aborts **before any DDL** if any existing row has untrimmed/blank/leading-zero `cricsheet_match_id` or `external_match_id`, duplicate `(source, cricsheet_match_id)`, duplicate `(source, LOWER(TRIM(external_match_id)))`, or colliding computed `canonical_match_key` (e.g., `1082591` vs `1082591_v2`). Verified locally on PG `17.12` SCRAM drill (`verify_pg17_m7_m13.py`).
- **Additive columns & pre-`V11` JAR compatibility:**
  - `tie_breaker_method VARCHAR(24)` (nullable; `ELIMINATOR` / `BOWL_OUT` only)
  - `tie_breaker_winner VARCHAR(120)` (nullable; preserves legacy winner-only `TIE` per Decision 4)
  - `canonical_match_key VARCHAR(120) GENERATED ALWAYS AS (...) STORED` — PostgreSQL computes it automatically, so pre-`V11` `INSERT` statements remain 100% compatible, while out-of-band SQL cannot bypass collision protection.
- **Strict regex safety:** `^[1-9][0-9]{4,}_(?:v|rev)[1-9][0-9]*$` prevents the rejected `2024-match-a` vs `2024-match-b` false collision.
- **Lock safety:** `SET LOCAL lock_timeout = '5s'; SET LOCAL statement_timeout = '60s';` + `ADD CONSTRAINT ... NOT VALID` followed by `VALIDATE CONSTRAINT`.
- **Indexes:** 3 source-scoped partial unique indexes (`WHERE canonical_archive = TRUE`). Note: for very large live tables, `CREATE UNIQUE INDEX CONCURRENTLY` outside a transaction is noted in `DB_MIGRATION_AND_ROLLBACK_RUNBOOK.md`.
- **`coverage_json`:** Remains `TEXT` (per Decision 1); no JSONB/GIN/shadow column. Immutability is application-enforced (explicitly documented in SQL comment).
- **Idempotency note:** `ALTER TABLE ... ADD COLUMN IF NOT EXISTS` and `CREATE UNIQUE INDEX IF NOT EXISTS` are idempotent; `ADD CONSTRAINT` statements are NOT `IF NOT EXISTS` (standard Flyway one-shot migration semantics — Flyway tracks execution in `flyway_schema_history`).

### 3.2 `V12` — Tier 2 Replacements, Revised Balls, Outcome Method & `non_boundary`
- **Scope separation:** Strictly separate from `V11`. Header explicitly declares `V11` must precede `V12`.
- **`match_replacements` (`V12:24–118`):**
  - Composite FK `fk_match_replacements_innings` matches `innings (match_id, innings_number, is_super_over, super_over_round)` `ON DELETE CASCADE`.
  - Nullable `player_in_id` / `player_out_id` (`REFERENCES players(id) ON DELETE SET NULL`).
  - Unique `(match_id, innings_number, is_super_over, super_over_round, event_sequence, replacement_index)` enforces deterministic idempotency.
  - Visibility-first `V9` RLS enabled **and** `FORCE ROW LEVEL SECURITY` (`p_match_replacements_read`, `p_match_replacements_write`).
  - Explicit `REVOKE ALL` from `PUBLIC`, `anon`, `authenticated`; least-privilege `GRANT SELECT, INSERT, UPDATE, DELETE` to `crickbro_app` and `GRANT SELECT` to `crickbro_ml_ro`.
- **`innings.revised_max_legal_balls` (`V12:125–138`):** Nullable `INTEGER`, `BETWEEN 1 AND 600`, `NOT is_super_over`. Never float cricket notation (`9.2 → 56`). Matches `HistoricalIngestionService` exactly (only persisted when genuinely differing from `info.overs * balls_per_over`).
- **`matches.outcome_method` (`V12:144–154`):** Nullable `VARCHAR(24)`, strict allowlist `('D/L', 'Awarded')` per Decision 5 (never `'DLS'`). Matches `HistoricalIngestionService` allowlist check verbatim.
- **`ball_events.non_boundary` (`V12:159–160`):** `BOOLEAN NOT NULL DEFAULT FALSE` (PostgreSQL 11+ metadata-only default — zero table rewrite). Matches `HistoricalIngestionService` boolean persistence verbatim.
- **ML isolation:** Schema representation does **NOT** promote any Tier 2 match into ML training. `ml/src/crickbro_ml/db.py` explicitly excludes `outcome_method IS NOT NULL`, `revised_max_legal_balls IS NOT NULL`, `non_boundary = TRUE`, and any match present in `match_replacements`.

### 3.3 Alignment with Implemented Tier 2 Write Paths
- Zero mismatch detected between `V11`/`V12` DDL constraints and `CricsheetParser.java` / `ReplayService.java` / `HistoricalIngestionService.java` / `ml/src/crickbro_ml/db.py` (proven end-to-end by `Tier2HistoricalIngestionIntegrationTest` `7/7` and `test_postgres_integration.py` on PG `17.12`).

---

## 4. Risks & Rollback Considerations

- **No automatic Flyway Community undo:** Reverting `V11`/`V12` after commit requires restoring from pre-migration `pg_dump -Fc` or Supabase PITR. Preferred rollback for app-only defects is reverting the application JAR while retaining additive `V11`/`V12` schema intact.
- **Locking on large tables:** `V11` validates constraints and creates partial unique indexes synchronously inside the migration transaction (`lock_timeout = '5s'`). On small/medium tables this completes in milliseconds; if staging `matches` row counts are large, inspect counts during read-only preflight first.
- **Post-Flyway bootstrap requirement:** `supabase_bootstrap_roles.sql` **must** be re-run after `V12` (or `V12` runs while `crickbro_ml_ro` already exists) so `crickbro_ml_ro` holds `SELECT` on `crickbro.match_replacements`.

---

## 5. Recommended Decision & Exact Owner Approval Required

- **Technical Recommendation:** **APPROVE & RATIFY `V11` and `V12` as implemented locally** (for commit to a review branch, CI execution on PG `16`/`17`, and later staging application **only after** live backup/PITR and read-only preflight succeed). Keep `V1`–`V10` immutable and keep `CRICKBRO_ML_ENABLED=false`.
- **Exact Owner Decision Required (Select One):**
  1. **Option A — Ratify & Keep Both `V11` and `V12`:** Authorize committing both SQL files (unchanged) to a review branch (`release/v1.0.0-rc1`) for remote CI, and separately authorize staging application once `BLK-002` preflight/backup checks pass.
  2. **Option B — Ratify `V11` Only, Defer `V12`:** Require removing `V12` and reverting Tier 2 ingestion write paths (`HistoricalIngestionService`, `ReplayService`, `CricsheetParser` Tier 2 persistence, `Tier2HistoricalIngestionIntegrationTest`, and `db.py` `match_replacements`/`outcome_method`/`revised_max_legal_balls`/`non_boundary` SQL filters) before commit.
  3. **Option C — Reject Both `V11` and `V12`:** Revert all `V11`/`V12` SQL and dependent Java/Python code changes back to `7349a304d469` semantics (note: leaves suffix-alias canonical identity protection absent at the DB layer and leaves Tier 2 historical persistence absent).

### Consequences Summary
| Option | Impact on `V1`–`V10` | Impact on Codebase | Impact on Staging / ML |
|---|---|---|---|
| **A (Recommended)** | Untouched | Zero rework; matches all verified tests | Staging still requires `BLK-002` + `BLK-003`; ML stays OFF (`89.7282% < 99.5%`) |
| **B** | Untouched | Requires removing `V12` + reverting Tier 2 Java/ML changes + full re-verification | Tier 1 identity only; loses replacement/`non_boundary`/`revised_max_legal_balls`/`outcome_method` persistence |
| **C** | Untouched | Major revert of Milestone 5–6 + Tier 2 implementation + full re-verification | Blocks database-level canonical ID enforcement and Tier 2 ingestion |

**Owner Decision Recorded (`2026-12-28`):** **`OPTION A — V11 + V12 APPROVED TOGETHER`** (coordinated package approval ONLY; see [V11_V12_OWNER_APPROVAL_RECORD.md](V11_V12_OWNER_APPROVAL_RECORD.md)). **NO** live/staging/production migration authorization, **NO** Git commit/push/branch/PR authorization, **NO** deployment authorization, **NO** ML/sim enablement, and **NO** fabricated signature or GitHub approval record.

### Stage Separation
- Owner decision received: **`YES (2026-12-28)`**
- Governance record updated: **`YES (2026-12-28)`**
- Migration technical validation: **`PASS`** ([V11_V12_COMBINED_MIGRATION_VALIDATION.md](V11_V12_COMBINED_MIGRATION_VALIDATION.md))
- Local disposable-DB validation (real Flyway `10.20.1` + PG `17.12`): **`PASS (14/14)`** + PG `17.12` SCRAM drill **`9/9`** ([V11_V12_DISPOSABLE_POSTGRES_VALIDATION.md](../evidence/V11_V12_DISPOSABLE_POSTGRES_VALIDATION.md))
- Live migration execution: **`NOT AUTHORIZED / NOT EXECUTED`**
