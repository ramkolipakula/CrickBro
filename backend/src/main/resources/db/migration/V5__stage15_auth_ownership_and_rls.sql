-- Stage 1.5.2: Unified JWT sub identity, per-user ownership, private match visibility,
-- PostgREST schema lockdown, and PostgreSQL FORCE ROW LEVEL SECURITY.
-- Additive migration only; V1-V4 remain completely untouched.

CREATE TABLE IF NOT EXISTS user_profiles (
    id UUID PRIMARY KEY,
    email VARCHAR(200),
    display_name VARCHAR(120),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE IF NOT EXISTS creator_follows (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES user_profiles(id) ON DELETE CASCADE,
    creator_handle VARCHAR(80) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_creator_follows_user_handle UNIQUE (user_id, creator_handle)
);

CREATE INDEX IF NOT EXISTS idx_creator_follows_user_id ON creator_follows (user_id);

ALTER TABLE user_preferences
    ADD COLUMN IF NOT EXISTS owner_user_id UUID REFERENCES user_profiles(id) ON DELETE CASCADE;

CREATE UNIQUE INDEX IF NOT EXISTS uq_user_preferences_owner_user_id
    ON user_preferences (owner_user_id)
    WHERE owner_user_id IS NOT NULL;

ALTER TABLE reel_user_states
    ADD COLUMN IF NOT EXISTS owner_user_id UUID REFERENCES user_profiles(id) ON DELETE CASCADE;

CREATE UNIQUE INDEX IF NOT EXISTS uq_reel_user_states_reel_owner
    ON reel_user_states (reel_id, owner_user_id)
    WHERE owner_user_id IS NOT NULL;

ALTER TABLE ai_conversations
    ADD COLUMN IF NOT EXISTS owner_user_id UUID REFERENCES user_profiles(id) ON DELETE CASCADE;

CREATE INDEX IF NOT EXISTS idx_ai_conversations_owner_user_id
    ON ai_conversations (owner_user_id);

ALTER TABLE fan_connect_reports
    ADD COLUMN IF NOT EXISTS reporter_user_id UUID REFERENCES user_profiles(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_fan_connect_reports_reporter
    ON fan_connect_reports (reporter_user_id);

ALTER TABLE reels
    ADD COLUMN IF NOT EXISTS owner_user_id UUID REFERENCES user_profiles(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_reels_owner_user_id
    ON reels (owner_user_id);

ALTER TABLE matches
    ADD COLUMN IF NOT EXISTS created_by_user_id UUID REFERENCES user_profiles(id) ON DELETE SET NULL;

ALTER TABLE matches
    ADD COLUMN IF NOT EXISTS visibility VARCHAR(16) NOT NULL DEFAULT 'PRIVATE'
    CHECK (visibility IN ('PUBLIC', 'PRIVATE'));

-- Pre-V5 matches remain publicly readable; all new user-created matches & replay imports default to PRIVATE.
UPDATE matches
SET visibility = 'PUBLIC'
WHERE created_by_user_id IS NULL;

CREATE INDEX IF NOT EXISTS idx_matches_visibility_owner
    ON matches (visibility, created_by_user_id);

CREATE OR REPLACE FUNCTION current_app_user_id()
RETURNS UUID
LANGUAGE sql
STABLE
AS $$
    SELECT NULLIF(current_setting('app.current_user_id', true), '')::uuid
$$;

-- Lock down direct PostgREST / public role access and grant minimum DML to pre-provisioned crickbro_app.
DO $$
DECLARE
    target_schema TEXT := current_schema();
BEGIN
    EXECUTE format('REVOKE ALL ON SCHEMA %I FROM PUBLIC', target_schema);
    EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA %I FROM PUBLIC', target_schema);
    EXECUTE format('REVOKE ALL ON ALL SEQUENCES IN SCHEMA %I FROM PUBLIC', target_schema);

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        EXECUTE format('REVOKE ALL ON SCHEMA %I FROM anon', target_schema);
        EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA %I FROM anon', target_schema);
        EXECUTE format('REVOKE ALL ON ALL SEQUENCES IN SCHEMA %I FROM anon', target_schema);
    END IF;

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        EXECUTE format('REVOKE ALL ON SCHEMA %I FROM authenticated', target_schema);
        EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA %I FROM authenticated', target_schema);
        EXECUTE format('REVOKE ALL ON ALL SEQUENCES IN SCHEMA %I FROM authenticated', target_schema);
    END IF;

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_app') THEN
        EXECUTE format('GRANT USAGE ON SCHEMA %I TO crickbro_app', target_schema);
        EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA %I TO crickbro_app', target_schema);
        EXECUTE format('GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA %I TO crickbro_app', target_schema);
        EXECUTE format('GRANT EXECUTE ON FUNCTION %I.current_app_user_id() TO crickbro_app', target_schema);
    END IF;
END
$$;

-- Enforce RLS (including table owner & FORCE ROW LEVEL SECURITY) on user-owned & private-match tables.
ALTER TABLE user_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_profiles FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_user_profiles_owner ON user_profiles;
CREATE POLICY p_user_profiles_owner ON user_profiles
    USING (current_app_user_id() IS NOT NULL AND id = current_app_user_id())
    WITH CHECK (current_app_user_id() IS NOT NULL AND id = current_app_user_id());

ALTER TABLE creator_follows ENABLE ROW LEVEL SECURITY;
ALTER TABLE creator_follows FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_creator_follows_owner ON creator_follows;
CREATE POLICY p_creator_follows_owner ON creator_follows
    USING (current_app_user_id() IS NOT NULL AND user_id = current_app_user_id())
    WITH CHECK (current_app_user_id() IS NOT NULL AND user_id = current_app_user_id());

ALTER TABLE user_preferences ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_preferences FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_user_preferences_owner ON user_preferences;
CREATE POLICY p_user_preferences_owner ON user_preferences
    USING (current_app_user_id() IS NOT NULL AND owner_user_id IS NOT NULL AND owner_user_id = current_app_user_id())
    WITH CHECK (current_app_user_id() IS NOT NULL AND owner_user_id IS NOT NULL AND owner_user_id = current_app_user_id());

ALTER TABLE ai_conversations ENABLE ROW LEVEL SECURITY;
ALTER TABLE ai_conversations FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_ai_conversations_owner ON ai_conversations;
CREATE POLICY p_ai_conversations_owner ON ai_conversations
    USING (current_app_user_id() IS NOT NULL AND owner_user_id IS NOT NULL AND owner_user_id = current_app_user_id())
    WITH CHECK (current_app_user_id() IS NOT NULL AND owner_user_id IS NOT NULL AND owner_user_id = current_app_user_id());

ALTER TABLE ai_messages ENABLE ROW LEVEL SECURITY;
ALTER TABLE ai_messages FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_ai_messages_owner ON ai_messages;
CREATE POLICY p_ai_messages_owner ON ai_messages
    USING (
        current_app_user_id() IS NOT NULL
        AND EXISTS (
            SELECT 1 FROM ai_conversations c
            WHERE c.id = conversation_id
              AND c.owner_user_id IS NOT NULL
              AND c.owner_user_id = current_app_user_id()
        )
    )
    WITH CHECK (
        current_app_user_id() IS NOT NULL
        AND EXISTS (
            SELECT 1 FROM ai_conversations c
            WHERE c.id = conversation_id
              AND c.owner_user_id IS NOT NULL
              AND c.owner_user_id = current_app_user_id()
        )
    );

ALTER TABLE reel_user_states ENABLE ROW LEVEL SECURITY;
ALTER TABLE reel_user_states FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_reel_user_states_owner ON reel_user_states;
CREATE POLICY p_reel_user_states_owner ON reel_user_states
    USING (current_app_user_id() IS NOT NULL AND owner_user_id IS NOT NULL AND owner_user_id = current_app_user_id())
    WITH CHECK (current_app_user_id() IS NOT NULL AND owner_user_id IS NOT NULL AND owner_user_id = current_app_user_id());

ALTER TABLE fan_connect_reports ENABLE ROW LEVEL SECURITY;
ALTER TABLE fan_connect_reports FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_fan_connect_reports_owner ON fan_connect_reports;
CREATE POLICY p_fan_connect_reports_owner ON fan_connect_reports
    USING (current_app_user_id() IS NOT NULL AND reporter_user_id IS NOT NULL AND reporter_user_id = current_app_user_id())
    WITH CHECK (current_app_user_id() IS NOT NULL AND reporter_user_id IS NOT NULL AND reporter_user_id = current_app_user_id());

ALTER TABLE reels ENABLE ROW LEVEL SECURITY;
ALTER TABLE reels FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_reels_public_read ON reels;
CREATE POLICY p_reels_public_read ON reels
    FOR SELECT
    USING (true);
DROP POLICY IF EXISTS p_reels_owner_write ON reels;
CREATE POLICY p_reels_owner_write ON reels
    FOR INSERT
    WITH CHECK (current_app_user_id() IS NOT NULL AND owner_user_id IS NOT NULL AND owner_user_id = current_app_user_id());
DROP POLICY IF EXISTS p_reels_owner_update ON reels;
CREATE POLICY p_reels_owner_update ON reels
    FOR UPDATE
    USING (current_app_user_id() IS NOT NULL AND owner_user_id IS NOT NULL AND owner_user_id = current_app_user_id())
    WITH CHECK (current_app_user_id() IS NOT NULL AND owner_user_id IS NOT NULL AND owner_user_id = current_app_user_id());
DROP POLICY IF EXISTS p_reels_owner_delete ON reels;
CREATE POLICY p_reels_owner_delete ON reels
    FOR DELETE
    USING (current_app_user_id() IS NOT NULL AND owner_user_id IS NOT NULL AND owner_user_id = current_app_user_id());

ALTER TABLE matches ENABLE ROW LEVEL SECURITY;
ALTER TABLE matches FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_matches_read ON matches;
CREATE POLICY p_matches_read ON matches
    FOR SELECT
    USING (
        canonical_archive = true
        OR visibility = 'PUBLIC'
        OR (current_app_user_id() IS NOT NULL AND created_by_user_id = current_app_user_id())
    );
DROP POLICY IF EXISTS p_matches_insert ON matches;
CREATE POLICY p_matches_insert ON matches
    FOR INSERT
    WITH CHECK (current_app_user_id() IS NOT NULL AND created_by_user_id = current_app_user_id());
DROP POLICY IF EXISTS p_matches_update ON matches;
CREATE POLICY p_matches_update ON matches
    FOR UPDATE
    USING (current_app_user_id() IS NOT NULL AND created_by_user_id = current_app_user_id())
    WITH CHECK (current_app_user_id() IS NOT NULL AND created_by_user_id = current_app_user_id());
DROP POLICY IF EXISTS p_matches_delete ON matches;
CREATE POLICY p_matches_delete ON matches
    FOR DELETE
    USING (current_app_user_id() IS NOT NULL AND created_by_user_id = current_app_user_id());

ALTER TABLE innings ENABLE ROW LEVEL SECURITY;
ALTER TABLE innings FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_innings_read ON innings;
CREATE POLICY p_innings_read ON innings
    FOR SELECT
    USING (
        EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = match_id
              AND (
                  m.canonical_archive = true
                  OR m.visibility = 'PUBLIC'
                  OR (current_app_user_id() IS NOT NULL AND m.created_by_user_id = current_app_user_id())
              )
        )
    );
DROP POLICY IF EXISTS p_innings_write ON innings;
CREATE POLICY p_innings_write ON innings
    FOR ALL
    USING (
        current_app_user_id() IS NOT NULL
        AND EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = match_id AND m.created_by_user_id = current_app_user_id()
        )
    )
    WITH CHECK (
        current_app_user_id() IS NOT NULL
        AND EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = match_id AND m.created_by_user_id = current_app_user_id()
        )
    );

