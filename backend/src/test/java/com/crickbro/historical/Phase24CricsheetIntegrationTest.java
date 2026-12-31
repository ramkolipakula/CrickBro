package com.crickbro.historical;

import com.crickbro.historical.HistoricalIngestionService.BatchImportResponse;
import com.crickbro.historical.HistoricalIngestionService.ImportEntry;
import com.crickbro.support.JwtTestHelper;
import com.crickbro.support.PostgresIntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class Phase24CricsheetIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private HistoricalIngestionService ingestionService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private com.crickbro.analytics.PhaseAnalyticsService phaseAnalyticsService;

    @Autowired
    private com.crickbro.analytics.PartnershipAnalyticsService partnershipAnalyticsService;

    private void authenticateAdmin() {
        UUID adminId = UUID.fromString("00000000-0000-0000-0000-000000000240");
        Jwt jwt = Jwt.withTokenValue(JwtTestHelper.adminBearerToken(adminId))
                .header("alg", "HS256")
                .subject(adminId.toString())
                .claim("app_metadata", Map.of("role", "admin"))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    private static String oneOverWinJson(
            String matchType,
            String teamType,
            String gender,
            String eventName,
            String teamA,
            String teamB,
            int ballsPerOver,
            String extraInningsField,
            boolean includeRetiredHurt
    ) {
        String inn1Wicket = includeRetiredHurt
                ? ", \"wickets\": [{ \"kind\": \"retired hurt\", \"player_out\": \"A1\" }]"
                : "";
        String inn1Bat2 = includeRetiredHurt ? "A3" : "A1";
        return """
                {
                  "meta": { "data_version": "1.1.0", "created": "2025-04-01", "revision": 1 },
                  "info": {
                    "balls_per_over": %d,
                    "dates": ["2025-04-01"],
                    "event": { "name": "%s", "match_number": 1 },
                    "gender": "%s",
                    "match_type": "%s",
                    "outcome": { "winner": "%s", "by": { "runs": 4 } },
                    "overs": 1,
                    "season": "2025",
                    "team_type": "%s",
                    "teams": ["%s", "%s"],
                    "toss": { "decision": "bat", "winner": "%s" },
                    "venue": "Phase 24 Test Ground"
                  },
                  "innings": [
                    {
                      "team": "%s"%s,
                      "overs": [{
                        "over": 0,
                        "deliveries": [
                          { "batter": "A1", "non_striker": "A2", "bowler": "B1", "runs": { "batter": 4, "extras": 0, "total": 4 }%s },
                          { "batter": "%s", "non_striker": "A2", "bowler": "B1", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "%s", "non_striker": "A2", "bowler": "B1", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "%s", "non_striker": "A2", "bowler": "B1", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "%s", "non_striker": "A2", "bowler": "B1", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "%s", "non_striker": "A2", "bowler": "B1", "runs": { "batter": 0, "extras": 0, "total": 0 } }
                        ]
                      }]
                    },
                    {
                      "team": "%s",
                      "target": { "overs": 1, "runs": 5 },
                      "overs": [{
                        "over": 0,
                        "deliveries": [
                          { "batter": "B2", "non_striker": "B3", "bowler": "A4", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "B2", "non_striker": "B3", "bowler": "A4", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "B2", "non_striker": "B3", "bowler": "A4", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "B2", "non_striker": "B3", "bowler": "A4", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "B2", "non_striker": "B3", "bowler": "A4", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "B2", "non_striker": "B3", "bowler": "A4", "runs": { "batter": 0, "extras": 0, "total": 0 } }
                        ]
                      }]
                    }
                  ]
                }
                """.formatted(
                ballsPerOver, eventName, gender, matchType, teamA, teamType,
                teamA, teamB, teamA, teamA, extraInningsField, inn1Wicket,
                inn1Bat2, inn1Bat2, inn1Bat2, inn1Bat2, inn1Bat2, teamB
        );
    }

    @Test
    void canonicalNumericIdDedupHashNormalizationAndRetiredHurtQueryParity() throws Exception {
        authenticateAdmin();
        try {
            String suffix = String.valueOf(Math.abs(System.nanoTime()) % 10_000_000L);
            String teamA = "P24IplA-" + suffix;
            String teamB = "P24IplB-" + suffix;
            String json = oneOverWinJson("T20", "club", "male", "Indian Premier League", teamA, teamB, 6, "", true);

            BatchImportResponse first = ingestionService.importRawPayloads(
                    List.of(new ImportEntry("ipl_json/" + suffix + ".json", json))
            );
            assertThat(first.errors()).isEmpty();
            assertThat(first.importedCount()).isEqualTo(1);
            UUID matchId = first.importedMatches().get(0).matchId();

            Map<String, Object> row = jdbcTemplate.queryForMap(
                    "SELECT external_match_id, cricsheet_match_id FROM matches WHERE id = ?",
                    matchId
            );
            assertThat(row.get("external_match_id")).isEqualTo(suffix);
            assertThat(row.get("cricsheet_match_id")).isEqualTo(suffix);

            // Re-import under different folder prefix with reformatted whitespace/CRLF/BOM -> exact duplicate
            String reformatted = "\uFEFF  \r\n"
                    + objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(objectMapper.readTree(json))
                        .replace("\n", "\r\n")
                    + "\r\n";
            BatchImportResponse dup = ingestionService.importRawPayloads(
                    List.of(new ImportEntry("chunk_02/" + suffix + ".json", reformatted))
            );
            assertThat(dup.importedCount()).isZero();
            assertThat(dup.skippedDuplicateCount()).isEqualTo(1);
            assertThat(dup.errors()).isEmpty();

            // Modified payload under different folder prefix -> changed-hash conflict, NOT silent duplicate row
            String modified = json.replace("Phase 24 Test Ground", "Altered Ground");
            BatchImportResponse conflict = ingestionService.importRawPayloads(
                    List.of(new ImportEntry("chunk_99/" + suffix + ".json", modified))
            );
            assertThat(conflict.importedCount()).isZero();
            assertThat(conflict.skippedDuplicateCount()).isEqualTo(1);
            assertThat(conflict.errors()).anyMatch(e -> e.contains("changed payload hash"));

            Integer totalRows = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM matches WHERE cricsheet_match_id = ?",
                    Integer.class,
                    suffix
            );
            assertThat(totalRows).isEqualTo(1);

            // HistoricalMatchQueryService must report 0 team wickets (not 1) for RETIRED_HURT
            MvcResult res = mockMvc.perform(get("/api/historical/matches").param("q", teamA))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode arr = objectMapper.readTree(res.getResponse().getContentAsString());
            assertThat(arr.size()).isEqualTo(1);
            JsonNode summaries = arr.get(0).path("inningsSummaries");
            assertThat(summaries.isArray()).isTrue();
            assertThat(summaries.size()).isEqualTo(2);
            assertThat(summaries.get(0).path("runs").asInt()).isEqualTo(4);
            assertThat(summaries.get(0).path("wickets").asInt()).isZero();
            assertThat(summaries.get(0).path("legalBalls").asInt()).isEqualTo(6);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void nonCuratedNoResultZeroDeliveryPreservedButBlockedFromMlWhileUnsupportedQuarantined() throws Exception {
        authenticateAdmin();
        try {
            String tag = UUID.randomUUID().toString().substring(0, 6);
            String iplOk = oneOverWinJson("T20", "club", "male", "Indian Premier League", "OkA-" + tag, "OkB-" + tag, 6, "", false);
            String bbl = oneOverWinJson("T20", "club", "male", "Big Bash League", "BblA-" + tag, "BblB-" + tag, 6, "", false);
            String odm = oneOverWinJson("ODM", "club", "male", "List A Cup", "OdmA-" + tag, "OdmB-" + tag, 6, "", false);
            String womens = oneOverWinJson("T20", "international", "female", "Women's T20I", "WmA-" + tag, "WmB-" + tag, 6, "", false);
            String noResult = oneOverWinJson("ODI", "international", "male", "Bilateral ODI", "NrA-" + tag, "NrB-" + tag, 6, "", false)
                    .replace("\"winner\": \"NrA-" + tag + "\", \"by\": { \"runs\": 4 }", "\"result\": \"no result\"");
            String zeroDel = """
                    {
                      "meta": { "data_version": "1.1.0" },
                      "info": {
                        "balls_per_over": 6,
                        "dates": ["2025-04-02"],
                        "event": { "name": "ICC Men's T20 World Cup" },
                        "gender": "male",
                        "match_type": "IT20",
                        "outcome": { "result": "no result" },
                        "overs": 20,
                        "team_type": "international",
                        "teams": ["ZdA-%s", "ZdB-%s"]
                      },
                      "innings": [{ "team": "ZdA-%s" }]
                    }
                    """.formatted(tag, tag, tag);
            String fiveBall = oneOverWinJson("T20", "club", "male", "Indian Premier League", "FbA-" + tag, "FbB-" + tag, 5, "", false);
            String innPenalty = oneOverWinJson("T20", "club", "male", "Indian Premier League", "IpA-" + tag, "IpB-" + tag, 6,
                    ", \"penalty_runs\": { \"pre\": 5 }", false);

            BatchImportResponse resp = ingestionService.importRawPayloads(List.of(
                    new ImportEntry("ok-" + tag + ".json", iplOk),
                    new ImportEntry("bbl-" + tag + ".json", bbl),
                    new ImportEntry("odm-" + tag + ".json", odm),
                    new ImportEntry("wm-" + tag + ".json", womens),
                    new ImportEntry("nr-" + tag + ".json", noResult),
                    new ImportEntry("zd-" + tag + ".json", zeroDel),
                    new ImportEntry("fb-" + tag + ".json", fiveBall),
                    new ImportEntry("ip-" + tag + ".json", innPenalty)
            ));

            // 6 persisted (1 RECONCILED + 5 preserved EXCLUDED); 2 quarantined UNSUPPORTED_EVENT
            assertThat(resp.importedCount()).isEqualTo(6);
            assertThat(resp.failedCount()).isEqualTo(2);
            assertThat(resp.jobStatus()).isEqualTo("COMPLETED_WITH_ERRORS");

            String covRaw = jdbcTemplate.queryForObject(
                    """
                    SELECT dv.coverage_json
                    FROM dataset_versions dv
                    JOIN ingestion_jobs ij ON ij.dataset_version_id = dv.id
                    WHERE ij.id = ?
                    """,
                    String.class,
                    resp.jobId()
            );
            JsonNode cov = objectMapper.readTree(covRaw);
            assertThat(cov.path("reconciledMatches").asInt()).isEqualTo(1);
            assertThat(cov.path("excludedRecords").asInt()).isEqualTo(5);
            assertThat(cov.path("unsupportedEventQuarantined").asInt()).isEqualTo(2);
            assertThat(cov.path("reconciledMatchIds").size()).isEqualTo(1);
            assertThat(cov.path("preservedExcludedMatchIds").size()).isEqualTo(5);
            assertThat(cov.path("byFormat").path("IPL").path("unsupportedEventQuarantined").asInt()).isEqualTo(2);
            assertThat(cov.path("byFormat").path("T20_DOMESTIC").path("excludedRecords").asInt()).isEqualTo(1);
            assertThat(cov.path("byFormat").path("ODM").path("excludedRecords").asInt()).isEqualTo(1);
            assertThat(cov.path("byFormat").path("WOMENS").path("excludedRecords").asInt()).isEqualTo(1);

            String reconciledId = cov.path("reconciledMatchIds").get(0).asText();
            assertThat(cov.path("reconciledMatchBuckets").path(reconciledId).asText()).isEqualTo("IPL");

            // Confirm production CANONICAL_SNAPSHOT_SQL and CANONICAL_BOWLING_OVER_SQL execute under crickbro_ml_ro
            try (java.sql.Connection adminConn = java.sql.DriverManager.getConnection(jdbcUrl(), adminUsername(), adminPassword());
                 java.sql.Statement stmt = adminConn.createStatement()) {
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
            Path dbPyPath = Files.exists(Path.of("../ml/src/crickbro_ml/db.py"))
                    ? Path.of("../ml/src/crickbro_ml/db.py")
                    : Path.of("ml/src/crickbro_ml/db.py");
            String dbPyContent = Files.readString(dbPyPath);
            Matcher snapM = Pattern.compile("CANONICAL_SNAPSHOT_SQL\\s*=\\s*\"\"\"(.*?)\"\"\"", Pattern.DOTALL).matcher(dbPyContent);
            Matcher bowlM = Pattern.compile("CANONICAL_BOWLING_OVER_SQL\\s*=\\s*\"\"\"(.*?)\"\"\"", Pattern.DOTALL).matcher(dbPyContent);
            assertThat(snapM.find()).isTrue();
            assertThat(bowlM.find()).isTrue();
            String snapshotSql = snapM.group(1).trim();
            String bowlingSql = bowlM.group(1).trim();
            List<String> eligibleIds = new java.util.ArrayList<>();
            List<String> bowlingIds = new java.util.ArrayList<>();
            try (java.sql.Connection roConn = java.sql.DriverManager.getConnection(jdbcUrl(), "crickbro_ml_ro", "crickbro_ml_ro_test");
                 java.sql.Statement roStmt = roConn.createStatement()) {
                try (java.sql.ResultSet rs = roStmt.executeQuery(snapshotSql)) {
                    while (rs.next()) eligibleIds.add(rs.getString("match_id"));
                }
                try (java.sql.ResultSet rs = roStmt.executeQuery(bowlingSql)) {
                    while (rs.next()) bowlingIds.add(rs.getString("match_id"));
                }
            } finally {
                try (java.sql.Connection adminConn = java.sql.DriverManager.getConnection(jdbcUrl(), adminUsername(), adminPassword());
                     java.sql.Statement cleanup = adminConn.createStatement()) {
                    cleanup.execute("""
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
            }
            assertThat(eligibleIds).contains(reconciledId);
            assertThat(bowlingIds).contains(reconciledId);
            assertThat(cov.path("mlEligibleMatches").asInt()).isEqualTo(1);
            assertThat(cov.path("mlEligibleMatchIds").get(0).asText()).isEqualTo(reconciledId);
            assertThat(cov.path("preservedExclusionReasons").size()).isEqualTo(5);
            for (JsonNode exclId : cov.path("preservedExcludedMatchIds")) {
                assertThat(eligibleIds).doesNotContain(exclId.asText());
                assertThat(bowlingIds).doesNotContain(exclId.asText());
            }
            // /api/historical/datasets surfaces explicit separated counts
            MvcResult dsRes = mockMvc.perform(get("/api/historical/datasets"))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode dsList = objectMapper.readTree(dsRes.getResponse().getContentAsString());
            boolean foundBatchDs = false;
            for (JsonNode ds : dsList) {
                if (ds.path("coverage").path("jobId").asText().equals(resp.jobId().toString())) {
                    foundBatchDs = true;
                    assertThat(ds.path("matchesCount").asInt()).isEqualTo(6);
                    assertThat(ds.path("reconciledMatches").asInt()).isEqualTo(1);
                    assertThat(ds.path("preservedExcludedMatches").asInt()).isEqualTo(5);
                    assertThat(ds.path("unsupportedEventQuarantined").asInt()).isEqualTo(2);
                    assertThat(ds.path("mlEligibleMatches").asInt()).isEqualTo(1);
                }
            }
            assertThat(foundBatchDs).isTrue();
            // Quarantined matches must not exist in matches table
            Integer quarantinedRows = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM matches WHERE team_a IN (?, ?)",
                    Integer.class, "FbA-" + tag, "IpA-" + tag
            );
            assertThat(quarantinedRows).isZero();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void authenticTieEliminatorPreservedAndConcurrentSameHashDifferentNamesAndHomonymsSafe() throws Exception {
        authenticateAdmin();
        try {
            String tag = UUID.randomUUID().toString().substring(0, 6);
            String tieJson = """
                    {
                      "meta": { "data_version": "1.1.0" },
                      "info": {
                        "balls_per_over": 6,
                        "dates": ["2025-04-10"],
                        "event": { "name": "Indian Premier League", "match_number": 12 },
                        "gender": "male",
                        "match_type": "T20",
                        "outcome": { "result": "tie", "eliminator": "TieB-%s" },
                        "overs": 1,
                        "registry": { "people": { "Shared Name": "reg-p1-%s", "Other Player": "reg-p2-%s" } },
                        "team_type": "club",
                        "teams": ["TieA-%s", "TieB-%s"],
                        "venue": "Tie Stadium"
                      },
                      "innings": [
                        {
                          "team": "TieA-%s",
                          "overs": [{ "over": 0, "deliveries": [
                            { "batter": "Shared Name", "non_striker": "Other Player", "bowler": "B1-%s", "runs": { "batter": 1, "extras": 0, "total": 1 } },
                            { "batter": "Other Player", "non_striker": "Shared Name", "bowler": "B1-%s", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "Other Player", "non_striker": "Shared Name", "bowler": "B1-%s", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "Other Player", "non_striker": "Shared Name", "bowler": "B1-%s", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "Other Player", "non_striker": "Shared Name", "bowler": "B1-%s", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "Other Player", "non_striker": "Shared Name", "bowler": "B1-%s", "runs": { "batter": 0, "extras": 0, "total": 0 } }
                          ]}]
                        },
                        {
                          "team": "TieB-%s",
                          "target": { "overs": 1, "runs": 2 },
                          "overs": [{ "over": 0, "deliveries": [
                            { "batter": "B2-%s", "non_striker": "B3-%s", "bowler": "A1-%s", "runs": { "batter": 1, "extras": 0, "total": 1 } },
                            { "batter": "B3-%s", "non_striker": "B2-%s", "bowler": "A1-%s", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "B3-%s", "non_striker": "B2-%s", "bowler": "A1-%s", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "B3-%s", "non_striker": "B2-%s", "bowler": "A1-%s", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "B3-%s", "non_striker": "B2-%s", "bowler": "A1-%s", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "B3-%s", "non_striker": "B2-%s", "bowler": "A1-%s", "runs": { "batter": 0, "extras": 0, "total": 0 } }
                          ]}]
                        }
                      ]
                    }
                    """.formatted(
                    tag, tag, tag, tag, tag,
                    tag, tag, tag, tag, tag, tag, tag,
                    tag, tag, tag, tag, tag, tag, tag, tag, tag, tag, tag, tag, tag, tag, tag, tag, tag, tag, tag
            );

            ExecutorService pool = Executors.newFixedThreadPool(2);
            CountDownLatch ready = new CountDownLatch(2);
            Callable<BatchImportResponse> taskA = () -> {
                authenticateAdmin();
                ready.countDown();
                ready.await(5, TimeUnit.SECONDS);
                return ingestionService.importRawPayloads(List.of(new ImportEntry("tie-alpha-" + tag + ".json", tieJson)));
            };
            Callable<BatchImportResponse> taskB = () -> {
                authenticateAdmin();
                ready.countDown();
                ready.await(5, TimeUnit.SECONDS);
                return ingestionService.importRawPayloads(List.of(new ImportEntry("tie-zeta-" + tag + ".json", tieJson)));
            };
            Future<BatchImportResponse> f1 = pool.submit(taskA);
            Future<BatchImportResponse> f2 = pool.submit(taskB);
            BatchImportResponse r1 = f1.get(15, TimeUnit.SECONDS);
            BatchImportResponse r2 = f2.get(15, TimeUnit.SECONDS);
            pool.shutdown();

            assertThat(r1.importedCount() + r2.importedCount()).isEqualTo(1);
            assertThat(r1.skippedDuplicateCount() + r2.skippedDuplicateCount()).isEqualTo(1);
            UUID tieId = r1.importedCount() == 1 ? r1.importedMatches().get(0).matchId() : r2.importedMatches().get(0).matchId();

            Map<String, Object> tieRow = jdbcTemplate.queryForMap(
                    "SELECT outcome_type, winner_team, result_summary FROM matches WHERE id = ?", tieId);
            assertThat(tieRow.get("outcome_type")).isEqualTo("TIE");
            assertThat(tieRow.get("winner_team")).isNull();
            assertThat(tieRow.get("result_summary").toString()).contains("TieB-" + tag);

            // Register a second distinct player with the SAME normalized name ("Shared Name") under a different registry ID
            String homonymName = "Homonym " + tag;
            String hom1 = oneOverWinJson("T20", "club", "male", "Indian Premier League", "HomA1-" + tag, "HomB1-" + tag, 6, "", false)
                    .replace("\"batter\": \"A1\"", "\"batter\": \"" + homonymName + "\"")
                    .replace("\"venue\": \"Phase 24 Test Ground\"", "\"registry\": {\"people\": {\"" + homonymName + "\": \"hom-id-1-" + tag + "\"}}, \"venue\": \"H1\"");
            String hom2 = oneOverWinJson("T20", "club", "male", "Indian Premier League", "HomA2-" + tag, "HomB2-" + tag, 6, "", false)
                    .replace("\"batter\": \"A1\"", "\"batter\": \"" + homonymName + "\"")
                    .replace("\"venue\": \"Phase 24 Test Ground\"", "\"registry\": {\"people\": {\"" + homonymName + "\": \"hom-id-2-" + tag + "\"}}, \"venue\": \"H2\"");
            String homNoReg = oneOverWinJson("T20", "club", "male", "Indian Premier League", "HomA3-" + tag, "HomB3-" + tag, 6, "", false)
                    .replace("\"batter\": \"A1\"", "\"batter\": \"" + homonymName + "\"")
                    .replace("\"venue\": \"Phase 24 Test Ground\"", "\"venue\": \"H3\"");

            assertThat(ingestionService.importRawPayloads(List.of(new ImportEntry("hom1-" + tag + ".json", hom1))).importedCount()).isEqualTo(1);
            assertThat(ingestionService.importRawPayloads(List.of(new ImportEntry("hom2-" + tag + ".json", hom2))).importedCount()).isEqualTo(1);
            BatchImportResponse hom3Res = ingestionService.importRawPayloads(List.of(new ImportEntry("hom3-" + tag + ".json", homNoReg)));
            assertThat(hom3Res.importedCount()).isEqualTo(1);
            UUID hom3MatchId = hom3Res.importedMatches().get(0).matchId();

            // batter_player_id MUST stay NULL on ambiguous homonym lookup without cricsheet_person_id
            UUID batterPlayerId = jdbcTemplate.queryForObject(
                    "SELECT batter_player_id FROM ball_events WHERE match_id = ? AND innings_number = 1 AND event_sequence = 1",
                    UUID.class, hom3MatchId
            );
            assertThat(batterPlayerId).isNull();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static String validPositiveTag(long seed) {
        return String.valueOf(100_000L + Math.floorMod(seed, 899_999L));
    }

    @Test
    void fixtureTagsNeverProduceLeadingZeroJsonIntegers() throws Exception {
        com.fasterxml.jackson.databind.ObjectMapper strictMapper = new com.fasterxml.jackson.databind.ObjectMapper();
        for (long seed : new long[]{0L, 1L, 100_000L, 899_999L, 1_000_000L, 1_000_001L, Long.MIN_VALUE, Long.MAX_VALUE}) {
            String tag = validPositiveTag(seed);
            assertThat(tag).matches("^[1-9][0-9]{5}$");
            String json = oneOverWinJson("T20", "club", "male", "Indian Premier League", "TA-" + tag, "TB-" + tag, 6, "", false)
                    .replace("\"match_number\": 1", "\"match_number\": " + tag);
            assertThat(strictMapper.readTree(json).path("info").path("event").path("match_number").asInt())
                    .isEqualTo(Integer.parseInt(tag));
        }
    }

    @Test
    void round2RenamedIdNaturalKeyConflictUnlinkedHomonymRetryLinkageAndRetiredHurtAnalytics() throws Exception {
        authenticateAdmin();
        try {
            String numId = String.valueOf(200_000_000L + Math.floorMod(System.nanoTime(), 99_999_999L));
            String tag = validPositiveTag(Long.parseLong(numId));
            String teamA = "R2A-" + tag;
            String teamB = "R2B-" + tag;
            String baseJson = oneOverWinJson("T20", "club", "male", "Indian Premier League", teamA, teamB, 6, "", true)
                    .replace("\"match_number\": 1", "\"match_number\": " + tag);

            BatchImportResponse first = ingestionService.importRawPayloads(
                    List.of(new ImportEntry("ipl_json/" + numId + ".json", baseJson))
            );
            assertThat(first.importedCount()).isEqualTo(1);
            UUID firstId = first.importedMatches().get(0).matchId();

            // 1. Renamed non-numeric stem (<num>_v2.json) with modified payload -> changed-payload conflict, no duplicate row!
            String modJson1 = baseJson.replace("Phase 24 Test Ground", "Renamed V2 Ground");
            BatchImportResponse renamedConflict = ingestionService.importRawPayloads(
                    List.of(new ImportEntry("alt/" + numId + "_v2.json", modJson1))
            );
            assertThat(renamedConflict.importedCount()).isZero();
            assertThat(renamedConflict.skippedDuplicateCount()).isEqualTo(1);
            assertThat(renamedConflict.jobStatus()).isEqualTo("FAILED");
            assertThat(renamedConflict.errors()).anyMatch(e -> e.contains("changed payload hash"));

            // 2. Unrelated filename matching natural key (date, format, teams, match_number) with modified payload -> conflict!
            String modJson2 = baseJson.replace("Phase 24 Test Ground", "Completely Renamed Ground");
            BatchImportResponse natConflict = ingestionService.importRawPayloads(
                    List.of(new ImportEntry("totally-unrelated-name-" + tag + ".json", modJson2))
            );
            assertThat(natConflict.importedCount()).isZero();
            assertThat(natConflict.skippedDuplicateCount()).isEqualTo(1);
            assertThat(natConflict.jobStatus()).isEqualTo("FAILED");
            assertThat(natConflict.errors()).anyMatch(e -> e.contains("changed payload hash"));

            Integer matchRowCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM matches WHERE team_a = ? AND team_b = ?", Integer.class, teamA, teamB);
            assertThat(matchRowCount).isEqualTo(1);

            // 3. PhaseAnalyticsService & PartnershipAnalyticsService exclude RETIRED_HURT from wickets / wicket_num
            var phaseReport = phaseAnalyticsService.analyzeArchive("T20", null, teamA, null, null, null, null, null);
            int totalPhaseWickets = phaseReport.phases().stream().mapToInt(p -> p.wickets()).sum();
            assertThat(totalPhaseWickets).isZero();
            var partReport = partnershipAnalyticsService.analyzeArchive("T20", null, teamA, null, null, 0, 10);
            assertThat(partReport.highestPartnerships()).isNotEmpty();
            assertThat(partReport.highestPartnerships()).allMatch(s -> s.wicketNumber() == 1);

            // 4. Unlinked homonym player MUST NOT be overwritten when a registry-tagged homonym arrives later
            String unlinkedName = "UnlinkedHom " + tag;
            String unlinkedMatch = oneOverWinJson("T20", "club", "male", "Indian Premier League", "UhA1-" + tag, "UhB1-" + tag, 6, "", false)
                    .replace("\"batter\": \"A1\"", "\"batter\": \"" + unlinkedName + "\"")
                    .replace("\"venue\": \"Phase 24 Test Ground\"", "\"venue\": \"UH1\"");
            String regHomMatch = oneOverWinJson("T20", "club", "male", "Indian Premier League", "UhA2-" + tag, "UhB2-" + tag, 6, "", false)
                    .replace("\"batter\": \"A1\"", "\"batter\": \"" + unlinkedName + "\"")
                    .replace("\"venue\": \"Phase 24 Test Ground\"", "\"registry\": {\"people\": {\"" + unlinkedName + "\": \"reg-uh-" + tag + "\"}}, \"venue\": \"UH2\"");
            BatchImportResponse uh1 = ingestionService.importRawPayloads(List.of(new ImportEntry("uh1-" + tag + ".json", unlinkedMatch)));
            BatchImportResponse uh2 = ingestionService.importRawPayloads(List.of(new ImportEntry("uh2-" + tag + ".json", regHomMatch)));
            assertThat(uh1.importedCount()).isEqualTo(1);
            assertThat(uh2.importedCount()).isEqualTo(1);
            Integer distinctPlayers = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM players WHERE normalized_name = ?", Integer.class, unlinkedName.toLowerCase());
            assertThat(distinctPlayers).isEqualTo(2);

            // 5. Duplicate-only union retry combining matches from separate prior batches links existing dataset_version
            BatchImportResponse unionDup = ingestionService.importRawPayloads(List.of(
                    new ImportEntry("ipl_json/" + numId + ".json", baseJson)
            ));
            assertThat(unionDup.skippedDuplicateCount()).isEqualTo(1);
            UUID linkedDv = jdbcTemplate.queryForObject(
                    "SELECT dataset_version_id FROM ingestion_jobs WHERE id = ?", UUID.class, unionDup.jobId());
            assertThat(linkedDv).isNotNull();

            // 6. TIE match is in reconciledMatchIds but NOT in mlEligibleMatchIds
            String cleanTie = """
                    {
                      "meta": { "data_version": "1.1.0" },
                      "info": {
                        "balls_per_over": 6, "dates": ["2025-04-12"],
                        "event": { "name": "Indian Premier League", "match_number": 99 },
                        "gender": "male", "match_type": "T20",
                        "outcome": { "result": "tie", "eliminator": "Tie2B-%s" },
                        "overs": 1, "team_type": "club", "teams": ["Tie2A-%s", "Tie2B-%s"], "venue": "T2"
                      },
                      "innings": [
                        { "team": "Tie2A-%s", "overs": [{ "over": 0, "deliveries": [
                          { "batter": "X1", "non_striker": "X2", "bowler": "Y1", "runs": { "batter": 1, "extras": 0, "total": 1 } },
                          { "batter": "X2", "non_striker": "X1", "bowler": "Y1", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "X2", "non_striker": "X1", "bowler": "Y1", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "X2", "non_striker": "X1", "bowler": "Y1", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "X2", "non_striker": "X1", "bowler": "Y1", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "X2", "non_striker": "X1", "bowler": "Y1", "runs": { "batter": 0, "extras": 0, "total": 0 } }
                        ]}] },
                        { "team": "Tie2B-%s", "target": { "overs": 1, "runs": 2 }, "overs": [{ "over": 0, "deliveries": [
                          { "batter": "Y2", "non_striker": "Y3", "bowler": "X3", "runs": { "batter": 1, "extras": 0, "total": 1 } },
                          { "batter": "Y3", "non_striker": "Y2", "bowler": "X3", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "Y3", "non_striker": "Y2", "bowler": "X3", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "Y3", "non_striker": "Y2", "bowler": "X3", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "Y3", "non_striker": "Y2", "bowler": "X3", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "Y3", "non_striker": "Y2", "bowler": "X3", "runs": { "batter": 0, "extras": 0, "total": 0 } }
                        ]}] }
                      ]
                    }
                    """.formatted(tag, tag, tag, tag, tag);
            BatchImportResponse tieBatch = ingestionService.importRawPayloads(List.of(new ImportEntry("tie2-" + tag + ".json", cleanTie)));
            assertThat(tieBatch.importedCount()).isEqualTo(1);
            JsonNode tieCov = objectMapper.readTree(jdbcTemplate.queryForObject(
                    "SELECT dv.coverage_json FROM dataset_versions dv JOIN ingestion_jobs ij ON ij.dataset_version_id = dv.id WHERE ij.id = ?",
                    String.class, tieBatch.jobId()));
            assertThat(tieCov.path("reconciledMatches").asInt()).isEqualTo(1);
            assertThat(tieCov.path("mlEligibleMatches").asInt()).isZero();
            assertThat(tieCov.path("mlEligibleMatchIds").size()).isZero();

            // 7. DB constraint failure (season > VARCHAR(32)) classified as CRITICAL_MISMATCH, never EXCLUDED
            String badSeason = baseJson
                    .replace("\"match_number\": " + tag, "\"match_number\": " + (tag + "8"))
                    .replace("\"season\": \"2025\"", "\"season\": \"" + "2025-".repeat(12) + "\"")
                    .replace(teamA, "BadSA-" + tag).replace(teamB, "BadSB-" + tag);
            BatchImportResponse badSeasonRes = ingestionService.importRawPayloads(List.of(new ImportEntry("badseason-" + tag + ".json", badSeason)));
            assertThat(badSeasonRes.failedCount()).isEqualTo(1);
            JsonNode bsCov = objectMapper.readTree(jdbcTemplate.queryForObject(
                    "SELECT dv.coverage_json FROM dataset_versions dv JOIN ingestion_jobs ij ON ij.dataset_version_id = dv.id WHERE ij.id = ?",
                    String.class, badSeasonRes.jobId()));
            assertThat(bsCov.path("criticalMismatches").asInt()).isEqualTo(1);
            assertThat(bsCov.path("excludedRecords").asInt()).isZero();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void finalClosureReversedUploadOrderConcurrencySecondaryKeyAndPast200RetryLinkage() throws Exception {
        authenticateAdmin();
        try {
            // 1. Reversed upload order: 1082591_v2.json FIRST -> 1082591.json SECOND (same & modified payloads)
            String numId = String.valueOf(300_000_000L + Math.floorMod(System.nanoTime(), 99_999_999L));
            String tag = validPositiveTag(Long.parseLong(numId));
            String tA = "RevA-" + tag;
            String tB = "RevB-" + tag;
            String baseJson = oneOverWinJson("T20", "club", "male", "Indian Premier League", tA, tB, 6, "", false)
                    .replace("\"match_number\": 1", "\"match_number\": " + tag);
            String modJson = baseJson.replace("Phase 24 Test Ground", "Modified Second Upload Ground");

            BatchImportResponse firstRev = ingestionService.importRawPayloads(
                    List.of(new ImportEntry("alt/" + numId + "_v2.json", baseJson))
            );
            assertThat(firstRev.importedCount()).withFailMessage("firstRev=%s", firstRev).isEqualTo(1);
            assertThat(firstRev.jobStatus()).isEqualTo("COMPLETED");

            BatchImportResponse dupRev = ingestionService.importRawPayloads(
                    List.of(new ImportEntry("ipl_json/" + numId + ".json", baseJson))
            );
            assertThat(dupRev.importedCount()).isZero();
            assertThat(dupRev.skippedDuplicateCount()).isEqualTo(1);
            assertThat(dupRev.jobStatus()).isEqualTo("COMPLETED");

            BatchImportResponse conflictRev = ingestionService.importRawPayloads(
                    List.of(new ImportEntry("ipl_json/" + numId + ".json", modJson))
            );
            assertThat(conflictRev.importedCount()).isZero();
            assertThat(conflictRev.skippedDuplicateCount()).isEqualTo(1);
            assertThat(conflictRev.jobStatus()).isEqualTo("FAILED");
            assertThat(conflictRev.errors()).anyMatch(e -> e.contains("changed payload hash"));
            JsonNode revConflictCov = objectMapper.readTree(jdbcTemplate.queryForObject(
                    "SELECT dv.coverage_json FROM dataset_versions dv JOIN ingestion_jobs ij ON ij.dataset_version_id = dv.id WHERE ij.id = ?",
                    String.class, conflictRev.jobId()));
            assertThat(revConflictCov.path("duplicateConflicts").asInt()).isEqualTo(1);
            assertThat(revConflictCov.path("reconciledMatchIds").size()).isZero();

            // 1b. 10x numeric ID (e.g., <numId>0.json) MUST NOT collide with <numId>_v2.json
            String tenXJson = oneOverWinJson("T20", "club", "male", "Indian Premier League", "TenA-" + tag, "TenB-" + tag, 6, "", false)
                    .replace("\"match_number\": 1", "\"match_number\": " + tag + "0");
            BatchImportResponse tenX = ingestionService.importRawPayloads(
                    List.of(new ImportEntry("ipl_json/" + numId + "0.json", tenXJson))
            );
            assertThat(tenX.importedCount()).isEqualTo(1);

            Integer revCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM matches WHERE team_a = ? AND team_b = ?", Integer.class, tA, tB);
            assertThat(revCount).isEqualTo(1);

            // 2. Concurrent race between <raceId>_v2.json and <raceId>.json with modified payloads
            String raceId = String.valueOf(400_000_000L + Math.floorMod(System.nanoTime(), 99_999_999L));
            String rTag = validPositiveTag(Long.parseLong(raceId));
            String rJsonA = oneOverWinJson("T20", "club", "male", "Indian Premier League", "RcA-" + rTag, "RcB-" + rTag, 6, "", false)
                    .replace("\"match_number\": 1", "\"match_number\": " + rTag);
            String rJsonB = rJsonA.replace("Phase 24 Test Ground", "Concurrent Variant Ground");
            ExecutorService pool = Executors.newFixedThreadPool(2);
            CountDownLatch ready = new CountDownLatch(2);
            Callable<BatchImportResponse> raceV2 = () -> {
                authenticateAdmin();
                ready.countDown();
                ready.await(5, TimeUnit.SECONDS);
                return ingestionService.importRawPayloads(List.of(new ImportEntry(raceId + "_v2.json", rJsonA)));
            };
            Callable<BatchImportResponse> raceCanon = () -> {
                authenticateAdmin();
                ready.countDown();
                ready.await(5, TimeUnit.SECONDS);
                return ingestionService.importRawPayloads(List.of(new ImportEntry(raceId + ".json", rJsonB)));
            };
            Future<BatchImportResponse> rf1 = pool.submit(raceV2);
            Future<BatchImportResponse> rf2 = pool.submit(raceCanon);
            BatchImportResponse rr1 = rf1.get(15, TimeUnit.SECONDS);
            BatchImportResponse rr2 = rf2.get(15, TimeUnit.SECONDS);
            pool.shutdown();

            assertThat(rr1.importedCount() + rr2.importedCount()).isEqualTo(1);
            assertThat(rr1.skippedDuplicateCount() + rr2.skippedDuplicateCount()).isEqualTo(1);
            BatchImportResponse loser = rr1.importedCount() == 0 ? rr1 : rr2;
            assertThat(loser.jobStatus()).isEqualTo("FAILED");
            assertThat(loser.errors()).anyMatch(e -> e.contains("changed payload hash"));
            Integer raceRows = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM matches WHERE team_a = ? AND team_b = ?",
                    Integer.class, "RcA-" + rTag, "RcB-" + rTag
            );
            assertThat(raceRows).isEqualTo(1);

            // 3. Unrelated filenames with ABSENT match_number match secondary natural key (conflict);
            //    distinct pure numeric Cricsheet IDs without match_number (doubleheader) both succeed!
            String nnJson = oneOverWinJson("T20", "club", "male", "Indian Premier League", "NnA-" + tag, "NnB-" + tag, 6, "", false)
                    .replace(", \"match_number\": 1", "");
            String nnMod = nnJson.replace("Phase 24 Test Ground", "Renamed NoNumber Ground");
            assertThat(ingestionService.importRawPayloads(
                    List.of(new ImportEntry("arbitrary-first-" + tag + ".json", nnJson))
            ).importedCount()).isEqualTo(1);
            BatchImportResponse nnConflict = ingestionService.importRawPayloads(
                    List.of(new ImportEntry("completely-different-second-" + tag + ".json", nnMod))
            );
            assertThat(nnConflict.importedCount()).isZero();
            assertThat(nnConflict.skippedDuplicateCount()).isEqualTo(1);
            assertThat(nnConflict.jobStatus()).isEqualTo("FAILED");
            assertThat(nnConflict.errors()).anyMatch(e -> e.contains("changed payload hash"));

            String dh1Id = String.valueOf(500_000_000L + Math.abs(System.nanoTime()) % 49_999_999L);
            String dh2Id = String.valueOf(Long.parseLong(dh1Id) + 1);
            String dhJson1 = oneOverWinJson("T20", "club", "male", "Indian Premier League", "DhA-" + tag, "DhB-" + tag, 6, "", false)
                    .replace(", \"match_number\": 1", "");
            String dhJson2 = dhJson1.replace("Phase 24 Test Ground", "Doubleheader Game 2");
            assertThat(ingestionService.importRawPayloads(List.of(new ImportEntry(dh1Id + ".json", dhJson1))).importedCount()).isEqualTo(1);
            assertThat(ingestionService.importRawPayloads(List.of(new ImportEntry(dh2Id + ".json", dhJson2))).importedCount()).isEqualTo(1);

            // 4. Duplicate-only retry MUST find its containing dataset_version even past 205 newer dataset_versions rows
            String oldA = oneOverWinJson("T20", "club", "male", "Indian Premier League", "OldA-" + tag, "OldB-" + tag, 6, "", false)
                    .replace("\"match_number\": 1", "\"match_number\": 701");
            String oldB = oneOverWinJson("T20", "club", "male", "Indian Premier League", "OldC-" + tag, "OldD-" + tag, 6, "", false)
                    .replace("\"match_number\": 1", "\"match_number\": 702");
            BatchImportResponse pairBatch = ingestionService.importRawPayloads(List.of(
                    new ImportEntry("pair-a-" + tag + ".json", oldA),
                    new ImportEntry("pair-b-" + tag + ".json", oldB)
            ));
            assertThat(pairBatch.importedCount()).isEqualTo(2);
            UUID pairDvId = jdbcTemplate.queryForObject(
                    "SELECT dataset_version_id FROM ingestion_jobs WHERE id = ?", UUID.class, pairBatch.jobId());
            assertThat(pairDvId).isNotNull();

            // Insert 205 synthetic newer CRICSHEET dataset_versions rows to blow past the old LIMIT 200
            java.time.OffsetDateTime futureBase = java.time.OffsetDateTime.now().plusMinutes(10);
            for (int i = 0; i < 205; i++) {
                jdbcTemplate.update(
                        """
                        INSERT INTO dataset_versions (id, version_tag, source_name, manifest_sha256, matches_count, ball_events_count, super_over_innings_count, coverage_json, created_at)
                        VALUES (?, ?, 'CRICSHEET', ?, 1, 12, 0, '{"reconciledMatchIds":[]}', ?)
                        """,
                        UUID.randomUUID(),
                        "synth-past200-" + tag + "-" + i,
                        "0".repeat(64),
                        futureBase.plusSeconds(i)
                );
            }
            // Retry ONLY oldA (so single-file dupVersionTag misses and PostgreSQL jsonb_exists_all MUST find pairDvId)
            BatchImportResponse past200Retry = ingestionService.importRawPayloads(
                    List.of(new ImportEntry("pair-a-" + tag + ".json", oldA))
            );
            assertThat(past200Retry.skippedDuplicateCount()).isEqualTo(1);
            assertThat(past200Retry.jobStatus()).isEqualTo("COMPLETED");
            UUID linkedPast200 = jdbcTemplate.queryForObject(
                    "SELECT dataset_version_id FROM ingestion_jobs WHERE id = ?", UUID.class, past200Retry.jobId());
            assertThat(linkedPast200).isEqualTo(pairDvId);

            // 5. Unlinked duplicate-only retry (match exists without any containing dataset_version) -> FAILED explicitly
            String orphanExt = "orphan-dup-" + tag;
            String orphanJson = oneOverWinJson("T20", "club", "male", "Indian Premier League", "OrA-" + tag, "OrB-" + tag, 6, "", false)
                    .replace("\"match_number\": 1", "\"match_number\": 801");
            String orphanSha = com.crickbro.service.CricsheetParser.computeCanonicalJsonSha256(objectMapper.readTree(orphanJson));
            jdbcTemplate.update(
                    """
                    INSERT INTO matches (id, team_a, team_b, batting_first_team, match_date, overs_per_innings, format,
                                         outcome_type, source, external_match_id, payload_sha256, canonical_archive, visibility, created_at, updated_at)
                    VALUES (?, ?, ?, ?, '2025-04-01', 1, 'T20', 'WIN', 'CRICSHEET_ARCHIVE', ?, ?, TRUE, 'PUBLIC', NOW(), NOW())
                    """,
                    UUID.randomUUID(), "OrA-" + tag, "OrB-" + tag, "OrA-" + tag, orphanExt, orphanSha
            );
            BatchImportResponse unlinkedRetry = ingestionService.importRawPayloads(
                    List.of(new ImportEntry(orphanExt + ".json", orphanJson))
            );
            assertThat(unlinkedRetry.skippedDuplicateCount()).isEqualTo(1);
            assertThat(unlinkedRetry.jobStatus()).isEqualTo("FAILED");
            String unlinkedErr = jdbcTemplate.queryForObject(
                    "SELECT error_message FROM ingestion_jobs WHERE id = ?", String.class, unlinkedRetry.jobId());
            assertThat(unlinkedErr).contains("could not be linked");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
