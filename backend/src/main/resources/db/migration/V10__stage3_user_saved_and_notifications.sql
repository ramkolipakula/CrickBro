-- Phase 14: Persistent saved matches, saved/followed players, and user notifications.
-- Additive migration only; V1-V9 remain completely untouched.

CREATE TABLE IF NOT EXISTS saved_matches (
    id UUID PRIMARY KEY,
    owner_user_id UUID NOT NULL REFERENCES user_profiles(id) ON DELETE CASCADE,
    match_id VARCHAR(120) NOT NULL,
    match_source VARCHAR(32) NOT NULL,
    title VARCHAR(200),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_saved_matches_owner_match UNIQUE (owner_user_id, match_id, match_source)
);

CREATE INDEX IF NOT EXISTS idx_saved_matches_owner_created
    ON saved_matches (owner_user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS saved_players (
    id UUID PRIMARY KEY,
    owner_user_id UUID NOT NULL REFERENCES user_profiles(id) ON DELETE CASCADE,
    player_name VARCHAR(160) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_saved_players_owner_name UNIQUE (owner_user_id, player_name)
);

CREATE INDEX IF NOT EXISTS idx_saved_players_owner_created
    ON saved_players (owner_user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS user_notifications (
    id UUID PRIMARY KEY,
    owner_user_id UUID NOT NULL REFERENCES user_profiles(id) ON DELETE CASCADE,
    title VARCHAR(200) NOT NULL,
    body TEXT NOT NULL,
    category VARCHAR(64) NOT NULL,
    match_id VARCHAR(120),
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_user_notifications_owner_read_created
    ON user_notifications (owner_user_id, is_read, created_at DESC);

DO $$
DECLARE
    target_schema TEXT := current_schema();
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_app') THEN
        EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON %I.saved_matches TO crickbro_app', target_schema);
        EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON %I.saved_players TO crickbro_app', target_schema);
        EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON %I.user_notifications TO crickbro_app', target_schema);
    END IF;
END
$$;

ALTER TABLE saved_matches ENABLE ROW LEVEL SECURITY;
ALTER TABLE saved_matches FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_saved_matches_owner ON saved_matches;
CREATE POLICY p_saved_matches_owner ON saved_matches
    FOR ALL
    USING (current_app_user_id() IS NOT NULL AND owner_user_id = current_app_user_id())
    WITH CHECK (current_app_user_id() IS NOT NULL AND owner_user_id = current_app_user_id());

ALTER TABLE saved_players ENABLE ROW LEVEL SECURITY;
ALTER TABLE saved_players FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_saved_players_owner ON saved_players;
CREATE POLICY p_saved_players_owner ON saved_players
    FOR ALL
    USING (current_app_user_id() IS NOT NULL AND owner_user_id = current_app_user_id())
    WITH CHECK (current_app_user_id() IS NOT NULL AND owner_user_id = current_app_user_id());

ALTER TABLE user_notifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_notifications FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_user_notifications_owner ON user_notifications;
CREATE POLICY p_user_notifications_owner ON user_notifications
    FOR ALL
    USING (current_app_user_id() IS NOT NULL AND owner_user_id = current_app_user_id())
    WITH CHECK (current_app_user_id() IS NOT NULL AND owner_user_id = current_app_user_id());
