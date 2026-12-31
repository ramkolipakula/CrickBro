-- CrickBro V11 (Tier 1 ONLY): Canonical match identity uniqueness, tie-breaker metadata,
-- and coverage_json TEXT preservation.
--
-- Scope (Milestone 4 approved Hybrid A+C design, Decision 1-4 & 6):
--   1. Source-scoped DB-enforced canonical match identity (cricsheet_match_id,
--      LOWER(TRIM(external_match_id)), and GENERATED canonical_match_key).
--   2. Structured tie-breaker columns preserving legacy winner-only TIE compatibility.
--   3. dataset_versions.coverage_json intentionally remains TEXT (NO JSONB, NO shadow column,
--      NO GIN index). Immutability of coverage_json rows is APPLICATION-ENFORCED only;
--      no DB immutability trigger is installed in V11.
--   4. V1-V10 remain completely untouched. V12 (Tier 2 replacements/RLS/revised_balls/
--      outcome_method/non_boundary) is strictly separate.
--
-- Rollback limitations:
--   Flyway Community does not support automatic undo. Dropping tie_breaker_method or
--   tie_breaker_winner permanently destroys post-migration tie-breaker data. Preferred
--   rollback is reverting the application binary while keeping this additive schema intact,
--   or restoring from a pre-migration pg_dump / Supabase PITR backup.

SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '60s';

-- =========================================================================
-- 1. FAIL-CLOSED PREFLIGHT & COLLISION ABORT (BEFORE ANY SCHEMA MUTATION)
-- =========================================================================
DO $$
DECLARE
    v_count BIGINT;
BEGIN
    SELECT COUNT(*) INTO v_count
    FROM matches
    WHERE cricsheet_match_id IS NOT NULL
      AND (cricsheet_match_id <> TRIM(cricsheet_match_id)
           OR cricsheet_match_id = ''
           OR cricsheet_match_id ~ '^0[0-9]+$'
           OR (source = 'CRICSHEET_ARCHIVE' AND cricsheet_match_id !~ '^[1-9][0-9]*$'));
    IF v_count > 0 THEN
        RAISE EXCEPTION 'V11 PREFLIGHT ABORT: % row(s) have invalid/blank/leading-zero cricsheet_match_id', v_count;
    END IF;

    SELECT COUNT(*) INTO v_count
    FROM matches
    WHERE external_match_id IS NOT NULL
      AND (external_match_id <> TRIM(external_match_id) OR external_match_id = '');
    IF v_count > 0 THEN
        RAISE EXCEPTION 'V11 PREFLIGHT ABORT: % row(s) have blank or untrimmed external_match_id', v_count;
    END IF;

    SELECT COUNT(*) INTO v_count
    FROM matches
    WHERE source = 'CRICSHEET_ARCHIVE'
      AND external_match_id IS NOT NULL
      AND external_match_id ~ '^0[0-9]+$';
    IF v_count > 0 THEN
        RAISE EXCEPTION 'V11 PREFLIGHT ABORT: % CRICSHEET_ARCHIVE row(s) have leading-zero numeric external_match_id', v_count;
    END IF;

    SELECT COUNT(*) INTO v_count
    FROM (
        SELECT source, cricsheet_match_id
        FROM matches
        WHERE canonical_archive = TRUE AND cricsheet_match_id IS NOT NULL
        GROUP BY source, cricsheet_match_id
        HAVING COUNT(*) > 1
    ) dup;
    IF v_count > 0 THEN
        RAISE EXCEPTION 'V11 PREFLIGHT ABORT: % duplicate (source, cricsheet_match_id) group(s) detected; manual resolution required', v_count;
    END IF;

    SELECT COUNT(*) INTO v_count
    FROM (
        SELECT source, LOWER(TRIM(external_match_id))
        FROM matches
        WHERE canonical_archive = TRUE AND external_match_id IS NOT NULL AND TRIM(external_match_id) <> ''
        GROUP BY source, LOWER(TRIM(external_match_id))
        HAVING COUNT(*) > 1
    ) dup;
    IF v_count > 0 THEN
        RAISE EXCEPTION 'V11 PREFLIGHT ABORT: % duplicate (source, LOWER(TRIM(external_match_id))) group(s) detected; manual resolution required', v_count;
    END IF;

    SELECT COUNT(*) INTO v_count
    FROM (
        SELECT k.source, k.proposed_key
        FROM (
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
            FROM matches
            WHERE canonical_archive = TRUE
        ) k
        WHERE k.proposed_key IS NOT NULL
        GROUP BY k.source, k.proposed_key
        HAVING COUNT(*) > 1
    ) dup;
    IF v_count > 0 THEN
        RAISE EXCEPTION 'V11 PREFLIGHT ABORT: % canonical_match_key collision group(s) detected across existing canonical rows; aborting without auto-merge', v_count;
    END IF;
END
$$;

-- =========================================================================
-- 2. ADDITIVE COLUMNS (safe for pre-V11 application JAR writes)
-- =========================================================================
ALTER TABLE matches
    ADD COLUMN IF NOT EXISTS tie_breaker_method VARCHAR(24),
    ADD COLUMN IF NOT EXISTS tie_breaker_winner VARCHAR(120);

