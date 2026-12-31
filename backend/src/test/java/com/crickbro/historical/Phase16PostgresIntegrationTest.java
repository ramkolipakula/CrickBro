package com.crickbro.historical;

import com.crickbro.historical.HistoricalIngestionService.BatchImportResponse;
import com.crickbro.historical.HistoricalIngestionService.ImportEntry;
import com.crickbro.support.JwtTestHelper;
import com.crickbro.support.PostgresIntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class Phase16PostgresIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private HistoricalIngestionService ingestionService;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    private static String cleanIplJson(String city, int matchNumber) {
        return """
            {
              "meta": {"data_version": "1.0.0", "created": "2025-04-01", "revision": 1},
              "info": {
                "balls_per_over": 6,
                "city": "%s",
                "dates": ["2025-04-01"],
                "event": {"name": "Indian Premier League", "match_number": %d},
                "gender": "male",
                "match_type": "T20",
                "outcome": {"winner": "TeamB", "by": {"wickets": 10}},
                "overs": 20,
                "season": "2025",
                "teams": ["TeamA", "TeamB"],
                "toss": {"decision": "bat", "winner": "TeamA"},
                "venue": "Wankhede Stadium"
              },
              "innings": [
                {
                  "team": "TeamA",
                  "overs": [
                    {
                      "over": 0,
                      "deliveries": [
                        {"batter": "A1", "bowler": "B1", "non_striker": "A2", "runs": {"batter": 4, "extras": 0, "total": 4}}
                      ]
                    }
                  ]
                },
                {
                  "team": "TeamB",
                  "target": {"overs": 20, "runs": 5},
                  "overs": [
                    {
                      "over": 0,
                      "deliveries": [
                        {"batter": "B2", "bowler": "A3", "non_striker": "B3", "runs": {"batter": 6, "extras": 0, "total": 6}}
                      ]
                    }
                  ]
                }
              ]
            }
            """.formatted(city, matchNumber);
    }

    private void authenticateAdmin() {
        UUID adminId = UUID.fromString("00000000-0000-0000-0000-000000000099");
        Jwt jwt = Jwt.withTokenValue(JwtTestHelper.adminBearerToken(adminId))
                .header("alg", "HS256")
                .subject(adminId.toString())
                .claim("app_metadata", java.util.Map.of("role", "admin"))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    @Test
    void successfulAndRejectedBatchesPersistCoverageJsonAndDatasetsEndpointExposesIt() throws Exception {
        authenticateAdmin();
        try {
            BatchImportResponse ok = ingestionService.importRawPayloads(
                    List.of(new ImportEntry("ipl-pg-1.json", cleanIplJson("Mumbai", 101)))
            );
            assertThat(ok.errors()).isEmpty();
            assertThat(ok.importedCount()).isEqualTo(1);
            assertThat(ok.jobStatus()).isEqualTo("COMPLETED");

            BatchImportResponse rejected = ingestionService.importRawPayloads(
                    List.of(new ImportEntry("malformed-pg.json", "{not-valid-json"))
            );
            assertThat(rejected.importedCount()).isZero();
            assertThat(rejected.failedCount()).isEqualTo(1);
            assertThat(rejected.jobStatus()).isEqualTo("FAILED");

            assertThat(rejected.jobId()).isNotNull();
            String rejectedCoverageJson = jdbcTemplate.queryForObject(
                    """
                    SELECT dv.coverage_json
                    FROM dataset_versions dv
                    JOIN ingestion_jobs ij ON ij.dataset_version_id = dv.id
                    WHERE ij.id = ?
                    """,
                    String.class,
                    rejected.jobId()
            );
            assertThat(rejectedCoverageJson).isNotNull();
            JsonNode rejectedCovNode = objectMapper.readTree(rejectedCoverageJson);
            assertThat(rejectedCovNode.path("jobStatus").asText()).isEqualTo("FAILED");
            assertThat(rejectedCovNode.path("reconciledMatchIds").size()).isZero();

            MvcResult mvcResult = mockMvc.perform(get("/api/historical/datasets")
                            .header("Authorization", JwtTestHelper.adminBearerToken(
                                    UUID.fromString("00000000-0000-0000-0000-000000000099"))))
                    .andExpect(status().isOk())
                    .andReturn();

            JsonNode datasets = objectMapper.readTree(mvcResult.getResponse().getContentAsString());
            assertThat(datasets.isArray()).isTrue();
            assertThat(datasets.size()).isGreaterThanOrEqualTo(2);
        } finally {
            try (Connection adminConn = DriverManager.getConnection(jdbcUrl(), adminUsername(), adminPassword());
                 Statement cleanupStmt = adminConn.createStatement()) {
                cleanupStmt.execute("""
                        DO $$
                        BEGIN
                            IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_ml_ro') THEN
                                REVOKE ALL ON ALL TABLES IN SCHEMA public FROM crickbro_ml_ro;
                                REVOKE ALL ON SCHEMA public FROM crickbro_ml_ro;
                                DROP ROLE crickbro_ml_ro;
                            END IF;
                        END $$;
                        """);
            }
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void canonicalSnapshotSqlExecutesUnderCrickbroMlRoWithJsonbGate() throws Exception {
        authenticateAdmin();
        try {
            BatchImportResponse ok = ingestionService.importRawPayloads(
                    List.of(new ImportEntry("ipl-pg-ml.json", cleanIplJson("Chennai", 102)))
            );
            assertThat(ok.errors()).isEmpty();
            assertThat(ok.importedCount()).isEqualTo(1);
            UUID reconciledMatchId = ok.importedMatches().get(0).matchId();

            // Insert an unverified/non-reconciled canonical match with full valid innings & ball_events rows
            // so its ONLY disqualifying condition is absence from dataset_versions.coverage_json.reconciledMatchIds
            UUID unverifiedMatchId = UUID.randomUUID();
            jdbcTemplate.update(
                    """
                    INSERT INTO matches (id, team_a, team_b, batting_first_team, format, outcome_type, winner_team, source, canonical_archive, match_date, created_at, updated_at, visibility)
                    VALUES (?, 'X', 'Y', 'X', 'T20', 'WIN', 'X', 'CRICSHEET_ARCHIVE', TRUE, DATE '2025-04-02', NOW(), NOW(), 'PUBLIC')
                    """,
                    unverifiedMatchId
            );
            jdbcTemplate.update(
                    """
                    INSERT INTO innings (id, match_id, innings_number, is_super_over, super_over_round, batting_team, bowling_team, created_at)
                    VALUES (?, ?, 1, FALSE, 0, 'X', 'Y', NOW())
                    """,
                    UUID.randomUUID(),
                    unverifiedMatchId
            );
            jdbcTemplate.update(
                    """
                    INSERT INTO ball_events (id, idempotency_key, match_id, innings_number, is_super_over, super_over_round, event_sequence, over_number, ball_number, batter, non_striker, bowler, batter_runs, extras, extra_type, total_runs, legal_delivery, wicket, event_timestamp, created_at)
                    VALUES (?, 'unverified-1', ?, 1, FALSE, 0, 1, 0, 1, 'X1', 'X2', 'Y1', 4, 0, 'NONE', 4, TRUE, FALSE, NOW(), NOW())
                    """,
                    UUID.randomUUID(),
                    unverifiedMatchId
            );

            // Bootstrap restricted crickbro_ml_ro role if absent in test DB
            try (Connection adminConn = DriverManager.getConnection(jdbcUrl(), adminUsername(), adminPassword());
                 Statement stmt = adminConn.createStatement()) {
                stmt.execute("""
                        DO $$
                        BEGIN
                            IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_ml_ro') THEN
                                CREATE ROLE crickbro_ml_ro LOGIN PASSWORD 'crickbro_ml_ro_test' NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
                            END IF;
                            GRANT USAGE ON SCHEMA public TO crickbro_ml_ro;
                            GRANT SELECT ON matches, innings, ball_events, dataset_versions, match_replacements TO crickbro_ml_ro;
                        END $$;
                        """);
            }

            // Load the actual production CANONICAL_SNAPSHOT_SQL from ml/src/crickbro_ml/db.py
            Path dbPyPath = Files.exists(Path.of("../ml/src/crickbro_ml/db.py"))
                    ? Path.of("../ml/src/crickbro_ml/db.py")
                    : Path.of("ml/src/crickbro_ml/db.py");
            String dbPyContent = Files.readString(dbPyPath);
            Matcher sqlMatcher = Pattern.compile("CANONICAL_SNAPSHOT_SQL\\s*=\\s*\"\"\"(.*?)\"\"\"", Pattern.DOTALL)
                    .matcher(dbPyContent);
            assertThat(sqlMatcher.find()).isTrue();
            String productionSql = sqlMatcher.group(1).trim();

            try (Connection mlConn = DriverManager.getConnection(jdbcUrl(), "crickbro_ml_ro", "crickbro_ml_ro_test");
                 Statement mlStmt = mlConn.createStatement()) {
                // 1. With the production JSONB reconciledMatchIds gate: unverifiedMatchId MUST be excluded
                List<String> gatedIds = new java.util.ArrayList<>();
                try (ResultSet rs = mlStmt.executeQuery(productionSql)) {
                    while (rs.next()) {
                        gatedIds.add(rs.getString("match_id"));
                    }
                }
                assertThat(gatedIds).contains(reconciledMatchId.toString());
                assertThat(gatedIds).doesNotContain(unverifiedMatchId.toString());

                // 2. With the JSONB gate removed: unverifiedMatchId WOULD be included, proving only the JSONB gate excluded it
                String sqlWithoutJsonbGate = productionSql.replaceAll(
                        "(?s)AND EXISTS\\s*\\(\\s*SELECT 1\\s*FROM dataset_versions dv.*?\\)\\s*ORDER BY",
                        "ORDER BY"
                );
                assertThat(sqlWithoutJsonbGate).isNotEqualTo(productionSql);
                List<String> ungatedIds = new java.util.ArrayList<>();
                try (ResultSet rs = mlStmt.executeQuery(sqlWithoutJsonbGate)) {
                    while (rs.next()) {
                        ungatedIds.add(rs.getString("match_id"));
                    }
                }
                assertThat(ungatedIds).contains(reconciledMatchId.toString(), unverifiedMatchId.toString());
            }
        } finally {
            try (Connection adminConn = DriverManager.getConnection(jdbcUrl(), adminUsername(), adminPassword());
                 Statement cleanupStmt = adminConn.createStatement()) {
                cleanupStmt.execute("""
                        DO $$
                        BEGIN
                            IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_ml_ro') THEN
                                REVOKE ALL ON ALL TABLES IN SCHEMA public FROM crickbro_ml_ro;
                                REVOKE ALL ON SCHEMA public FROM crickbro_ml_ro;
                                DROP ROLE crickbro_ml_ro;
                            END IF;
                        END $$;
                        """);
            }
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void duplicateChangedHashConflictAndConcurrentImportsAreSafeUnderPostgres() throws Exception {
        authenticateAdmin();
        try {
            String extName = "ipl-concurrent-dup.json";
            String baseJson = cleanIplJson("Bengaluru", 103);
            String modifiedJson = cleanIplJson("Pune", 103);

            ExecutorService pool = Executors.newFixedThreadPool(2);
            CountDownLatch ready = new CountDownLatch(2);
            Callable<BatchImportResponse> task = () -> {
                authenticateAdmin();
                ready.countDown();
                ready.await(5, TimeUnit.SECONDS);
                return ingestionService.importRawPayloads(List.of(new ImportEntry(extName, baseJson)));
            };
            Future<BatchImportResponse> f1 = pool.submit(task);
            Future<BatchImportResponse> f2 = pool.submit(task);
            BatchImportResponse r1 = f1.get(15, TimeUnit.SECONDS);
            BatchImportResponse r2 = f2.get(15, TimeUnit.SECONDS);
            pool.shutdown();

            assertThat(r1.importedCount() + r2.importedCount()).isEqualTo(1);
            assertThat(r1.skippedDuplicateCount() + r2.skippedDuplicateCount()).isEqualTo(1);

            BatchImportResponse conflict = ingestionService.importRawPayloads(
                    List.of(new ImportEntry(extName, modifiedJson))
            );
            assertThat(conflict.importedCount()).isZero();
            assertThat(conflict.skippedDuplicateCount()).isEqualTo(1);
            assertThat(conflict.errors()).anyMatch(err -> err.contains("changed payload hash"));
        } finally {
            try (Connection adminConn = DriverManager.getConnection(jdbcUrl(), adminUsername(), adminPassword());
                 Statement cleanupStmt = adminConn.createStatement()) {
                cleanupStmt.execute("""
                        DO $$
                        BEGIN
                            IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_ml_ro') THEN
                                REVOKE ALL ON ALL TABLES IN SCHEMA public FROM crickbro_ml_ro;
                                REVOKE ALL ON SCHEMA public FROM crickbro_ml_ro;
                                DROP ROLE crickbro_ml_ro;
                            END IF;
                        END $$;
                        """);
            }
            SecurityContextHolder.clearContext();
        }
    }
}
