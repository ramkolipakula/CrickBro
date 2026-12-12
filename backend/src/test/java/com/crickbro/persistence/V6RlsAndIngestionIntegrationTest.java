package com.crickbro.persistence;

import com.crickbro.historical.HistoricalIngestionService;
import com.crickbro.historical.HistoricalIngestionService.BatchImportResponse;
import com.crickbro.historical.HistoricalIngestionService.ImportEntry;
import com.crickbro.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class V6RlsAndIngestionIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private HistoricalIngestionService ingestionService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void crickbroAppRoleEnforcesRlsOnV6Tables() {
        Boolean hasRole = jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_app' AND NOT rolbypassrls)",
                Boolean.class
        );
        assertThat(hasRole).isTrue();

        TransactionTemplate requiresNew = new TransactionTemplate(transactionManager);
        requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        // Anonymous caller cannot insert into ingestion_jobs under FORCE ROW LEVEL SECURITY
        assertThatThrownBy(() -> requiresNew.execute(status -> {
            jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
            jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
            jdbcTemplate.execute("SELECT set_config('app.current_user_id', '', true)");
            jdbcTemplate.update(
                    """
                    INSERT INTO ingestion_jobs (id, status, source_name, files_processed, matches_ingested, matches_skipped, started_at)
                    VALUES (?, 'RUNNING', 'CRICSHEET', 1, 0, 0, ?)
                    """,
                    UUID.randomUUID(), OffsetDateTime.now()
            );
            return null;
        })).isInstanceOf(Exception.class);

        // Authorized user context can insert and read
        requiresNew.execute(status -> {
            status.setRollbackOnly();
            jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
            jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
            String userId = UUID.randomUUID().toString();
            jdbcTemplate.execute("SELECT set_config('app.current_user_id', '" + userId + "', true)");
            UUID jobId = UUID.randomUUID();
            jdbcTemplate.update(
                    """
                    INSERT INTO ingestion_jobs (id, status, source_name, files_processed, matches_ingested, matches_skipped, started_at)
                    VALUES (?, 'COMPLETED', 'CRICSHEET', 1, 1, 0, ?)
                    """,
                    jobId, OffsetDateTime.now()
            );
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM ingestion_jobs WHERE id = ?",
                    Integer.class,
                    jobId
            );
            assertThat(count).isEqualTo(1);
            return null;
        });
    }

    @Test
    void historicalIngestionLinksMetadataAndIsIdempotent() {
        jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
        String uniqueSuffix = UUID.randomUUID().toString().substring(0, 8);
        String json = """
                {
                  "meta": { "data_version": "1.1.0" },
                  "info": {
                    "match_type": "T20",
                    "overs": 20,
                    "teams": ["V6 Team A %s", "V6 Team B %s"],
                    "dates": ["2024-05-01"],
                    "venue": "V6 Stadium %s",
                    "event": { "name": "V6 Cup %s", "match_number": 1 },
                    "season": "2024-%s",
                    "outcome": { "winner": "V6 Team A %s", "by": { "runs": 10 } }
                  },
                  "innings": [
                    {
                      "team": "V6 Team A %s",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "Batter 1", "non_striker": "Batter 2", "bowler": "Bowler 1", "runs": { "batter": 4, "extras": 0, "total": 4 } }] }]
                    },
                    {
                      "team": "V6 Team B %s",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "Batter 3", "non_striker": "Batter 4", "bowler": "Bowler 2", "runs": { "batter": 1, "extras": 0, "total": 1 } }] }]
                    }
                  ]
                }
                """.formatted(uniqueSuffix, uniqueSuffix, uniqueSuffix, uniqueSuffix, uniqueSuffix, uniqueSuffix, uniqueSuffix, uniqueSuffix);

        BatchImportResponse first = ingestionService.importRawPayloads(List.of(new ImportEntry("v6-test-" + uniqueSuffix + ".json", json)));
        assertThat(first.importedCount()).isEqualTo(1);
        assertThat(first.skippedDuplicateCount()).isEqualTo(0);

        UUID matchId = first.importedMatches().get(0).matchId();
        Integer linkedCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM matches WHERE id = ? AND team_a_id IS NOT NULL AND team_b_id IS NOT NULL AND venue_id IS NOT NULL AND competition_id IS NOT NULL AND season_id IS NOT NULL",
                Integer.class,
                matchId
        );
        assertThat(linkedCount).isEqualTo(1);

        // Second import of identical payload must be skipped via SHA-256 deduplication
        BatchImportResponse second = ingestionService.importRawPayloads(List.of(new ImportEntry("v6-test-" + uniqueSuffix + ".json", json)));
        assertThat(second.importedCount()).isEqualTo(0);
        assertThat(second.skippedDuplicateCount()).isEqualTo(1);
    }

    @Test
    void historicalIngestionPersistsMultipleSuperOverRoundsAndRejectsInvalidSuperOver() {
        jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
        String uniqueSuffix = UUID.randomUUID().toString().substring(0, 8);
        String soJson = """
                {
                  "meta": { "data_version": "1.1.0" },
                  "info": {
                    "match_type": "T20",
                    "overs": 20,
                    "teams": ["SO Team A %s", "SO Team B %s"],
                    "dates": ["2024-06-01"],
                    "venue": "SO Stadium %s",
                    "event": { "name": "SO Cup %s", "match_number": 7 },
                    "season": "2024-%s",
                    "outcome": { "winner": "SO Team B %s", "eliminator": "SO Team B %s" }
                  },
                  "innings": [
                    {
                      "team": "SO Team A %s",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "A1", "non_striker": "A2", "bowler": "B1", "runs": { "batter": 1, "extras": 0, "total": 1 } }] }]
                    },
                    {
                      "team": "SO Team B %s",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "B2", "non_striker": "B3", "bowler": "A3", "runs": { "batter": 1, "extras": 0, "total": 1 } }] }]
                    },
                    {
                      "team": "SO Team B %s",
                      "super_over": true,
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "B2", "non_striker": "B3", "bowler": "A3", "runs": { "batter": 0, "extras": 1, "total": 1 }, "extras": { "wides": 1 } }] }]
                    },
                    {
                      "team": "SO Team A %s",
                      "super_over": true,
                      "target": { "runs": 2 },
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "A1", "non_striker": "A2", "bowler": "B1", "runs": { "batter": 1, "extras": 0, "total": 1 } }] }]
                    },
                    {
                      "team": "SO Team A %s",
                      "super_over": true,
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "A1", "non_striker": "A2", "bowler": "B1", "runs": { "batter": 4, "extras": 0, "total": 4 } }] }]
                    },
                    {
                      "team": "SO Team B %s",
                      "super_over": true,
                      "target": { "runs": 5 },
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "B2", "non_striker": "B3", "bowler": "A3", "runs": { "batter": 6, "extras": 0, "total": 6 } }] }]
                    }
                  ]
                }
                """.formatted(
                uniqueSuffix, uniqueSuffix, uniqueSuffix, uniqueSuffix, uniqueSuffix,
                uniqueSuffix, uniqueSuffix, uniqueSuffix, uniqueSuffix, uniqueSuffix,
                uniqueSuffix, uniqueSuffix, uniqueSuffix
        );

        BatchImportResponse res = ingestionService.importRawPayloads(List.of(new ImportEntry("so-multi-" + uniqueSuffix + ".json", soJson)));
        assertThat(res.errors()).isEmpty();
        assertThat(res.importedCount()).isEqualTo(1);
        assertThat(res.failedCount()).isEqualTo(0);

        UUID matchId = res.importedMatches().get(0).matchId();
        Integer regInnings = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM innings WHERE match_id = ? AND is_super_over = FALSE AND super_over_round = 0",
                Integer.class, matchId);
        Integer soInnings = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM innings WHERE match_id = ? AND is_super_over = TRUE AND super_over_round IN (1, 2)",
                Integer.class, matchId);
        Integer soEvents = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ball_events WHERE match_id = ? AND is_super_over = TRUE",
                Integer.class, matchId);
        Integer soWideEvents = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ball_events WHERE match_id = ? AND is_super_over = TRUE AND super_over_round = 1 AND extra_type = 'WIDE' AND legal_delivery = FALSE",
                Integer.class, matchId);

        assertThat(regInnings).isEqualTo(2);
        assertThat(soInnings).isEqualTo(4);
        assertThat(soEvents).isEqualTo(4);
        assertThat(soWideEvents).isEqualTo(1);

        // Invalid Super Over (unknown team) must fail cleanly without leaving partial match or COMPLETED job
        String badSoJson = soJson.replace("\"SO Team B " + uniqueSuffix + "\",\n      \"super_over\": true", "\"Unknown Team\",\n      \"super_over\": true");
        BatchImportResponse badRes = ingestionService.importRawPayloads(List.of(new ImportEntry("so-bad-" + uniqueSuffix + ".json", badSoJson)));
        assertThat(badRes.importedCount()).isEqualTo(0);
        assertThat(badRes.failedCount()).isEqualTo(1);
    }
}
