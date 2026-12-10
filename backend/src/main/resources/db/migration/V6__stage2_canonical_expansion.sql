-- Stage 2 Phase 6: Canonical Cricket Data Expansion (Teams, Venues, Competitions, Seasons, Super Overs, Dataset Versioning)

CREATE TABLE teams (
    id UUID PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    normalized_name VARCHAR(120) NOT NULL UNIQUE,
    short_name VARCHAR(24),
    team_type VARCHAR(32) NOT NULL DEFAULT 'CLUB_OR_UNKNOWN',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE venues (
    id UUID PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    normalized_name VARCHAR(200) NOT NULL UNIQUE,
    city VARCHAR(120),
    country VARCHAR(80),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE competitions (
    id UUID PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    normalized_name VARCHAR(200) NOT NULL UNIQUE,
    format VARCHAR(16),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE seasons (
    id UUID PRIMARY KEY,
    label VARCHAR(64) NOT NULL,
    normalized_label VARCHAR(64) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL
);

ALTER TABLE matches
    ADD COLUMN team_a_id UUID REFERENCES teams(id),
    ADD COLUMN team_b_id UUID REFERENCES teams(id),
    ADD COLUMN venue_id UUID REFERENCES venues(id),
    ADD COLUMN competition_id UUID REFERENCES competitions(id),
    ADD COLUMN season_id UUID REFERENCES seasons(id),
    ADD COLUMN toss_winner_team VARCHAR(120),
    ADD COLUMN toss_decision VARCHAR(16),
    ADD COLUMN player_of_match VARCHAR(120);

CREATE INDEX idx_matches_team_a_id ON matches (team_a_id);
CREATE INDEX idx_matches_team_b_id ON matches (team_b_id);
CREATE INDEX idx_matches_venue_id ON matches (venue_id);
CREATE INDEX idx_matches_competition_id ON matches (competition_id);
CREATE INDEX idx_matches_season_id ON matches (season_id);

-- Super Over identity model: preserves regulation innings_number BETWEEN 1 AND 4
ALTER TABLE innings
    ADD COLUMN is_super_over BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN super_over_round INTEGER NOT NULL DEFAULT 0 CHECK (super_over_round >= 0);

ALTER TABLE innings
    DROP CONSTRAINT IF EXISTS uq_innings_match_number;

ALTER TABLE innings
    ADD CONSTRAINT uq_innings_match_number_so
    UNIQUE (match_id, innings_number, is_super_over, super_over_round);

ALTER TABLE innings
    ADD CONSTRAINT chk_innings_super_over_round
    CHECK ((NOT is_super_over AND super_over_round = 0) OR (is_super_over AND super_over_round >= 1));

ALTER TABLE ball_events
    ADD COLUMN is_super_over BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN super_over_round INTEGER NOT NULL DEFAULT 0 CHECK (super_over_round >= 0);

ALTER TABLE ball_events
    DROP CONSTRAINT IF EXISTS uq_ball_events_match_innings_seq;

ALTER TABLE ball_events
    ADD CONSTRAINT uq_ball_events_match_innings_so_seq
    UNIQUE (match_id, innings_number, is_super_over, super_over_round, event_sequence);

ALTER TABLE ball_events
    ADD CONSTRAINT chk_ball_events_super_over_round
    CHECK ((NOT is_super_over AND super_over_round = 0) OR (is_super_over AND super_over_round >= 1));

CREATE INDEX idx_ball_events_super_over ON ball_events (match_id, is_super_over, super_over_round);

-- Dataset versioning and ingestion job tracking
CREATE TABLE dataset_versions (
    id UUID PRIMARY KEY,
    version_tag VARCHAR(64) NOT NULL UNIQUE,
    source_name VARCHAR(120) NOT NULL,
    manifest_sha256 VARCHAR(64) NOT NULL,
    matches_count INTEGER NOT NULL DEFAULT 0 CHECK (matches_count >= 0),
    ball_events_count INTEGER NOT NULL DEFAULT 0 CHECK (ball_events_count >= 0),
    super_over_innings_count INTEGER NOT NULL DEFAULT 0 CHECK (super_over_innings_count >= 0),
    coverage_json TEXT,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE ingestion_jobs (
    id UUID PRIMARY KEY,
    dataset_version_id UUID REFERENCES dataset_versions(id) ON DELETE SET NULL,
    status VARCHAR(32) NOT NULL,
    source_name VARCHAR(120) NOT NULL,
    files_processed INTEGER NOT NULL DEFAULT 0 CHECK (files_processed >= 0),
    matches_ingested INTEGER NOT NULL DEFAULT 0 CHECK (matches_ingested >= 0),
    matches_skipped INTEGER NOT NULL DEFAULT 0 CHECK (matches_skipped >= 0),
    error_message TEXT,
    started_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ
);

CREATE INDEX idx_ingestion_jobs_status ON ingestion_jobs (status);
CREATE INDEX idx_ingestion_jobs_dataset_version ON ingestion_jobs (dataset_version_id);

-- Grant least-privilege DML to crickbro_app if present
DO $$
DECLARE
    target_schema TEXT := current_schema();
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_app') THEN
        EXECUTE format('GRANT SELECT, INSERT, UPDATE ON TABLE %I.teams, %I.venues, %I.competitions, %I.seasons, %I.dataset_versions, %I.ingestion_jobs TO crickbro_app',
            target_schema, target_schema, target_schema, target_schema, target_schema, target_schema);
    END IF;
END
$$;

-- RLS on new canonical & ingestion tables (public read on canonical metadata; authenticated/service write)
ALTER TABLE teams ENABLE ROW LEVEL SECURITY;
ALTER TABLE teams FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_teams_read ON teams;
CREATE POLICY p_teams_read ON teams FOR SELECT USING (true);
DROP POLICY IF EXISTS p_teams_write ON teams;
CREATE POLICY p_teams_write ON teams FOR ALL
    USING (current_app_user_id() IS NOT NULL)
    WITH CHECK (current_app_user_id() IS NOT NULL);

ALTER TABLE venues ENABLE ROW LEVEL SECURITY;
ALTER TABLE venues FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_venues_read ON venues;
CREATE POLICY p_venues_read ON venues FOR SELECT USING (true);
DROP POLICY IF EXISTS p_venues_write ON venues;
CREATE POLICY p_venues_write ON venues FOR ALL
    USING (current_app_user_id() IS NOT NULL)
    WITH CHECK (current_app_user_id() IS NOT NULL);

ALTER TABLE competitions ENABLE ROW LEVEL SECURITY;
ALTER TABLE competitions FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_competitions_read ON competitions;
CREATE POLICY p_competitions_read ON competitions FOR SELECT USING (true);
DROP POLICY IF EXISTS p_competitions_write ON competitions;
CREATE POLICY p_competitions_write ON competitions FOR ALL
    USING (current_app_user_id() IS NOT NULL)
    WITH CHECK (current_app_user_id() IS NOT NULL);

ALTER TABLE seasons ENABLE ROW LEVEL SECURITY;
ALTER TABLE seasons FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_seasons_read ON seasons;
CREATE POLICY p_seasons_read ON seasons FOR SELECT USING (true);
DROP POLICY IF EXISTS p_seasons_write ON seasons;
CREATE POLICY p_seasons_write ON seasons FOR ALL
    USING (current_app_user_id() IS NOT NULL)
    WITH CHECK (current_app_user_id() IS NOT NULL);

ALTER TABLE dataset_versions ENABLE ROW LEVEL SECURITY;
ALTER TABLE dataset_versions FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_dataset_versions_read ON dataset_versions;
CREATE POLICY p_dataset_versions_read ON dataset_versions FOR SELECT USING (true);
DROP POLICY IF EXISTS p_dataset_versions_write ON dataset_versions;
CREATE POLICY p_dataset_versions_write ON dataset_versions FOR ALL
    USING (current_app_user_id() IS NOT NULL)
    WITH CHECK (current_app_user_id() IS NOT NULL);

ALTER TABLE ingestion_jobs ENABLE ROW LEVEL SECURITY;
ALTER TABLE ingestion_jobs FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_ingestion_jobs_read ON ingestion_jobs;
CREATE POLICY p_ingestion_jobs_read ON ingestion_jobs FOR SELECT USING (true);
DROP POLICY IF EXISTS p_ingestion_jobs_write ON ingestion_jobs;
CREATE POLICY p_ingestion_jobs_write ON ingestion_jobs FOR ALL
    USING (current_app_user_id() IS NOT NULL)
    WITH CHECK (current_app_user_id() IS NOT NULL);