ALTER TABLE ball_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE ball_events FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_ball_events_read ON ball_events;
CREATE POLICY p_ball_events_read ON ball_events
    FOR SELECT
    USING (
        EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = match_id
              AND (
                  m.canonical_archive = true
                  OR m.visibility = 'PUBLIC'
                  OR (current_app_user_id() IS NOT NULL AND m.created_by_user_id = current_app_user_id())
              )
        )
    );
DROP POLICY IF EXISTS p_ball_events_write ON ball_events;
CREATE POLICY p_ball_events_write ON ball_events
    FOR ALL
    USING (
        current_app_user_id() IS NOT NULL
        AND EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = match_id AND m.created_by_user_id = current_app_user_id()
        )
    )
    WITH CHECK (
        current_app_user_id() IS NOT NULL
        AND EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = match_id AND m.created_by_user_id = current_app_user_id()
        )
    );

ALTER TABLE replay_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE replay_sessions FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_replay_sessions_read ON replay_sessions;
CREATE POLICY p_replay_sessions_read ON replay_sessions
    FOR SELECT
    USING (
        EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = match_id
              AND (
                  m.canonical_archive = true
                  OR m.visibility = 'PUBLIC'
                  OR (current_app_user_id() IS NOT NULL AND m.created_by_user_id = current_app_user_id())
              )
        )
    );
DROP POLICY IF EXISTS p_replay_sessions_write ON replay_sessions;
CREATE POLICY p_replay_sessions_write ON replay_sessions
    FOR ALL
    USING (
        current_app_user_id() IS NOT NULL
        AND EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = match_id AND m.created_by_user_id = current_app_user_id()
        )
    )
    WITH CHECK (
        current_app_user_id() IS NOT NULL
        AND EXISTS (
            SELECT 1 FROM matches m
            WHERE m.id = match_id AND m.created_by_user_id = current_app_user_id()
        )
    );
