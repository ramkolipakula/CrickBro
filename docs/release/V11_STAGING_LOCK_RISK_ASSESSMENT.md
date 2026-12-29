# CrickBro — `V11` Staging Lock & Table-Rewrite Risk Assessment

**Date:** `2026-12-28`  
**Target Migration:** `backend/src/main/resources/db/migration/V11__tier1_identity_tiebreaker_provenance.sql` (`10,535` B, SHA-256 `bc4418dd3f894f54d41ac1d488c809810e52134fe8ad84a9edd5890c27023176`, Flyway `10.20.1` CRC32 `637418543`)  
**Target Environment:** Staging Supabase (`mmvsqckeoklyopzjsedi`, schema `crickbro`) — **`NOT CONNECTED / NOT EXECUTED`**  
**Risk Level:** **`LOW–MEDIUM (bounded by lock/statement timeouts, requires live row-count & blocking-query check before execution)`**

---

## 1. Statement-by-Statement PostgreSQL Lock & Rewrite Matrix

`V11` sets `SET LOCAL lock_timeout = '5s';` (`V11:20`) and `SET LOCAL statement_timeout = '60s';` (`V11:21`). All statements run inside a single Flyway PostgreSQL transaction:

| `V11` Lines | DDL Statement | Lock Mode Acquired | Table Rewrite? | Concurrent Traffic Impact |
|---|---|---|---|---|
| `26–108` | Preflight `DO $$` `SELECT COUNT(*)` scans on `matches` | `ACCESS SHARE` | No | Allows reads & writes; reads `matches` ~5 times (sequential scan if unindexed on `external_match_id`/`cricsheet_match_id`) |
| `113–115` | `ADD COLUMN tie_breaker_method`, `tie_breaker_winner` (nullable, no default) | `ACCESS EXCLUSIVE` | No (catalog-only) | Brief blocking until lock acquired & metadata updated |
| **`119–132`** | **`ADD COLUMN canonical_match_key ... GENERATED ALWAYS AS (...) STORED`** | **`ACCESS EXCLUSIVE`** | **YES — FULL TABLE REWRITE** | **Blocks ALL reads AND writes on `matches` for the entire rewrite duration** (regex & `LOWER(TRIM(...))` evaluated per row; doubles disk usage temporarily until commit/vacuum) |
| `137–198` | 8× `ADD CONSTRAINT ... CHECK (...) NOT VALID` | `ACCESS EXCLUSIVE` | No (catalog-only) | Brief metadata-only lock; existing rows NOT scanned yet |
| `200–207` | 8× `VALIDATE CONSTRAINT` | `SHARE UPDATE EXCLUSIVE` | No | Allows concurrent reads **and** writes; scans `matches` once per constraint |
| **`214–224`** | **3× `CREATE UNIQUE INDEX IF NOT EXISTS` (non-concurrent, inside tx)** | **`SHARE`** | No (index build) | **Allows concurrent reads; BLOCKS ALL concurrent writes (`INSERT`/`UPDATE`/`DELETE`)** until all 3 index builds complete |
| `227–228` | `COMMENT ON COLUMN dataset_versions.coverage_json` | `SHARE UPDATE EXCLUSIVE` (catalog) | No | Negligible |

**Audit Correction Found in Phase 4:** `docs/release/DB_MIGRATION_AND_ROLLBACK_RUNBOOK.md` line 15 previously stated `V11` took `ACCESS EXCLUSIVE` "during constraint validation and index creation" without mentioning the `canonical_match_key ... STORED` full table rewrite. Corrected in Phase 4 (`DB_MIGRATION_AND_ROLLBACK_RUNBOOK.md`).

---

## 2. Table Size & Row-Count Evidence

| Environment | `matches` Row Count | Evidence Status |
|---|---|---|
| Disposable local PG `17.12` (Phase 3 `B1–B4`) | `4` rows (`dump=124,872` B pre-`V11`) | Measured — completes in `< 1 s` (total `V11`+`V12` < 2 s) |
| Authentic Cricsheet archive reference (`rc-phase2`) | `7,600` total files (`5,844` reconciled, `6,513` eligible) | Reference upper bound for one full archive import — NOT a live DB measurement |
| **Live Staging Supabase (`mmvsqckeoklyopzjsedi`)** | **`UNKNOWN`** | **Not measured** (zero live connections authorized/executed) |
| **Production** | **`UNKNOWN`** | **Not measured** |

