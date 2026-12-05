CREATE TABLE matches (
    id UUID PRIMARY KEY,
    team_a VARCHAR(120) NOT NULL,
    team_b VARCHAR(120) NOT NULL,
    batting_first_team VARCHAR(120) NOT NULL,
    venue VARCHAR(200),
    match_date DATE,
    overs_per_innings INTEGER NOT NULL DEFAULT 20 CHECK (overs_per_innings BETWEEN 1 AND 50),
    source VARCHAR(32) NOT NULL DEFAULT 'MANUAL',
    external_match_id VARCHAR(120),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE innings (
    id UUID PRIMARY KEY,
    match_id UUID NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    innings_number INTEGER NOT NULL CHECK (innings_number IN (1, 2)),
    batting_team VARCHAR(120) NOT NULL,
    bowling_team VARCHAR(120) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_innings_match_number UNIQUE (match_id, innings_number)
);

CREATE INDEX idx_innings_match_id ON innings (match_id);

CREATE TABLE ball_events (
    id UUID PRIMARY KEY,
    idempotency_key VARCHAR(160) NOT NULL,
    match_id UUID NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    innings_number INTEGER NOT NULL CHECK (innings_number IN (1, 2)),
    event_sequence INTEGER NOT NULL CHECK (event_sequence >= 1),
    over_number INTEGER NOT NULL CHECK (over_number >= 0),
    ball_number INTEGER NOT NULL CHECK (ball_number >= 1),
    batter VARCHAR(120) NOT NULL,
    non_striker VARCHAR(120) NOT NULL,
    bowler VARCHAR(120) NOT NULL,
    batter_runs INTEGER NOT NULL CHECK (batter_runs BETWEEN 0 AND 6),
    extras INTEGER NOT NULL CHECK (extras >= 0),
    extra_type VARCHAR(24) NOT NULL,
    total_runs INTEGER NOT NULL CHECK (total_runs >= 0),
    legal_delivery BOOLEAN NOT NULL,
    wicket BOOLEAN NOT NULL,
    dismissal_type VARCHAR(32),
    dismissed_batter VARCHAR(120),
    next_batter VARCHAR(120),
    event_timestamp TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_ball_events_match_idempotency UNIQUE (match_id, idempotency_key),
    CONSTRAINT uq_ball_events_match_innings_seq UNIQUE (match_id, innings_number, event_sequence)
);

CREATE INDEX idx_ball_events_match_id ON ball_events (match_id);
CREATE INDEX idx_ball_events_innings ON ball_events (match_id, innings_number);
CREATE INDEX idx_ball_events_sequence ON ball_events (match_id, innings_number, event_sequence);

CREATE TABLE replay_sessions (
    id UUID PRIMARY KEY,
    match_id UUID NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    status VARCHAR(32) NOT NULL,
    mode VARCHAR(32) NOT NULL,
    speed_ms INTEGER NOT NULL DEFAULT 300 CHECK (speed_ms >= 0),
    current_position INTEGER NOT NULL DEFAULT 0 CHECK (current_position >= 0),
    total_events INTEGER NOT NULL DEFAULT 0 CHECK (total_events >= 0),
    source_name VARCHAR(255),
    payload_json TEXT NOT NULL,
    error_message TEXT,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_replay_sessions_match_id ON replay_sessions (match_id);
