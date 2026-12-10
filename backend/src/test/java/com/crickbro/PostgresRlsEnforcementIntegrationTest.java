package com.crickbro;

import com.crickbro.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class PostgresRlsEnforcementIntegrationTest extends PostgresIntegrationTestSupport {

    private Connection openAppConnection() throws SQLException {
        String url = jdbcUrl();
        int qIdx = url.indexOf('?');
        String baseUrl = qIdx >= 0 ? url.substring(0, qIdx) : url;
        return DriverManager.getConnection(baseUrl, APP_ROLE_USERNAME, APP_ROLE_PASSWORD);
    }

    private void setLocalUser(Connection conn, UUID userId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT set_config('app.current_user_id', ?, true)")) {
            ps.setString(1, userId != null ? userId.toString() : "");
            ps.execute();
        }
    }

    private int queryInt(Connection conn, String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) {
                ps.setObject(i + 1, args[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                return rs.getInt(1);
            }
        }
    }

    private long queryLong(Connection conn, String sql) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            assertThat(rs.next()).isTrue();
            return rs.getLong(1);
        }
    }

    private String queryString(Connection conn, String sql) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            assertThat(rs.next()).isTrue();
            return rs.getString(1);
        }
    }

    @Test
    void crickbroAppRoleIsNonSuperuserNoBypassRlsAndCannotRunDdl() throws Exception {
        try (Connection conn = openAppConnection()) {
            String currentUser = queryString(conn, "SELECT current_user");
            assertThat(currentUser).isEqualTo("crickbro_app");

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT rolsuper, rolbypassrls FROM pg_roles WHERE rolname = 'crickbro_app'");
                 ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getBoolean("rolsuper")).isFalse();
                assertThat(rs.getBoolean("rolbypassrls")).isFalse();
            }

            String tableOwner = queryString(conn,
                    "SELECT tableowner FROM pg_tables WHERE schemaname = 'public' AND tablename = 'user_profiles'");
            assertThat(tableOwner).isNotEqualTo("crickbro_app");

            try (Statement stmt = conn.createStatement()) {
                assertThatThrownBy(() -> stmt.execute("ALTER TABLE user_profiles ADD COLUMN bad_col TEXT"))
                        .isInstanceOf(SQLException.class)
                        .satisfies(ex -> assertThat(((SQLException) ex).getSQLState()).isEqualTo("42501"));
            }

            // Confirm FORCE ROW LEVEL SECURITY on user-owned + private match tables, and false on shared canonical tables
            for (String rlsTable : List.of(
                    "user_profiles", "creator_follows", "user_preferences", "ai_conversations",
                    "ai_messages", "reel_user_states", "fan_connect_reports", "reels",
                    "matches", "innings", "ball_events", "replay_sessions"
            )) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT relrowsecurity, relforcerowsecurity FROM pg_class WHERE relname = ?")) {
                    ps.setString(1, rlsTable);
                    try (ResultSet rs = ps.executeQuery()) {
                        assertThat(rs.next()).as("table %s", rlsTable).isTrue();
                        assertThat(rs.getBoolean("relrowsecurity")).as("relrowsecurity on %s", rlsTable).isTrue();
                        assertThat(rs.getBoolean("relforcerowsecurity")).as("relforcerowsecurity on %s", rlsTable).isTrue();
                    }
                }
            }

            for (String sharedTable : List.of(
                    "players", "player_aliases", "player_matchup_stats", "historical_tactical_events"
            )) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT relrowsecurity FROM pg_class WHERE relname = ?")) {
                    ps.setString(1, sharedTable);
                    try (ResultSet rs = ps.executeQuery()) {
                        assertThat(rs.next()).as("shared table %s", sharedTable).isTrue();
                        assertThat(rs.getBoolean("relrowsecurity")).as("relrowsecurity on %s", sharedTable).isFalse();
                    }
                }
            }
        }
    }

    @Test
    void enforcesUserIsolationAnonymousBoundsChildTablesAndCommitRollbackResetUnderCrickbroApp() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        UUID convA = UUID.randomUUID();
        UUID convB = UUID.randomUUID();
        UUID msgB = UUID.randomUUID();
        UUID privateMatchB = UUID.randomUUID();
        UUID publicMatch = UUID.randomUUID();
        UUID canonicalMatch = UUID.randomUUID();
        UUID privateInningsB = UUID.randomUUID();
        UUID privateBallB = UUID.randomUUID();
        UUID privateReplayB = UUID.randomUUID();
        UUID publicInnings = UUID.randomUUID();
        UUID reelB = UUID.randomUUID();
        UUID demoReel = UUID.randomUUID();
        UUID followA = UUID.randomUUID();
        UUID followB = UUID.randomUUID();
        UUID reportB = UUID.randomUUID();

        try (Connection conn = openAppConnection()) {
            conn.setAutoCommit(false);

            // Seed User A rows as User A
            setLocalUser(conn, userA);
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO user_profiles (id, email, display_name, created_at, updated_at) VALUES (?, 'a@test.com', 'User A', now(), now())")) {
                ps.setObject(1, userA);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO user_preferences (client_id, owner_user_id, display_name, email, favorite_teams_json, favorite_players_json, notifications_enabled, streaming_quality, data_saver, updated_at) " +
                            "VALUES (?, ?, 'User A', 'a@test.com', '[]', '[]', true, 'Auto', false, now())")) {
                ps.setString(1, "pref-" + userA);
                ps.setObject(2, userA);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO creator_follows (id, user_id, creator_handle, created_at) VALUES (?, ?, '@analyst', now())")) {
                ps.setObject(1, followA);
                ps.setObject(2, userA);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO ai_conversations (id, owner_user_id, title, created_at, updated_at) VALUES (?, ?, 'A Chat', now(), now())")) {
                ps.setObject(1, convA);
                ps.setObject(2, userA);
                ps.executeUpdate();
            }
            conn.commit();

            // Seed User B rows + Private Match B + child tables + Public Match as User B
            setLocalUser(conn, userB);
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO user_profiles (id, email, display_name, created_at, updated_at) VALUES (?, 'b@test.com', 'User B', now(), now())")) {
                ps.setObject(1, userB);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO creator_follows (id, user_id, creator_handle, created_at) VALUES (?, ?, '@coach', now())")) {
                ps.setObject(1, followB);
                ps.setObject(2, userB);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO ai_conversations (id, owner_user_id, title, created_at, updated_at) VALUES (?, ?, 'B Secret Chat', now(), now())")) {
                ps.setObject(1, convB);
                ps.setObject(2, userB);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO ai_messages (id, conversation_id, role, content, evidence_bullets_json, created_at) VALUES (?, ?, 'USER', 'B secret prompt', '[]', now())")) {
                ps.setObject(1, msgB);
                ps.setObject(2, convB);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO fan_connect_reports (id, reporter_user_id, session_id, report_type, reason, created_at) VALUES (?, ?, 's-b', 'ABUSE', 'spam', now())")) {
                ps.setObject(1, reportB);
                ps.setObject(2, userB);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO reels (id, owner_user_id, creator_name, creator_handle, creator_initials, creator_bio, creator_followers, title, caption, match_tag, category, duration_seconds, thumbnail_key, likes_count, comments_count, shares_count, views_count, following_creator, created_at) " +
                            "VALUES (?, ?, 'User B', '@userb', 'UB', 'bio', 10, 'Reel B', 'Cap B', 'T20', 'Tactics', 30, 'thumb', 0, 0, 0, 0, false, now())")) {
                ps.setObject(1, reelB);
                ps.setObject(2, userB);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO matches (id, created_by_user_id, visibility, team_a, team_b, batting_first_team, format, outcome_type, source, canonical_archive, created_at, updated_at) " +
                            "VALUES (?, ?, 'PRIVATE', 'Private A', 'Private B', 'Private A', 'T20', 'IN_PROGRESS', 'MANUAL', false, now(), now())")) {
                ps.setObject(1, privateMatchB);
                ps.setObject(2, userB);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO innings (id, match_id, innings_number, batting_team, bowling_team, created_at) VALUES (?, ?, 1, 'Private A', 'Private B', now())")) {
                ps.setObject(1, privateInningsB);
                ps.setObject(2, privateMatchB);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO ball_events (id, idempotency_key, match_id, innings_number, event_sequence, over_number, ball_number, batter, non_striker, bowler, batter_runs, extras, extra_type, total_runs, legal_delivery, wicket, event_timestamp, created_at) " +
                            "VALUES (?, 'priv-b-1', ?, 1, 1, 0, 1, 'Bat', 'Non', 'Bowl', 4, 0, 'NONE', 4, true, false, now(), now())")) {
                ps.setObject(1, privateBallB);
                ps.setObject(2, privateMatchB);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO replay_sessions (id, match_id, mode, status, speed_ms, current_position, total_events, payload_json, created_at, updated_at) " +
                            "VALUES (?, ?, 'STEP', 'READY', 0, 0, 1, '{}', now(), now())")) {
                ps.setObject(1, privateReplayB);
                ps.setObject(2, privateMatchB);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO matches (id, created_by_user_id, visibility, team_a, team_b, batting_first_team, format, outcome_type, source, canonical_archive, created_at, updated_at) " +
                            "VALUES (?, ?, 'PUBLIC', 'Public A', 'Public B', 'Public A', 'T20', 'IN_PROGRESS', 'MANUAL', false, now(), now())")) {
                ps.setObject(1, publicMatch);
                ps.setObject(2, userB);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO innings (id, match_id, innings_number, batting_team, bowling_team, created_at) VALUES (?, ?, 1, 'Public A', 'Public B', now())")) {
                ps.setObject(1, publicInnings);
                ps.setObject(2, publicMatch);
                ps.executeUpdate();
            }
            conn.commit();

            // 1. User A isolation + child-table indirect denial
            setLocalUser(conn, userA);
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM user_profiles WHERE id = ?", userA)).isEqualTo(1);
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM user_profiles WHERE id = ?", userB)).isZero();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM creator_follows WHERE id = ?", followA)).isEqualTo(1);
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM creator_follows WHERE id = ?", followB)).isZero();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM ai_conversations WHERE id = ?", convB)).isZero();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM ai_messages WHERE id = ?", msgB)).isZero();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM fan_connect_reports WHERE id = ?", reportB)).isZero();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM matches WHERE id = ?", privateMatchB)).isZero();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM innings WHERE id = ?", privateInningsB)).isZero();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM ball_events WHERE id = ?", privateBallB)).isZero();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM replay_sessions WHERE id = ?", privateReplayB)).isZero();
            // User A CAN read User B's PUBLIC match + PUBLIC innings + reels
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM matches WHERE id = ?", publicMatch)).isEqualTo(1);
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM innings WHERE id = ?", publicInnings)).isEqualTo(1);
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM reels WHERE id = ?", reelB)).isEqualTo(1);

            // Attempt unauthorized writes as User A into User B's child rows & private match -> SQLSTATE 42501
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO ai_messages (id, conversation_id, role, content, evidence_bullets_json, created_at) VALUES (?, ?, 'USER', 'forged', '[]', now())")) {
                ps.setObject(1, UUID.randomUUID());
                ps.setObject(2, convB);
                assertThatThrownBy(ps::executeUpdate)
                        .isInstanceOf(SQLException.class)
                        .satisfies(ex -> assertThat(((SQLException) ex).getSQLState()).isEqualTo("42501"));
            }
            conn.rollback();

            setLocalUser(conn, userA);
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO ball_events (id, idempotency_key, match_id, innings_number, event_sequence, over_number, ball_number, batter, non_striker, bowler, batter_runs, extras, extra_type, total_runs, legal_delivery, wicket, event_timestamp, created_at) " +
                            "VALUES (?, 'forged', ?, 1, 2, 0, 2, 'X', 'Y', 'Z', 0, 0, 'NONE', 0, true, false, now(), now())")) {
                ps.setObject(1, UUID.randomUUID());
                ps.setObject(2, privateMatchB);
                assertThatThrownBy(ps::executeUpdate)
                        .isInstanceOf(SQLException.class)
                        .satisfies(ex -> assertThat(((SQLException) ex).getSQLState()).isEqualTo("42501"));
            }
            conn.rollback();

            // 2. Commit & Rollback transaction-local context reset on identical pg_backend_pid()
            // Tx1 (User A, COMMIT)
            setLocalUser(conn, userA);
            long pidTx1 = queryLong(conn, "SELECT pg_backend_pid()");
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM ai_conversations WHERE id = ?", convA)).isEqualTo(1);
            conn.commit();

            // Tx2 (Anonymous — DO NOT call setLocalUser! Verify PostgreSQL cleared GUC on COMMIT)
            long pidTx2 = queryLong(conn, "SELECT pg_backend_pid()");
            assertThat(pidTx2).isEqualTo(pidTx1);
            String settingAfterCommit = queryString(conn, "SELECT COALESCE(current_setting('app.current_user_id', true), '')");
            assertThat(settingAfterCommit).isEmpty();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM user_profiles")).isZero();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM ai_conversations")).isZero();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM ai_messages")).isZero();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM matches WHERE id = ?", privateMatchB)).isZero();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM innings WHERE id = ?", privateInningsB)).isZero();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM matches WHERE id = ?", publicMatch)).isEqualTo(1);
            conn.commit();

            // Tx3 (User A, ROLLBACK)
            setLocalUser(conn, userA);
            long pidTx3 = queryLong(conn, "SELECT pg_backend_pid()");
            assertThat(pidTx3).isEqualTo(pidTx1);
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM user_profiles WHERE id = ?", userA)).isEqualTo(1);
            conn.rollback();

            // Tx4 (Anonymous & User B on same pg_backend_pid() — zero User A bleed)
            long pidTx4 = queryLong(conn, "SELECT pg_backend_pid()");
            assertThat(pidTx4).isEqualTo(pidTx1);
            String settingAfterRollback = queryString(conn, "SELECT COALESCE(current_setting('app.current_user_id', true), '')");
            assertThat(settingAfterRollback).isEmpty();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM user_profiles")).isZero();

            setLocalUser(conn, userB);
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM user_profiles WHERE id = ?", userA)).isZero();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM ai_conversations WHERE id = ?", convA)).isZero();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM ai_conversations WHERE id = ?", convB)).isEqualTo(1);
            conn.rollback();
        }
    }
}
