package com.crickbro.persistence;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "SUPABASE_JWT_SECRET=test-secret-key-at-least-32-bytes-long-123456")
@ActiveProfiles("test")
@Transactional
class V6MigrationCompatibilityTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void v6SchemaSupportsSuperOverRoundsWhilePreservingRegulationConstraints() {
        jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
        UUID matchId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();

        jdbcTemplate.update(
                """
                INSERT INTO matches (id, team_a, team_b, batting_first_team, overs_per_innings, source, created_at, updated_at, visibility)
                VALUES (?, 'India', 'Australia', 'India', 20, 'CRICSHEET', ?, ?, 'PUBLIC')
                """,
                matchId, now, now
        );

        // Regulation innings 1 and 2
        jdbcTemplate.update(
                """
                INSERT INTO innings (id, match_id, innings_number, batting_team, bowling_team, is_super_over, super_over_round, created_at)
                VALUES (?, ?, 1, 'India', 'Australia', false, 0, ?)
                """,
                UUID.randomUUID(), matchId, now
        );
        jdbcTemplate.update(
                """
                INSERT INTO innings (id, match_id, innings_number, batting_team, bowling_team, is_super_over, super_over_round, created_at)
                VALUES (?, ?, 2, 'Australia', 'India', false, 0, ?)
                """,
                UUID.randomUUID(), matchId, now
        );

        // Super Over Round 1 (innings 1 & 2) and Round 2 (innings 1 & 2)
        jdbcTemplate.update(
                """
                INSERT INTO innings (id, match_id, innings_number, batting_team, bowling_team, is_super_over, super_over_round, created_at)
                VALUES (?, ?, 1, 'Australia', 'India', true, 1, ?)
                """,
                UUID.randomUUID(), matchId, now
        );
        jdbcTemplate.update(
                """
                INSERT INTO innings (id, match_id, innings_number, batting_team, bowling_team, is_super_over, super_over_round, created_at)
                VALUES (?, ?, 1, 'India', 'Australia', true, 2, ?)
                """,
                UUID.randomUUID(), matchId, now
        );

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM innings WHERE match_id = ?",
                Integer.class,
                matchId
        );
        assertThat(count).isEqualTo(4);

        // Regulation innings_number > 4 must still fail CHECK constraint
        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO innings (id, match_id, innings_number, batting_team, bowling_team, is_super_over, super_over_round, created_at)
                VALUES (?, ?, 5, 'India', 'Australia', false, 0, ?)
                """,
                UUID.randomUUID(), matchId, now
        )).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void v6DatasetVersionsAndIngestionJobsTablesExist() {
        jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
        UUID datasetId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();

        jdbcTemplate.update(
                """
                INSERT INTO dataset_versions (id, version_tag, source_name, manifest_sha256, matches_count, ball_events_count, super_over_innings_count, created_at)
                VALUES (?, ?, 'CRICSHEET', 'abc123', 10, 2400, 2, ?)
                """,
                datasetId, "v6-test-" + datasetId, now
        );

        jdbcTemplate.update(
                """
                INSERT INTO ingestion_jobs (id, dataset_version_id, status, source_name, files_processed, matches_ingested, matches_skipped, started_at, completed_at)
                VALUES (?, ?, 'COMPLETED', 'CRICSHEET', 10, 10, 0, ?, ?)
                """,
                jobId, datasetId, now, now
        );

        Integer jobCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ingestion_jobs WHERE id = ?",
                Integer.class,
                jobId
        );
        assertThat(jobCount).isEqualTo(1);
    }
}
