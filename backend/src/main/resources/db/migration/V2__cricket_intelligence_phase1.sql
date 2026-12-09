-- Phase 1: Cricket Intelligence Completion (Player Identity, Matchups, Tactical Events, Test/ODI Support)

CREATE TABLE players (
    id UUID PRIMARY KEY,
    cricsheet_person_id VARCHAR(64) UNIQUE,
    canonical_name VARCHAR(120) NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    normalized_name VARCHAR(120) NOT NULL,
    country VARCHAR(80),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_players_normalized_name ON players (normalized_name);
CREATE INDEX idx_players_cricsheet_person_id ON players (cricsheet_person_id);

CREATE TABLE player_aliases (
    id UUID PRIMARY KEY,
    player_id UUID NOT NULL REFERENCES players(id) ON DELETE CASCADE,
    alias_name VARCHAR(120) NOT NULL,
    normalized_alias VARCHAR(120) NOT NULL,
    source VARCHAR(32) NOT NULL DEFAULT 'CRICSHEET',
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_player_alias_norm UNIQUE (player_id, normalized_alias)
);

CREATE INDEX idx_player_aliases_normalized ON player_aliases (normalized_alias);

-- Extend matches for ODI/Test formats, competition/season metadata, outcomes & duplicate detection
ALTER TABLE matches
    ALTER COLUMN overs_per_innings DROP NOT NULL;

ALTER TABLE matches
    DROP CONSTRAINT IF EXISTS matches_overs_per_innings_check;

ALTER TABLE matches
    ADD CONSTRAINT matches_overs_per_innings_check
    CHECK (overs_per_innings IS NULL OR overs_per_innings BETWEEN 1 AND 100);

ALTER TABLE matches
    ADD COLUMN format VARCHAR(16) NOT NULL DEFAULT 'T20',
    ADD COLUMN competition VARCHAR(200),
    ADD COLUMN season VARCHAR(32),
    ADD COLUMN match_number VARCHAR(64),
    ADD COLUMN outcome_type VARCHAR(32) NOT NULL DEFAULT 'IN_PROGRESS',
    ADD COLUMN winner_team VARCHAR(120),
    ADD COLUMN result_summary VARCHAR(255),
    ADD COLUMN cricsheet_match_id VARCHAR(120),
    ADD COLUMN payload_sha256 VARCHAR(64),
    ADD COLUMN canonical_archive BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN days_scheduled INTEGER;

CREATE INDEX idx_matches_format ON matches (format);
CREATE INDEX idx_matches_competition ON matches (competition);
CREATE INDEX idx_matches_season ON matches (season);
CREATE INDEX idx_matches_date ON matches (match_date);
CREATE INDEX idx_matches_payload_sha256 ON matches (payload_sha256);
CREATE INDEX idx_matches_canonical ON matches (canonical_archive, format);

-- Extend innings for 4-innings Test cricket, declarations, follow-on, and targets
ALTER TABLE innings
    DROP CONSTRAINT IF EXISTS innings_innings_number_check;

ALTER TABLE innings
    ADD CONSTRAINT innings_innings_number_check
    CHECK (innings_number BETWEEN 1 AND 4);

ALTER TABLE innings
    ADD COLUMN declared BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN forfeited BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN follow_on BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN target_runs INTEGER;

-- Extend ball_events for 4 innings, player identity FKs, extras breakdown & fielders
ALTER TABLE ball_events
    DROP CONSTRAINT IF EXISTS ball_events_innings_number_check;

ALTER TABLE ball_events
    ADD CONSTRAINT ball_events_innings_number_check
    CHECK (innings_number BETWEEN 1 AND 4);

ALTER TABLE ball_events
    ADD COLUMN batter_player_id UUID REFERENCES players(id),
    ADD COLUMN non_striker_player_id UUID REFERENCES players(id),
    ADD COLUMN bowler_player_id UUID REFERENCES players(id),
    ADD COLUMN dismissed_player_id UUID REFERENCES players(id),
    ADD COLUMN fielder_names VARCHAR(255),
    ADD COLUMN wides_runs INTEGER NOT NULL DEFAULT 0 CHECK (wides_runs >= 0),
    ADD COLUMN noballs_runs INTEGER NOT NULL DEFAULT 0 CHECK (noballs_runs >= 0),
    ADD COLUMN byes_runs INTEGER NOT NULL DEFAULT 0 CHECK (byes_runs >= 0),
    ADD COLUMN legbyes_runs INTEGER NOT NULL DEFAULT 0 CHECK (legbyes_runs >= 0),
    ADD COLUMN penalty_runs INTEGER NOT NULL DEFAULT 0 CHECK (penalty_runs >= 0);

CREATE INDEX idx_ball_events_batter_bowler ON ball_events (batter, bowler);
CREATE INDEX idx_ball_events_player_ids ON ball_events (batter_player_id, bowler_player_id);
CREATE INDEX idx_ball_events_bowler ON ball_events (bowler);
CREATE INDEX idx_ball_events_match_innings_over ON ball_events (match_id, innings_number, over_number);

-- Derived per-match batter-vs-bowler matchup rollup (kept in sync with canonical matches)
CREATE TABLE player_matchup_stats (
    id UUID PRIMARY KEY,
    match_id UUID NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    innings_number INTEGER NOT NULL CHECK (innings_number BETWEEN 1 AND 4),
    batter_player_id UUID REFERENCES players(id),
    bowler_player_id UUID REFERENCES players(id),
    batter_name VARCHAR(120) NOT NULL,
    bowler_name VARCHAR(120) NOT NULL,
    batter_runs INTEGER NOT NULL DEFAULT 0,
    legal_balls INTEGER NOT NULL DEFAULT 0,
    balls_faced INTEGER NOT NULL DEFAULT 0,
    dot_balls INTEGER NOT NULL DEFAULT 0,
    fours INTEGER NOT NULL DEFAULT 0,
    sixes INTEGER NOT NULL DEFAULT 0,
    dismissals INTEGER NOT NULL DEFAULT 0,
    non_bowler_dismissals INTEGER NOT NULL DEFAULT 0,
    dismissal_types_json TEXT NOT NULL DEFAULT '{}',
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_matchup_match_inn_pair UNIQUE (match_id, innings_number, batter_name, bowler_name)
);

CREATE INDEX idx_matchup_batter_bowler ON player_matchup_stats (batter_name, bowler_name);
CREATE INDEX idx_matchup_player_ids ON player_matchup_stats (batter_player_id, bowler_player_id);
CREATE INDEX idx_matchup_match_id ON player_matchup_stats (match_id);

-- Structured historical tactical decision events extracted from canonical archived matches
CREATE TABLE historical_tactical_events (
    id UUID PRIMARY KEY,
    match_id UUID NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    format VARCHAR(16) NOT NULL,
    competition VARCHAR(200),
    season VARCHAR(32),
    match_date DATE,
    innings_number INTEGER NOT NULL CHECK (innings_number BETWEEN 1 AND 4),
    over_number INTEGER NOT NULL CHECK (over_number >= 0),
    batting_team VARCHAR(120) NOT NULL,
    bowling_team VARCHAR(120) NOT NULL,
    pre_runs INTEGER NOT NULL,
    pre_wickets INTEGER NOT NULL,
    legal_balls_elapsed INTEGER NOT NULL,
    overs_remaining DOUBLE PRECISION,
    target_runs INTEGER,
    runs_required INTEGER,
    required_run_rate DOUBLE PRECISION,
    match_phase VARCHAR(32) NOT NULL,
    decision_category VARCHAR(48) NOT NULL,
    bowler_chosen VARCHAR(120) NOT NULL,
    bowler_overs_prior DOUBLE PRECISION NOT NULL DEFAULT 0,
    bowler_economy_prior DOUBLE PRECISION,
    striker_name VARCHAR(120) NOT NULL,
    non_striker_name VARCHAR(120) NOT NULL,
    available_bowlers_json TEXT NOT NULL DEFAULT '[]',
    subsequent_allocation_json TEXT NOT NULL DEFAULT '[]',
    pre_window_summary VARCHAR(255),
    over_runs_conceded INTEGER NOT NULL DEFAULT 0,
    over_wickets_taken INTEGER NOT NULL DEFAULT 0,
    post_window_runs INTEGER NOT NULL DEFAULT 0,
    post_window_wickets INTEGER NOT NULL DEFAULT 0,
    chasing_won BOOLEAN,
    final_result VARCHAR(255),
    evidence_summary TEXT NOT NULL,
    missing_data_notes TEXT NOT NULL,
    confidence VARCHAR(16) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_tactical_match_inn_over UNIQUE (match_id, innings_number, over_number)
);

CREATE INDEX idx_tactical_format_inn_phase ON historical_tactical_events (format, innings_number, match_phase);
CREATE INDEX idx_tactical_match_id ON historical_tactical_events (match_id);
CREATE INDEX idx_tactical_category ON historical_tactical_events (decision_category);
