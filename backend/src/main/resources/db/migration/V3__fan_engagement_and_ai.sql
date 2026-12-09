-- Phase 2/3/4 Additive Schema: Reels, Grounded AI Companion, Fan Connect Reports & User Preferences

CREATE TABLE reels (
    id UUID PRIMARY KEY,
    creator_name VARCHAR(120) NOT NULL,
    creator_handle VARCHAR(80) NOT NULL,
    creator_initials VARCHAR(8) NOT NULL,
    creator_bio VARCHAR(255) NOT NULL DEFAULT '',
    creator_followers INTEGER NOT NULL DEFAULT 0,
    title VARCHAR(180) NOT NULL,
    caption TEXT NOT NULL,
    match_tag VARCHAR(120) NOT NULL,
    category VARCHAR(48) NOT NULL,
    duration_seconds INTEGER NOT NULL DEFAULT 18,
    thumbnail_key VARCHAR(80) NOT NULL DEFAULT 'action_bat',
    likes_count INTEGER NOT NULL DEFAULT 0,
    comments_count INTEGER NOT NULL DEFAULT 0,
    shares_count INTEGER NOT NULL DEFAULT 0,
    views_count INTEGER NOT NULL DEFAULT 0,
    following_creator BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_reels_category ON reels (category);
CREATE INDEX idx_reels_creator_handle ON reels (creator_handle);

CREATE TABLE reel_comments (
    id UUID PRIMARY KEY,
    reel_id UUID NOT NULL REFERENCES reels(id) ON DELETE CASCADE,
    author_name VARCHAR(120) NOT NULL,
    body TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_reel_comments_reel_id ON reel_comments (reel_id, created_at DESC);

CREATE TABLE reel_user_states (
    id UUID PRIMARY KEY,
    reel_id UUID NOT NULL REFERENCES reels(id) ON DELETE CASCADE,
    client_id VARCHAR(120) NOT NULL,
    liked BOOLEAN NOT NULL DEFAULT FALSE,
    saved BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_reel_user_state UNIQUE (reel_id, client_id)
);

CREATE TABLE ai_conversations (
    id UUID PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    match_id VARCHAR(120),
    match_source VARCHAR(24),
    player_context VARCHAR(120),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE ai_messages (
    id UUID PRIMARY KEY,
    conversation_id UUID NOT NULL REFERENCES ai_conversations(id) ON DELETE CASCADE,
    role VARCHAR(24) NOT NULL,
    headline VARCHAR(200),
    content TEXT NOT NULL,
    key_factor VARCHAR(255),
    evidence_bullets_json TEXT NOT NULL DEFAULT '[]',
    response_mode VARCHAR(32) NOT NULL DEFAULT 'GROUNDED_ENGINE',
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_ai_messages_conv ON ai_messages (conversation_id, created_at ASC);

CREATE TABLE fan_connect_reports (
    id UUID PRIMARY KEY,
    session_id VARCHAR(120) NOT NULL,
    report_type VARCHAR(24) NOT NULL DEFAULT 'REPORT',
    reason VARCHAR(120) NOT NULL,
    details TEXT,
    peer_alias VARCHAR(80),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE user_preferences (
    client_id VARCHAR(120) PRIMARY KEY,
    display_name VARCHAR(120) NOT NULL DEFAULT 'Arjun Kapoor',
    email VARCHAR(160) NOT NULL DEFAULT 'arjun.k@email.com',
    favorite_teams_json TEXT NOT NULL DEFAULT '["India"]',
    favorite_players_json TEXT NOT NULL DEFAULT '["Virat Kohli"]',
    notifications_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    streaming_quality VARCHAR(32) NOT NULL DEFAULT 'Auto HD',
    data_saver BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL
);