-- Generated stored column guarantees out-of-band SQL writers cannot bypass canonical key rules
-- and keeps pre-V11 INSERT statements (which omit canonical_match_key) fully compatible.
ALTER TABLE matches
    ADD COLUMN IF NOT EXISTS canonical_match_key VARCHAR(120)
    GENERATED ALWAYS AS (
        CASE
            WHEN source = 'CRICSHEET_ARCHIVE' AND canonical_archive = TRUE AND cricsheet_match_id IS NOT NULL
                THEN LOWER(TRIM(cricsheet_match_id))
            WHEN source = 'CRICSHEET_ARCHIVE' AND canonical_archive = TRUE AND external_match_id IS NOT NULL
                 AND LOWER(TRIM(external_match_id)) ~ '^[1-9][0-9]{4,}_(?:v|rev)[1-9][0-9]*$'
                THEN REGEXP_REPLACE(LOWER(TRIM(external_match_id)), '_(?:v|rev)[1-9][0-9]*$', '')
            WHEN canonical_archive = TRUE AND external_match_id IS NOT NULL AND TRIM(external_match_id) <> ''
                THEN LOWER(TRIM(external_match_id))
            ELSE NULL
        END
    ) STORED;

-- =========================================================================
-- 3. CHECK CONSTRAINTS (NOT VALID then VALIDATE for minimal lock window)
-- =========================================================================
ALTER TABLE matches
    ADD CONSTRAINT chk_matches_cricsheet_id_format
    CHECK (
        cricsheet_match_id IS NULL
        OR (
            cricsheet_match_id = TRIM(cricsheet_match_id)
            AND cricsheet_match_id <> ''
            AND cricsheet_match_id !~ '^0[0-9]+$'
            AND (source <> 'CRICSHEET_ARCHIVE' OR cricsheet_match_id ~ '^[1-9][0-9]*$')
        )
    ) NOT VALID;

ALTER TABLE matches
    ADD CONSTRAINT chk_matches_external_id_trimmed
    CHECK (
        external_match_id IS NULL
        OR (external_match_id = TRIM(external_match_id) AND external_match_id <> '')
    ) NOT VALID;

ALTER TABLE matches
    ADD CONSTRAINT chk_matches_cricsheet_ext_no_leading_zero
    CHECK (
        source <> 'CRICSHEET_ARCHIVE'
        OR external_match_id IS NULL
        OR external_match_id !~ '^0[0-9]+$'
    ) NOT VALID;

ALTER TABLE matches
    ADD CONSTRAINT chk_matches_tie_breaker_method
    CHECK (
        tie_breaker_method IS NULL
        OR tie_breaker_method IN ('ELIMINATOR', 'BOWL_OUT')
    ) NOT VALID;

ALTER TABLE matches
    ADD CONSTRAINT chk_matches_tie_breaker_winner_trimmed
    CHECK (
        tie_breaker_winner IS NULL
        OR (tie_breaker_winner = TRIM(tie_breaker_winner) AND tie_breaker_winner <> '')
    ) NOT VALID;

ALTER TABLE matches
    ADD CONSTRAINT chk_matches_tie_breaker_requires_tie
    CHECK (
        (tie_breaker_method IS NULL AND tie_breaker_winner IS NULL)
        OR outcome_type = 'TIE'
    ) NOT VALID;

-- Preserves Decision 4 legacy winner-only TIE (tie_breaker_method IS NULL AND tie_breaker_winner IS NOT NULL)
-- and ordinary tie-breaker-less TIE (both NULL), while requiring winner whenever method is specified.
ALTER TABLE matches
    ADD CONSTRAINT chk_matches_tie_breaker_method_requires_winner
    CHECK (
        tie_breaker_method IS NULL OR tie_breaker_winner IS NOT NULL
    ) NOT VALID;

ALTER TABLE matches
    ADD CONSTRAINT chk_matches_tie_breaker_winner_in_teams
    CHECK (
        tie_breaker_winner IS NULL
        OR LOWER(TRIM(tie_breaker_winner)) IN (LOWER(TRIM(team_a)), LOWER(TRIM(team_b)))
    ) NOT VALID;

ALTER TABLE matches VALIDATE CONSTRAINT chk_matches_cricsheet_id_format;
ALTER TABLE matches VALIDATE CONSTRAINT chk_matches_external_id_trimmed;
ALTER TABLE matches VALIDATE CONSTRAINT chk_matches_cricsheet_ext_no_leading_zero;
ALTER TABLE matches VALIDATE CONSTRAINT chk_matches_tie_breaker_method;
ALTER TABLE matches VALIDATE CONSTRAINT chk_matches_tie_breaker_winner_trimmed;
ALTER TABLE matches VALIDATE CONSTRAINT chk_matches_tie_breaker_requires_tie;
ALTER TABLE matches VALIDATE CONSTRAINT chk_matches_tie_breaker_method_requires_winner;
ALTER TABLE matches VALIDATE CONSTRAINT chk_matches_tie_breaker_winner_in_teams;

-- =========================================================================
-- 4. SOURCE-SCOPED PARTIAL UNIQUE INDEXES
--    (Note: for very large live tables, execute CREATE UNIQUE INDEX CONCURRENTLY
--     in a non-transactional maintenance script; documented in M14 runbook.)
-- =========================================================================
CREATE UNIQUE INDEX IF NOT EXISTS uq_matches_source_cricsheet_id
    ON matches (source, cricsheet_match_id)
    WHERE canonical_archive = TRUE AND cricsheet_match_id IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uq_matches_source_external_id_lower
    ON matches (source, LOWER(TRIM(external_match_id)))
    WHERE canonical_archive = TRUE AND external_match_id IS NOT NULL AND TRIM(external_match_id) <> '';

CREATE UNIQUE INDEX IF NOT EXISTS uq_matches_source_canonical_key
    ON matches (source, canonical_match_key)
    WHERE canonical_archive = TRUE AND canonical_match_key IS NOT NULL;

-- Explicit documentation on dataset_versions.coverage_json
COMMENT ON COLUMN dataset_versions.coverage_json IS
    'TEXT JSON provenance payload (coverageSchemaVersion, parserVersion, cricsheetDataVersion, metadataWarnings.{warningCounts,byMatch}). Immutability is application-enforced only in V11.';
