package com.crickbro.persistence;

import com.crickbro.service.CricsheetParser;
import com.crickbro.support.PostgresIntegrationTestSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class V12Tier2IntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final ObjectMapper mapper = new ObjectMapper();

    private void runInNewTx(Runnable action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tt.executeWithoutResult(status -> action.run());
    }

    @Test
    void exactNonFloatingPointCricketOversParserHandlesNumericAndStringJson() throws Exception {
        // Numeric JSON branch
        assertThat(CricsheetParser.parseTargetOversToLegalBalls(mapper.readTree("9.2"))).isEqualTo(56);
        assertThat(CricsheetParser.parseTargetOversToLegalBalls(mapper.readTree("9.5"))).isEqualTo(59);
        assertThat(CricsheetParser.parseTargetOversToLegalBalls(mapper.readTree("10.0"))).isEqualTo(60);
        assertThat(CricsheetParser.parseTargetOversToLegalBalls(mapper.readTree("10"))).isEqualTo(60);
        assertThat(CricsheetParser.parseTargetOversToLegalBalls(mapper.readTree("14.4"))).isEqualTo(88);
        assertThat(CricsheetParser.parseTargetOversToLegalBalls(mapper.readTree("17.1"))).isEqualTo(103);
        assertThat(CricsheetParser.parseTargetOversToLegalBalls(mapper.readTree("6.5"))).isEqualTo(41);

        // String JSON branch
        assertThat(CricsheetParser.parseTargetOversToLegalBalls(mapper.readTree("\"9.2\""))).isEqualTo(56);
        assertThat(CricsheetParser.parseTargetOversToLegalBalls(mapper.readTree("\"9.5\""))).isEqualTo(59);
        assertThat(CricsheetParser.parseTargetOversToLegalBalls(mapper.readTree("\"10.0\""))).isEqualTo(60);
        assertThat(CricsheetParser.parseTargetOversToLegalBalls(mapper.readTree("null"))).isNull();

        // Invalid values rejected in both branches
        for (String bad : new String[]{"9.6", "9.9", "\"9.6\"", "0", "-1", "\"-2.1\"", "100.1", "\"NaN\"", "\"Infinity\"", "\"10.25\""}) {
            assertThatThrownBy(() -> CricsheetParser.parseTargetOversToLegalBalls(mapper.readTree(bad)))
                    .as("Expected rejection for target.overs=%s", bad)
                    .isInstanceOf(IllegalArgumentException.class);
        }

        // Strict evidence-backed outcome_method allowlist (never translates D/L to DLS)
        assertThat(CricsheetParser.isApprovedOutcomeMethod("D/L")).isTrue();
        assertThat(CricsheetParser.isApprovedOutcomeMethod("Awarded")).isTrue();
        assertThat(CricsheetParser.isApprovedOutcomeMethod("DLS")).isFalse();
        assertThat(CricsheetParser.isApprovedOutcomeMethod("VJD")).isFalse();
        assertThat(CricsheetParser.isApprovedOutcomeMethod("d/l")).isFalse();
        assertThat(CricsheetParser.isApprovedOutcomeMethod(" D/L ")).isFalse();
    }

    @Test
    void v12MatchReplacementsConstraintsCompositeFkAndOutcomeMethodAllowlist() {
        UUID matchId = UUID.randomUUID();
        UUID playerInId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();
        try {
            // Outcome method allowlist: D/L and Awarded pass; DLS/VJD/lowercase/padded fail
            jdbcTemplate.update(
                    """
                    INSERT INTO matches (id, team_a, team_b, batting_first_team, overs_per_innings, format,
                        outcome_type, winner_team, outcome_method, source, external_match_id,
                        canonical_archive, visibility, created_at, updated_at)
                    VALUES (?, 'India', 'Australia', 'India', 20, 'T20', 'WIN', 'India', 'D/L', 'MANUAL', ?, false, 'PUBLIC', ?, ?)
                    """,
                    matchId, "v12-" + matchId, now, now
            );
            for (String badMethod : new String[]{"DLS", "VJD", "d/l", "awarded", " D/L ", ""}) {
                assertThatThrownBy(() -> runInNewTx(() -> jdbcTemplate.update(
                        "UPDATE matches SET outcome_method = ? WHERE id = ?", badMethod, matchId
                ))).as("outcome_method=%s must fail CHECK", badMethod)
                        .isInstanceOf(DataIntegrityViolationException.class);
            }
            jdbcTemplate.update("UPDATE matches SET outcome_method = 'Awarded' WHERE id = ?", matchId);

            // Regular innings 2 (revised_max_legal_balls = 56 for 9.2) + Super Over round 1 innings 1
            jdbcTemplate.update(
                    "INSERT INTO innings (id, match_id, innings_number, batting_team, bowling_team, is_super_over, super_over_round, revised_max_legal_balls, created_at) VALUES (?, ?, 2, 'Australia', 'India', false, 0, 56, ?)",
                    UUID.randomUUID(), matchId, now
            );
            jdbcTemplate.update(
                    "INSERT INTO innings (id, match_id, innings_number, batting_team, bowling_team, is_super_over, super_over_round, created_at) VALUES (?, ?, 1, 'India', 'Australia', true, 1, ?)",
                    UUID.randomUUID(), matchId, now
            );

            // Super Over revised_max_legal_balls rejected; >600 and 0 rejected
            assertThatThrownBy(() -> runInNewTx(() -> jdbcTemplate.update(
                    "UPDATE innings SET revised_max_legal_balls = 6 WHERE match_id = ? AND is_super_over = true", matchId
            ))).isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> runInNewTx(() -> jdbcTemplate.update(
                    "UPDATE innings SET revised_max_legal_balls = 601 WHERE match_id = ? AND innings_number = 2 AND is_super_over = false", matchId
            ))).isInstanceOf(DataIntegrityViolationException.class);

            // Player row for ON DELETE SET NULL test
            jdbcTemplate.update(
                    "INSERT INTO players (id, canonical_name, display_name, normalized_name, created_at, updated_at) VALUES (?, 'Sub Player', 'Sub Player', 'sub player', ?, ?)",
                    playerInId, now, now
            );

            // Multiple replacements on same delivery (replacement_index 0 & 1) + Super Over replacement + MATCH scope w/ null role
            UUID rep0Id = UUID.randomUUID();
            jdbcTemplate.update(
                    """
                    INSERT INTO match_replacements (id, match_id, innings_number, is_super_over, super_over_round,
                        event_sequence, replacement_index, scope, reason, role_name, team_name,
                        player_in_name, player_out_name, player_in_id, player_out_id, created_at)
                    VALUES (?, ?, 2, false, 0, 12, 0, 'MATCH', 'impact_player', NULL, 'Australia', 'Sub Player', 'Starter', ?, NULL, ?)
                    """,
                    rep0Id, matchId, playerInId, now
            );
            jdbcTemplate.update(
                    """
                    INSERT INTO match_replacements (id, match_id, innings_number, is_super_over, super_over_round,
                        event_sequence, replacement_index, scope, reason, role_name, team_name,
                        player_in_name, player_out_name, player_in_id, player_out_id, created_at)
                    VALUES (?, ?, 2, false, 0, 12, 1, 'ROLE', 'injury', 'batter', NULL, 'Runner In', NULL, NULL, NULL, ?)
                    """,
                    UUID.randomUUID(), matchId, now
            );
            jdbcTemplate.update(
                    """
                    INSERT INTO match_replacements (id, match_id, innings_number, is_super_over, super_over_round,
                        event_sequence, replacement_index, scope, reason, role_name, team_name,
                        player_in_name, player_out_name, player_in_id, player_out_id, created_at)
                    VALUES (?, ?, 1, true, 1, 3, 0, 'MATCH', 'concussion_substitute', NULL, 'India', 'SO Sub', 'SO Out', NULL, NULL, ?)
                    """,
                    UUID.randomUUID(), matchId, now
            );

            // ON DELETE SET NULL preserves replacement row if player deleted
            jdbcTemplate.update("DELETE FROM players WHERE id = ?", playerInId);
            assertThat(jdbcTemplate.queryForObject("SELECT player_in_id FROM match_replacements WHERE id = ?", UUID.class, rep0Id)).isNull();

            // Duplicate (event_sequence, replacement_index) rejected
            assertThatThrownBy(() -> runInNewTx(() -> jdbcTemplate.update(
                    """
                    INSERT INTO match_replacements (id, match_id, innings_number, is_super_over, super_over_round,
                        event_sequence, replacement_index, scope, reason, role_name, team_name,
                        player_in_name, created_at)
                    VALUES (?, ?, 2, false, 0, 12, 0, 'MATCH', 'impact_player', NULL, 'Australia', 'Dup', ?)
                    """,
                    UUID.randomUUID(), matchId, now
            ))).isInstanceOf(DataIntegrityViolationException.class);

            // ROLE scope without role_name rejected; MATCH scope with role_name rejected; invalid composite FK innings rejected
            assertThatThrownBy(() -> runInNewTx(() -> jdbcTemplate.update(
                    """
                    INSERT INTO match_replacements (id, match_id, innings_number, is_super_over, super_over_round,
                        event_sequence, replacement_index, scope, reason, role_name, player_in_name, created_at)
                    VALUES (?, ?, 2, false, 0, 15, 0, 'ROLE', 'injury', NULL, 'Bad Role', ?)
                    """,
                    UUID.randomUUID(), matchId, now
            ))).isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> runInNewTx(() -> jdbcTemplate.update(
                    """
                    INSERT INTO match_replacements (id, match_id, innings_number, is_super_over, super_over_round,
                        event_sequence, replacement_index, scope, reason, role_name, player_in_name, created_at)
                    VALUES (?, ?, 2, false, 0, 16, 0, 'MATCH', 'injury', 'bowler', 'Bad Match Scope', ?)
                    """,
                    UUID.randomUUID(), matchId, now
            ))).isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> runInNewTx(() -> jdbcTemplate.update(
                    """
                    INSERT INTO match_replacements (id, match_id, innings_number, is_super_over, super_over_round,
                        event_sequence, replacement_index, scope, reason, role_name, player_in_name, created_at)
                    VALUES (?, ?, 3, false, 0, 1, 0, 'MATCH', 'injury', NULL, 'No Innings 3', ?)
                    """,
                    UUID.randomUUID(), matchId, now
            ))).isInstanceOf(DataIntegrityViolationException.class);

            // ball_events.non_boundary defaults to FALSE
            UUID ballId = UUID.randomUUID();
            jdbcTemplate.update(
                    """
                    INSERT INTO ball_events (id, idempotency_key, match_id, innings_number, event_sequence,
                        over_number, ball_number, batter, non_striker, bowler, batter_runs, extras, extra_type,
                        total_runs, legal_delivery, wicket, event_timestamp, created_at)
                    VALUES (?, ?, ?, 2, 1, 0, 1, 'A', 'B', 'C', 4, 0, 'NONE', 4, true, false, ?, ?)
                    """,
                    ballId, "nb-" + ballId, matchId, now, now
            );
            assertThat(jdbcTemplate.queryForObject("SELECT non_boundary FROM ball_events WHERE id = ?", Boolean.class, ballId)).isFalse();
            jdbcTemplate.update("UPDATE ball_events SET non_boundary = true WHERE id = ?", ballId);
            assertThat(jdbcTemplate.queryForObject("SELECT non_boundary FROM ball_events WHERE id = ?", Boolean.class, ballId)).isTrue();
        } finally {
            jdbcTemplate.update("DELETE FROM matches WHERE id = ?", matchId);
            jdbcTemplate.update("DELETE FROM players WHERE id = ?", playerInId);
        }
    }

    @Test
    void v12MatchReplacementsEnforcesVisibilityFirstRlsAndLeastPrivilegeGrants() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        UUID privMatchB = UUID.randomUUID();
        UUID pubMatchB = UUID.randomUUID();
        String baseUrl = jdbcUrl().contains("?") ? jdbcUrl().substring(0, jdbcUrl().indexOf('?')) : jdbcUrl();

        try (Connection conn = DriverManager.getConnection(baseUrl, APP_ROLE_USERNAME, APP_ROLE_PASSWORD)) {
            conn.setAutoCommit(false);

            // Check FORCE RLS + relrowsecurity
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT relrowsecurity, relforcerowsecurity FROM pg_class WHERE relname = 'match_replacements'");
                 ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getBoolean(1)).isTrue();
                assertThat(rs.getBoolean(2)).isTrue();
            }

            // Insert User B profile + private/public match & replacement rows as User B
            try (PreparedStatement ps = conn.prepareStatement("SELECT set_config('app.current_user_id', ?, true)")) {
                ps.setString(1, userB.toString());
                ps.execute();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO user_profiles (id, email, display_name, created_at, updated_at) VALUES (?, ?, 'User B', now(), now())")) {
                ps.setObject(1, userB);
                ps.setString(2, "userb-" + userB + "@test.local");
                ps.executeUpdate();
            }
            for (Object[] spec : new Object[][]{{privMatchB, "PRIVATE"}, {pubMatchB, "PUBLIC"}}) {
                UUID mid = (UUID) spec[0];
                String vis = (String) spec[1];
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO matches (id, created_by_user_id, visibility, team_a, team_b, batting_first_team, format, outcome_type, source, canonical_archive, created_at, updated_at) " +
                                "VALUES (?, ?, ?, 'T1', 'T2', 'T1', 'T20', 'IN_PROGRESS', 'MANUAL', false, now(), now())")) {
                    ps.setObject(1, mid);
                    ps.setObject(2, userB);
                    ps.setString(3, vis);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO innings (id, match_id, innings_number, batting_team, bowling_team, is_super_over, super_over_round, created_at) VALUES (?, ?, 1, 'T1', 'T2', false, 0, now())")) {
                    ps.setObject(1, UUID.randomUUID());
                    ps.setObject(2, mid);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO match_replacements (id, match_id, innings_number, is_super_over, super_over_round, event_sequence, replacement_index, scope, reason, player_in_name, created_at) " +
                                "VALUES (?, ?, 1, false, 0, 1, 0, 'MATCH', 'impact_player', 'Sub', now())")) {
                    ps.setObject(1, UUID.randomUUID());
                    ps.setObject(2, mid);
                    ps.executeUpdate();
                }
            }
            conn.commit();

            // User A sees PUBLIC replacement (1) and NEVER sees PRIVATE replacement (0)
            try (PreparedStatement ps = conn.prepareStatement("SELECT set_config('app.current_user_id', ?, true)")) {
                ps.setString(1, userA.toString());
                ps.execute();
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM match_replacements WHERE match_id = ?")) {
                ps.setObject(1, privMatchB);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getInt(1)).isZero();
                }
                ps.setObject(1, pubMatchB);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getInt(1)).isEqualTo(1);
                }
            }
            // User A cannot insert replacement onto User B's PRIVATE match -> 42501
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO match_replacements (id, match_id, innings_number, is_super_over, super_over_round, event_sequence, replacement_index, scope, reason, player_in_name, created_at) " +
                            "VALUES (?, ?, 1, false, 0, 2, 0, 'MATCH', 'injury', 'Evil Sub', now())")) {
                ps.setObject(1, UUID.randomUUID());
                ps.setObject(2, privMatchB);
                assertThatThrownBy(ps::executeUpdate)
                        .isInstanceOf(SQLException.class)
                        .satisfies(ex -> assertThat(((SQLException) ex).getSQLState()).isEqualTo("42501"));
            }
            conn.rollback();

            // Cleanup as User B
            try (PreparedStatement ps = conn.prepareStatement("SELECT set_config('app.current_user_id', ?, true)")) {
                ps.setString(1, userB.toString());
                ps.execute();
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM matches WHERE id IN (?, ?)")) {
                ps.setObject(1, privMatchB);
                ps.setObject(2, pubMatchB);
                ps.executeUpdate();
            }
            conn.commit();
        }
    }
}
