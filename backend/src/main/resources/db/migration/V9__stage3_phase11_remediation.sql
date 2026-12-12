-- Phase 11 Remediation: Ingestion job heartbeat tracking for active long-running imports
-- and strict visibility-first RLS alignment across matches and child tables.
-- Additive migration only; V1-V8 remain completely untouched.

ALTER TABLE ingestion_jobs
    ADD COLUMN IF NOT EXISTS last_heartbeat_at TIMESTAMPTZ;

UPDATE ingestion_jobs
SET last_heartbeat_at = started_at
WHERE last_heartbeat_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_ingestion_jobs_status_heartbeat
    ON ingestion_jobs (status, last_heartbeat_at, started_at);

-- Ensure canonical_archive = TRUE with visibility = 'PRIVATE' never leaks to anonymous or non-owner callers under RLS.
DROP POLICY IF EXISTS p_matches_read ON matches;
CREATE POLICY p_matches_read ON matches
    FOR SELECT
    USING (
        visibility = 'PUBLIC'
        OR (current_app_user_id() IS NOT NULL AND created_by_user_id = current_app_user_id())
    );

DROP POLICY IF EXISTS p_innings_read ON innings;
CREATE POLICY p_innings_read ON innings
    FOR SELECT
    USING (
        EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = match_id
              AND (
                  m.visibility = 'PUBLIC'
                  OR (current_app_user_id() IS NOT NULL AND m.created_by_user_id = current_app_user_id())
              )
        )
    );

DROP POLICY IF EXISTS p_ball_events_read ON ball_events;
CREATE POLICY p_ball_events_read ON ball_events
    FOR SELECT
    USING (
        EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = match_id
              AND (
                  m.visibility = 'PUBLIC'
                  OR (current_app_user_id() IS NOT NULL AND m.created_by_user_id = current_app_user_id())
              )
        )
    );

DROP POLICY IF EXISTS p_replay_sessions_read ON replay_sessions;
CREATE POLICY p_replay_sessions_read ON replay_sessions
    FOR SELECT
    USING (
        EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = match_id
              AND (
                  m.visibility = 'PUBLIC'
                  OR (current_app_user_id() IS NOT NULL AND m.created_by_user_id = current_app_user_id())
              )
        )
    );

DROP POLICY IF EXISTS p_ml_predictions_read ON ml_predictions;
CREATE POLICY p_ml_predictions_read ON ml_predictions FOR SELECT
    USING (
        EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = ml_predictions.match_id
              AND (
                  m.visibility = 'PUBLIC'
                  OR (current_app_user_id() IS NOT NULL AND m.created_by_user_id = current_app_user_id())
              )
        )
    );

DROP POLICY IF EXISTS p_ml_predictions_write ON ml_predictions;
CREATE POLICY p_ml_predictions_write ON ml_predictions FOR ALL
    USING (
        current_app_user_id() IS NOT NULL
        AND EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = ml_predictions.match_id
              AND (
                  m.visibility = 'PUBLIC'
                  OR (current_app_user_id() IS NOT NULL AND m.created_by_user_id = current_app_user_id())
              )
        )
    )
    WITH CHECK (
        current_app_user_id() IS NOT NULL
        AND EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = ml_predictions.match_id
              AND (
                  m.visibility = 'PUBLIC'
                  OR (current_app_user_id() IS NOT NULL AND m.created_by_user_id = current_app_user_id())
              )
        )
    );