**Why we do NOT invent an arbitrary row-count cutoff:** Staging hardware (CPU, IOPS, free disk, PgBouncer traffic, index bloat) is unmeasured. Instead, abort thresholds below are anchored directly to **PostgreSQL lock semantics** and `V11`'s hardcoded **`lock_timeout = '5s'`** and **`statement_timeout = '60s'`**.

---

## 3. Lock Timeout, Statement Timeout & Failure/Recovery Behavior

- **`lock_timeout = '5s'` (`V11:20`):** If any concurrent session holds a conflicting lock on `matches` (e.g., an active read blocks `ACCESS EXCLUSIVE` for `> 5s`, or a write blocks `SHARE` index creation for `> 5s`), PostgreSQL cancels `V11` with `SQLSTATE 55P03` (`lock_not_available`). Because `V11` is transactional, **zero partial schema changes persist** and `flyway_schema_history` does not record `V11` (note: queued `ACCESS EXCLUSIVE` lock waiters still temporarily block new incoming queries behind them during those `5s` — hence run in a quiet window!).
- **`statement_timeout = '60s'` (`V11:21`):** Each individual SQL statement (most critically the `ADD COLUMN ... STORED` rewrite, any `VALIDATE CONSTRAINT` scan, or any `CREATE UNIQUE INDEX` build) must complete within `60s`, or PostgreSQL aborts the statement (`SQLSTATE 57014`) and rolls back the entire `V11` transaction atomically. Note: `60s` applies **per statement**, NOT cumulatively across the whole file.
- **Disk space caveat:** Rewriting `matches` creates a full new heap copy alongside the old heap until the transaction commits and old space is reclaimable; free disk headroom should exceed `2 × pg_total_relation_size('crickbro.matches')` during rewrite + 3 new partial unique indexes.
- **Failure / Recovery:** Any pre-commit failure (`V11 PREFLIGHT ABORT`, `55P03`, `57014`) triggers automatic PostgreSQL DDL transaction rollback (verified for collision abort in Phase 3 check `C1`). **After** commit, Flyway Community has NO automatic undo; revert application binary or restore pre-migration `pg_dump -Fc` / Supabase PITR manually.

---

## 4. Mandatory Read-Only Staging Preflight SQL (Execute Before Authorizing `V11`)

Run on **direct port `5432`** inside `BEGIN TRANSACTION READ ONLY;`:

