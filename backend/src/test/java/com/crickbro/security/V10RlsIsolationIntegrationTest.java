package com.crickbro.security;

import com.crickbro.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class V10RlsIsolationIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private JdbcTemplate adminJdbc;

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

    @Test
    void v10TablesEnforceForceRlsUnderCrickbroAppNoBypassRls() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();

        adminJdbc.update(
                "INSERT INTO user_profiles (id, email, display_name, created_at, updated_at) VALUES (?, ?, ?, now(), now()) ON CONFLICT (id) DO NOTHING",
                userA, "v10a@crickbro.test", "User A");
        adminJdbc.update(
                "INSERT INTO user_profiles (id, email, display_name, created_at, updated_at) VALUES (?, ?, ?, now(), now()) ON CONFLICT (id) DO NOTHING",
                userB, "v10b@crickbro.test", "User B");

        UUID notifB = UUID.randomUUID();
        adminJdbc.update(
                "INSERT INTO saved_matches (id, owner_user_id, match_id, match_source, title) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), userA, "match-a", "LIVE", "A Match");
        adminJdbc.update(
                "INSERT INTO saved_matches (id, owner_user_id, match_id, match_source, title) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), userB, "match-b", "LIVE", "B Match");
        adminJdbc.update(
                "INSERT INTO saved_players (id, owner_user_id, player_name) VALUES (?, ?, ?)",
                UUID.randomUUID(), userA, "Virat Kohli");
        adminJdbc.update(
                "INSERT INTO saved_players (id, owner_user_id, player_name) VALUES (?, ?, ?)",
                UUID.randomUUID(), userB, "Jasprit Bumrah");
        adminJdbc.update(
                "INSERT INTO user_notifications (id, owner_user_id, title, body, category, is_read) VALUES (?, ?, ?, ?, ?, false)",
                notifB, userB, "B Alert", "Private alert for B", "MATCH");

        try (Connection conn = openAppConnection()) {
            conn.setAutoCommit(false);

            // Confirm crickbro_app is NOBYPASSRLS
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT rolsuper, rolbypassrls FROM pg_roles WHERE rolname = 'crickbro_app'");
                 ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getBoolean("rolsuper")).isFalse();
                assertThat(rs.getBoolean("rolbypassrls")).isFalse();
            }

            // Anonymous context sees 0 rows in all V10 tables
            setLocalUser(conn, null);
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM saved_matches")).isZero();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM saved_players")).isZero();
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM user_notifications")).isZero();

            // User A sees only User A's rows and cannot update/delete User B's rows
            setLocalUser(conn, userA);
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM saved_matches")).isEqualTo(1);
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM saved_players")).isEqualTo(1);
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM user_notifications")).isZero();

            try (PreparedStatement upd = conn.prepareStatement("UPDATE user_notifications SET is_read = true WHERE id = ?")) {
                upd.setObject(1, notifB);
                assertThat(upd.executeUpdate()).isZero();
            }
            try (PreparedStatement del = conn.prepareStatement("DELETE FROM saved_matches WHERE match_id = 'match-b'")) {
                assertThat(del.executeUpdate()).isZero();
            }

            // User B sees only User B's rows
            setLocalUser(conn, userB);
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM saved_matches")).isEqualTo(1);
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM saved_players")).isEqualTo(1);
            assertThat(queryInt(conn, "SELECT COUNT(*) FROM user_notifications")).isEqualTo(1);

            conn.rollback();
        }
    }
}
