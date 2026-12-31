-- CrickBro V12 (Tier 2 ONLY — strictly separate from V11):
--   1. match_replacements table (scope, role, reason, sequence, replacement_index, nullable player IDs,
--      composite FK to innings, V9 visibility-first FORCE RLS, revokes, least-privilege grants).
--   2. innings.revised_max_legal_balls (integer legal balls ONLY; never float cricket notation).
--   3. matches.outcome_method (strict evidence-backed allowlist: 'D/L', 'Awarded' ONLY; never 'DLS').
--   4. ball_events.non_boundary (metadata-only DEFAULT FALSE; zero MatchEngine/Stage1/wp-features-v1 impact).
--
-- V1-V10 remain immutable. V11 (Tier 1) must be applied before V12.
-- Schema representation NEVER automatically promotes D/L, Impact Player, replacement, or non_boundary
-- matches into ML training (wp-features-v1 stays unchanged and CRICKBRO_ML_ENABLED stays false).
--
-- Rollback limitations:
--   Flyway Community does not support automatic undo. Dropping match_replacements,
--   innings.revised_max_legal_balls, matches.outcome_method, or ball_events.non_boundary
--   permanently destroys data stored after V12. Preferred rollback: revert application binary
--   while retaining this additive schema, or restore from pre-migration pg_dump / Supabase PITR.

SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '60s';

-- =========================================================================
-- 1. match_replacements (single generic table for all 7 verified reasons)
-- =========================================================================
CREATE TABLE IF NOT EXISTS match_replacements (
    id UUID PRIMARY KEY,
    match_id UUID NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    innings_number INTEGER NOT NULL CHECK (innings_number BETWEEN 1 AND 4),
    is_super_over BOOLEAN NOT NULL DEFAULT FALSE,
    super_over_round INTEGER NOT NULL DEFAULT 0 CHECK (super_over_round >= 0),
    event_sequence INTEGER NOT NULL CHECK (event_sequence >= 1),
    replacement_index INTEGER NOT NULL CHECK (replacement_index >= 0),
    scope VARCHAR(16) NOT NULL CHECK (scope IN ('MATCH', 'ROLE')),
    reason VARCHAR(80) NOT NULL CHECK (reason = LOWER(TRIM(reason)) AND reason <> ''),
    role_name VARCHAR(32),
    team_name VARCHAR(120),
    player_in_name VARCHAR(120) NOT NULL CHECK (TRIM(player_in_name) <> ''),
    player_out_name VARCHAR(120),
    player_in_id UUID REFERENCES players(id) ON DELETE SET NULL,
    player_out_id UUID REFERENCES players(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_match_replacements_so_round
        CHECK ((NOT is_super_over AND super_over_round = 0) OR (is_super_over AND super_over_round >= 1)),
    CONSTRAINT chk_match_replacements_scope_role
        CHECK (
            (scope = 'ROLE' AND role_name IS NOT NULL AND role_name = LOWER(TRIM(role_name)) AND role_name <> '')
            OR (scope = 'MATCH' AND role_name IS NULL)
        ),
    CONSTRAINT fk_match_replacements_innings
        FOREIGN KEY (match_id, innings_number, is_super_over, super_over_round)
        REFERENCES innings (match_id, innings_number, is_super_over, super_over_round)
        ON DELETE CASCADE,
    CONSTRAINT uq_match_replacements_event_idx
        UNIQUE (match_id, innings_number, is_super_over, super_over_round, event_sequence, replacement_index)
);

CREATE INDEX IF NOT EXISTS idx_match_replacements_lookup
    ON match_replacements (match_id, innings_number, is_super_over, super_over_round, event_sequence);

CREATE INDEX IF NOT EXISTS idx_match_replacements_reason
    ON match_replacements (reason);

-- Visibility-first V9 RLS + explicit revokes & least-privilege grants
ALTER TABLE match_replacements ENABLE ROW LEVEL SECURITY;
ALTER TABLE match_replacements FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS p_match_replacements_read ON match_replacements;
CREATE POLICY p_match_replacements_read ON match_replacements
    FOR SELECT
    USING (
        EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = match_replacements.match_id
              AND (
                  m.visibility = 'PUBLIC'
                  OR (current_app_user_id() IS NOT NULL AND m.created_by_user_id = current_app_user_id())
              )
        )
    );

DROP POLICY IF EXISTS p_match_replacements_write ON match_replacements;
CREATE POLICY p_match_replacements_write ON match_replacements
    FOR ALL
    USING (
        current_app_user_id() IS NOT NULL
        AND EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = match_replacements.match_id
              AND m.created_by_user_id = current_app_user_id()
        )
    )
    WITH CHECK (
        current_app_user_id() IS NOT NULL
        AND EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = match_replacements.match_id
              AND m.created_by_user_id = current_app_user_id()
        )
    );

DO $$
DECLARE
    target_schema TEXT := current_schema();
BEGIN
    EXECUTE format('REVOKE ALL ON TABLE %I.match_replacements FROM PUBLIC', target_schema);
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        EXECUTE format('REVOKE ALL ON TABLE %I.match_replacements FROM anon', target_schema);
    END IF;
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        EXECUTE format('REVOKE ALL ON TABLE %I.match_replacements FROM authenticated', target_schema);
    END IF;
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_app') THEN
        EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE %I.match_replacements TO crickbro_app', target_schema);
    END IF;
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_ml_ro') THEN
        EXECUTE format('GRANT SELECT ON TABLE %I.match_replacements TO crickbro_ml_ro', target_schema);
    END IF;
END
$$;

-- =========================================================================
-- 2. innings.revised_max_legal_balls (integer legal balls ONLY)
--    Examples: 9.2 -> 56, 9.5 -> 59, 10.0 -> 60; 9.6 invalid.
--    Unknown / shortened 1st-innings limits stay NULL (never inferred).
-- =========================================================================
ALTER TABLE innings
    ADD COLUMN IF NOT EXISTS revised_max_legal_balls INTEGER;

ALTER TABLE innings
    ADD CONSTRAINT chk_innings_revised_max_legal_balls
    CHECK (
        revised_max_legal_balls IS NULL
        OR (NOT is_super_over AND revised_max_legal_balls BETWEEN 1 AND 600)
    ) NOT VALID;

ALTER TABLE innings VALIDATE CONSTRAINT chk_innings_revised_max_legal_balls;

COMMENT ON COLUMN innings.revised_max_legal_balls IS
    'Final revised regulation legal-ball limit from target.overs (integer legal balls; never float cricket notation). Final target does NOT prove point-in-time availability; excluded from wp-features-v1.';

-- =========================================================================
-- 3. matches.outcome_method (strict Decision 5 evidence-backed allowlist)
--    Verified authentic values: 'D/L' (376) and 'Awarded' (3). Never 'DLS'.
-- =========================================================================
ALTER TABLE matches
    ADD COLUMN IF NOT EXISTS outcome_method VARCHAR(24);

ALTER TABLE matches
    ADD CONSTRAINT chk_matches_outcome_method
    CHECK (
        outcome_method IS NULL
        OR (outcome_method = TRIM(outcome_method) AND outcome_method IN ('D/L', 'Awarded'))
    ) NOT VALID;

ALTER TABLE matches VALIDATE CONSTRAINT chk_matches_outcome_method;

-- =========================================================================
-- 4. ball_events.non_boundary (PG 11+ metadata-only default; zero rewrite)
-- =========================================================================
ALTER TABLE ball_events
    ADD COLUMN IF NOT EXISTS non_boundary BOOLEAN NOT NULL DEFAULT FALSE;