```sql
-- 1. Table row count & physical size (heap + indexes + total)
SELECT
    relname,
    n_live_tup AS est_live_rows,
    pg_size_pretty(pg_relation_size(c.oid)) AS heap_size,
    pg_size_pretty(pg_indexes_size(c.oid)) AS indexes_size,
    pg_size_pretty(pg_total_relation_size(c.oid)) AS total_size,
    pg_total_relation_size(c.oid) AS total_bytes
FROM pg_stat_user_tables s
JOIN pg_class c ON c.oid = s.relid
WHERE s.schemaname = 'crickbro' AND s.relname = 'matches';

SELECT COUNT(*) AS exact_matches_rows FROM crickbro.matches;

-- 2. Active sessions & transactions that could trigger lock_timeout = '5s'
SELECT pid, usename, state, wait_event_type, wait_event,
       EXTRACT(EPOCH FROM (now() - xact_start))::numeric(10,2) AS xact_age_s,
       LEFT(query, 120) AS query_snippet
FROM pg_stat_activity
WHERE datname = current_database()
  AND pid <> pg_backend_pid()
  AND state <> 'idle'
ORDER BY xact_age_s DESC NULLS LAST;

-- 3. Pre-existing locks on crickbro.matches
SELECT l.pid, l.mode, l.granted, a.state,
       EXTRACT(EPOCH FROM (now() - a.xact_start))::numeric(10,2) AS xact_age_s
FROM pg_locks l
JOIN pg_class c ON c.oid = l.relation
JOIN pg_namespace n ON n.oid = c.relnamespace
LEFT JOIN pg_stat_activity a ON a.pid = l.pid
WHERE n.nspname = 'crickbro' AND c.relname = 'matches';

-- 4. Format & collision audit (must ALL return 0; mirrors V11:26-108 exactly)
SELECT 'invalid_cricsheet_id' AS check_name, COUNT(*) FROM crickbro.matches
WHERE cricsheet_match_id IS NOT NULL
  AND (cricsheet_match_id <> TRIM(cricsheet_match_id) OR cricsheet_match_id = ''
       OR cricsheet_match_id ~ '^0[0-9]+$'
       OR (source = 'CRICSHEET_ARCHIVE' AND cricsheet_match_id !~ '^[1-9][0-9]*$'))
UNION ALL
SELECT 'invalid_external_id', COUNT(*) FROM crickbro.matches
WHERE external_match_id IS NOT NULL
  AND (external_match_id <> TRIM(external_match_id) OR external_match_id = ''
       OR (source = 'CRICSHEET_ARCHIVE' AND external_match_id ~ '^0[0-9]+$'))
UNION ALL
SELECT 'dup_cricsheet_id', COUNT(*) FROM (
    SELECT 1 FROM crickbro.matches
    WHERE canonical_archive = TRUE AND cricsheet_match_id IS NOT NULL
    GROUP BY source, cricsheet_match_id HAVING COUNT(*) > 1
) d
UNION ALL
SELECT 'dup_external_id_lower', COUNT(*) FROM (
    SELECT 1 FROM crickbro.matches
    WHERE canonical_archive = TRUE AND external_match_id IS NOT NULL AND TRIM(external_match_id) <> ''
    GROUP BY source, LOWER(TRIM(external_match_id)) HAVING COUNT(*) > 1
) d
UNION ALL
SELECT 'canonical_key_collision', COUNT(*) FROM (
    SELECT 1 FROM (
        SELECT source,
               CASE
                   WHEN source = 'CRICSHEET_ARCHIVE' AND canonical_archive = TRUE AND cricsheet_match_id IS NOT NULL
                       THEN LOWER(TRIM(cricsheet_match_id))
                   WHEN source = 'CRICSHEET_ARCHIVE' AND canonical_archive = TRUE AND external_match_id IS NOT NULL
                        AND LOWER(TRIM(external_match_id)) ~ '^[1-9][0-9]{4,}_(?:v|rev)[1-9][0-9]*$'
                       THEN REGEXP_REPLACE(LOWER(TRIM(external_match_id)), '_(?:v|rev)[1-9][0-9]*$', '')
                   WHEN canonical_archive = TRUE AND external_match_id IS NOT NULL AND TRIM(external_match_id) <> ''
                       THEN LOWER(TRIM(external_match_id))
                   ELSE NULL
               END AS proposed_key
        FROM crickbro.matches
        WHERE canonical_archive = TRUE
    ) k
    WHERE k.proposed_key IS NOT NULL
    GROUP BY k.source, k.proposed_key HAVING COUNT(*) > 1
) d;
```

---

## 5. Explicit Staging Abort Thresholds (Technically Justified)

| Abort Condition | Threshold | Technical Justification |
|---|---|---|
| Preflight collision / format count | **`> 0`** on any of the 5 checks | Mirrors `V11:26-108`; `V11` would abort with exception anyway |
| Active non-idle lock or transaction on `matches` | **`xact_age_s >= 5.0` or ungranted lock present** | Directly matches `V11`'s `SET LOCAL lock_timeout = '5s'`; running guarantees `55P03` abort or lock-queue pileup |
| Isolated restore dry-run `V11` single-statement timing | **`> 30s` (50% of `statement_timeout = '60s'`)** | Provides a `2×` margin against staging I/O jitter/background autovacuum; above `30s`, switch to a DBA-approved maintenance window with a staged non-transactional `CREATE UNIQUE INDEX CONCURRENTLY` plan (note: `V11` file itself stays immutable once checksum-locked) |
| Free disk headroom on target DB instance | **`< 2 × pg_total_relation_size('crickbro.matches')`** | Table rewrite duplicates heap during commit window + 3 partial unique indexes |
| Backup / PITR | **Missing verified `pg_dump -Fc` restore OR inactive PITR** | Flyway Community cannot automatically undo committed `V11`/`V12` DDL |
| Application writes | **Active unpaused write traffic during window** | `ACCESS EXCLUSIVE` (`STORED` column rewrite) blocks all reads/writes; `SHARE` (unique indexes) blocks all writes |
