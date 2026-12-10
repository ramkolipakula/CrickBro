-- Stage 2 Phase 7: ML Model Registry, Evaluation Benchmarks & Prediction Persistence

CREATE TABLE ml_model_versions (
    id UUID PRIMARY KEY,
    model_name VARCHAR(64) NOT NULL,
    version VARCHAR(64) NOT NULL,
    algorithm VARCHAR(64) NOT NULL,
    feature_schema_version VARCHAR(64) NOT NULL,
    artifact_uri VARCHAR(512) NOT NULL,
    sha256_checksum VARCHAR(64) NOT NULL,
    promoted BOOLEAN NOT NULL DEFAULT FALSE,
    promotion_reason TEXT,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_ml_model_name_version UNIQUE (model_name, version)
);

CREATE TABLE ml_evaluations (
    id UUID PRIMARY KEY,
    model_version_id UUID NOT NULL REFERENCES ml_model_versions(id) ON DELETE CASCADE,
    format VARCHAR(16) NOT NULL,
    split_name VARCHAR(24) NOT NULL DEFAULT 'test',
    sample_count INTEGER NOT NULL CHECK (sample_count >= 0),
    match_count INTEGER NOT NULL CHECK (match_count >= 0),
    brier_score DOUBLE PRECISION NOT NULL,
    log_loss DOUBLE PRECISION NOT NULL,
    ece DOUBLE PRECISION NOT NULL,
    baseline_brier DOUBLE PRECISION NOT NULL,
    baseline_log_loss DOUBLE PRECISION NOT NULL,
    baseline_ece DOUBLE PRECISION NOT NULL,
    beats_baseline BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_ml_evaluations_model_format ON ml_evaluations (model_version_id, format);

CREATE TABLE ml_predictions (
    id UUID PRIMARY KEY,
    match_id UUID NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    innings_number INTEGER NOT NULL CHECK (innings_number BETWEEN 1 AND 4),
    event_sequence INTEGER,
    model_name VARCHAR(64) NOT NULL,
    model_version VARCHAR(64),
    model_source VARCHAR(32) NOT NULL,
    fallback_used BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(32) NOT NULL,
    batting_win_prob DOUBLE PRECISION,
    bowling_win_prob DOUBLE PRECISION,
    draw_prob DOUBLE PRECISION,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_ml_predictions_match ON ml_predictions (match_id, created_at DESC);

DO $$
DECLARE
    target_schema TEXT := current_schema();
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_app') THEN
        EXECUTE format('GRANT SELECT, INSERT, UPDATE ON TABLE %I.ml_model_versions, %I.ml_evaluations, %I.ml_predictions TO crickbro_app',
            target_schema, target_schema, target_schema);
    END IF;
END
$$;

ALTER TABLE ml_model_versions ENABLE ROW LEVEL SECURITY;
ALTER TABLE ml_model_versions FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_ml_model_versions_read ON ml_model_versions;
CREATE POLICY p_ml_model_versions_read ON ml_model_versions FOR SELECT USING (true);
DROP POLICY IF EXISTS p_ml_model_versions_write ON ml_model_versions;
CREATE POLICY p_ml_model_versions_write ON ml_model_versions FOR ALL
    USING (current_app_user_id() IS NOT NULL)
    WITH CHECK (current_app_user_id() IS NOT NULL);

ALTER TABLE ml_evaluations ENABLE ROW LEVEL SECURITY;
ALTER TABLE ml_evaluations FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_ml_evaluations_read ON ml_evaluations;
CREATE POLICY p_ml_evaluations_read ON ml_evaluations FOR SELECT USING (true);
DROP POLICY IF EXISTS p_ml_evaluations_write ON ml_evaluations;
CREATE POLICY p_ml_evaluations_write ON ml_evaluations FOR ALL
    USING (current_app_user_id() IS NOT NULL)
    WITH CHECK (current_app_user_id() IS NOT NULL);

ALTER TABLE ml_predictions ENABLE ROW LEVEL SECURITY;
ALTER TABLE ml_predictions FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_ml_predictions_read ON ml_predictions;
CREATE POLICY p_ml_predictions_read ON ml_predictions FOR SELECT USING (true);
DROP POLICY IF EXISTS p_ml_predictions_write ON ml_predictions;
CREATE POLICY p_ml_predictions_write ON ml_predictions FOR ALL
    USING (current_app_user_id() IS NOT NULL)
    WITH CHECK (current_app_user_id() IS NOT NULL);
