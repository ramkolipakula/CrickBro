-- Stage 2 Audit RLS Hardening: restrict ml_predictions visibility to match visibility & restrict ingestion_jobs reads to authenticated callers

DROP POLICY IF EXISTS p_ml_predictions_read ON ml_predictions;
CREATE POLICY p_ml_predictions_read ON ml_predictions FOR SELECT
    USING (
        EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = ml_predictions.match_id
              AND (m.visibility = 'PUBLIC' OR m.canonical_archive = TRUE OR m.created_by_user_id = current_app_user_id())
        )
    );

DROP POLICY IF EXISTS p_ml_predictions_write ON ml_predictions;
CREATE POLICY p_ml_predictions_write ON ml_predictions FOR ALL
    USING (
        current_app_user_id() IS NOT NULL
        AND EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = ml_predictions.match_id
              AND (m.visibility = 'PUBLIC' OR m.canonical_archive = TRUE OR m.created_by_user_id = current_app_user_id())
        )
    )
    WITH CHECK (
        current_app_user_id() IS NOT NULL
        AND EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = ml_predictions.match_id
              AND (m.visibility = 'PUBLIC' OR m.canonical_archive = TRUE OR m.created_by_user_id = current_app_user_id())
        )
    );

DROP POLICY IF EXISTS p_ingestion_jobs_read ON ingestion_jobs;
CREATE POLICY p_ingestion_jobs_read ON ingestion_jobs FOR SELECT
    USING (current_app_user_id() IS NOT NULL);
