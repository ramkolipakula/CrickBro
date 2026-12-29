package com.crickbro.historical;

import com.crickbro.historical.HistoricalIngestionService.BatchImportResponse;
import com.crickbro.historical.HistoricalIngestionService.ImportEntry;
import com.crickbro.service.CricsheetParser;
import com.crickbro.service.MatchService;
import com.crickbro.support.PostgresIntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * End-to-end Tier 2 historical ingestion tests against real PostgreSQL V1-V12
 * using authentic Cricsheet archive payloads plus deterministic malformed/rollback/concurrency cases.
 */
@SpringBootTest
class Tier2HistoricalIngestionIntegrationTest extends PostgresIntegrationTestSupport {

    private static final Path IPL_ZIP = Path.of("D:/CrickBro-data/cricsheet/phase24d/ipl_json.zip");
    private static final Path T20I_ZIP = Path.of("D:/CrickBro-data/cricsheet/phase24d/t20i/t20s_male_json.zip");

    @Autowired
    private HistoricalIngestionService ingestionService;

    @Autowired
    private CricsheetParser cricsheetParser;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MatchService matchService;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager txManager;

    private static String readZipEntry(Path zipPath, String entryName) throws Exception {
        try (ZipFile zf = new ZipFile(zipPath.toFile())) {
            ZipEntry entry = zf.getEntry(entryName);
            if (entry == null) {
                throw new IllegalStateException("Entry not found in " + zipPath + ": " + entryName);
            }
            return new String(zf.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private void cleanupMatch(UUID matchId) {
        cleanupMatch(matchId, null);
    }

    private void cleanupMatch(UUID matchId, UUID jobId) {
        if (jobId != null) {
            List<UUID> dvIds = jdbcTemplate.query(
                    "SELECT dataset_version_id FROM ingestion_jobs WHERE id = ? AND dataset_version_id IS NOT NULL",
                    (rs, rowNum) -> rs.getObject("dataset_version_id", UUID.class),
                    jobId
            );
            jdbcTemplate.update("DELETE FROM ingestion_jobs WHERE id = ?", jobId);
            for (UUID dvId : dvIds) {
                jdbcTemplate.update(
                        "DELETE FROM dataset_versions WHERE id = ? AND NOT EXISTS (SELECT 1 FROM ingestion_jobs WHERE dataset_version_id = ?)",
                        dvId, dvId
                );
            }
        }
        if (matchId != null) {
            jdbcTemplate.update("DELETE FROM matches WHERE id = ?", matchId);
        }
    }

    @Test
    void normalAuthenticMatchLeavesTier2FieldsCleanAndUnrevisedTargetOversNull() throws Exception {
        Assumptions.assumeTrue(Files.exists(IPL_ZIP), "IPL Cricsheet archive unavailable");
        // 1082591.json is a clean reconciled IPL match with target.overs=20 == info.overs=20
        String json = readZipEntry(IPL_ZIP, "1082591.json");
        BatchImportResponse resp = ingestionService.importRawPayloads(List.of(new ImportEntry("1082591.json", json)));
        assertThat(resp.importedCount()).isEqualTo(1);
        assertThat(resp.failedCount()).isZero();
        UUID matchId = resp.importedMatches().get(0).matchId();
        try {
            assertThat(jdbcTemplate.queryForObject("SELECT outcome_method FROM matches WHERE id = ?", String.class, matchId))
                    .isNull();
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM innings WHERE match_id = ? AND revised_max_legal_balls IS NOT NULL",
                    Integer.class, matchId)).isZero();
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM match_replacements WHERE match_id = ?",
                    Integer.class, matchId)).isZero();
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM ball_events WHERE match_id = ? AND non_boundary = TRUE",
                    Integer.class, matchId)).isZero();
        } finally {
            cleanupMatch(matchId, resp.jobId());
        }
    }

    @Test
    void authenticMultiImpactPlayerReplacementPersistsDeterministicallyWithPlayerIdsAndIsIdempotent() throws Exception {
        Assumptions.assumeTrue(Files.exists(IPL_ZIP), "IPL Cricsheet archive unavailable");
        String json = readZipEntry(IPL_ZIP, "1359496.json");
        BatchImportResponse first = ingestionService.importRawPayloads(List.of(new ImportEntry("1359496.json", json)));
        assertThat(first.importedCount()).isEqualTo(1);
        assertThat(first.failedCount()).isZero();
        UUID matchId = first.importedMatches().get(0).matchId();
        UUID dupJobId = null;
        try {
            List<Map<String, Object>> reps = jdbcTemplate.queryForList(
                    "SELECT scope, reason, role_name, team_name, player_in_name, player_out_name, player_in_id, player_out_id, replacement_index " +
                            "FROM match_replacements WHERE match_id = ? ORDER BY innings_number, event_sequence, replacement_index",
                    matchId
            );
            assertThat(reps.size()).isGreaterThanOrEqualTo(2);
            assertThat(reps).allSatisfy(row -> {
                assertThat(row.get("scope")).isEqualTo("MATCH");
                assertThat(row.get("reason")).isEqualTo("impact_player");
                assertThat(row.get("role_name")).isNull();
                assertThat(row.get("player_in_name")).asString().isNotBlank();
                assertThat(row.get("player_in_id")).isNotNull();
            });
            assertThat(reps).anySatisfy(row -> {
                assertThat(row.get("player_in_name")).isEqualTo("RG Sharma");
                assertThat(row.get("player_out_name")).isEqualTo("RP Meredith");
                assertThat(row.get("team_name")).isEqualTo("Mumbai Indians");
                assertThat(row.get("player_out_id")).isNotNull();
            });
            assertThat(reps).anySatisfy(row -> {
                assertThat(row.get("player_in_name")).isEqualTo("Suyash Sharma");
                assertThat(row.get("player_out_name")).isEqualTo("VR Iyer");
                assertThat(row.get("team_name")).isEqualTo("Kolkata Knight Riders");
            });

            // Re-importing the exact same replacement match must be idempotent (duplicate skipped, rows unchanged)
            int expectedRepCount = reps.size();
            BatchImportResponse dup = ingestionService.importRawPayloads(List.of(new ImportEntry("1359496.json", json)));
            dupJobId = dup.jobId();
            assertThat(dup.importedCount()).isZero();
            assertThat(dup.skippedDuplicateCount()).isEqualTo(1);
            assertThat(dup.failedCount()).isZero();
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM match_replacements WHERE match_id = ?",
                    Integer.class, matchId)).isEqualTo(expectedRepCount);

            // Replacement matches must NEVER enter mlEligibleMatchIds
            String cov = jdbcTemplate.queryForObject(
                    "SELECT coverage_json FROM dataset_versions WHERE id = (SELECT dataset_version_id FROM ingestion_jobs WHERE id = ?)",
                    String.class, first.jobId()
            );
            JsonNode covNode = objectMapper.readTree(cov);
            assertThat(covNode.path("reconciledMatchIds").toString()).doesNotContain(matchId.toString());
            assertThat(covNode.path("mlEligibleMatchIds").toString()).doesNotContain(matchId.toString());
            assertThat(covNode.path("preservedExcludedMatchIds").toString()).contains(matchId.toString());
        } finally {
            cleanupMatch(matchId, dupJobId);
            cleanupMatch(null, first.jobId());
        }
    }

    @Test
    void authenticRoleReplacementAndSuperOverReplacementAndNonBoundaryPersistAccurately() throws Exception {
        Assumptions.assumeTrue(Files.exists(IPL_ZIP) && Files.exists(T20I_ZIP), "Cricsheet archives unavailable");

        // 1. IPL 1082622.json: ROLE scope injury replacement (bowler, no player_out)
        String roleJson = readZipEntry(IPL_ZIP, "1082622.json");
        BatchImportResponse roleResp = ingestionService.importRawPayloads(List.of(new ImportEntry("1082622.json", roleJson)));
        assertThat(roleResp.importedCount()).isEqualTo(1);
        UUID roleMatchId = roleResp.importedMatches().get(0).matchId();

        // 2. IPL 1473469.json: Super Over replacement
        String soJson = readZipEntry(IPL_ZIP, "1473469.json");
        BatchImportResponse soResp = ingestionService.importRawPayloads(List.of(new ImportEntry("1473469.json", soJson)));
        assertThat(soResp.importedCount()).isEqualTo(1);
        UUID soMatchId = soResp.importedMatches().get(0).matchId();

        // 3. IPL 1082594.json & T20I 1119542.json: non_boundary 4 and 6
        String nb4Json = readZipEntry(IPL_ZIP, "1082594.json");
        BatchImportResponse nb4Resp = ingestionService.importRawPayloads(List.of(new ImportEntry("1082594.json", nb4Json)));
        assertThat(nb4Resp.importedCount()).isEqualTo(1);
        UUID nb4MatchId = nb4Resp.importedMatches().get(0).matchId();

        String nb6Json = readZipEntry(T20I_ZIP, "1119542.json");
        BatchImportResponse nb6Resp = ingestionService.importRawPayloads(List.of(new ImportEntry("1119542.json", nb6Json)));
        assertThat(nb6Resp.importedCount()).isEqualTo(1);
        UUID nb6MatchId = nb6Resp.importedMatches().get(0).matchId();

        try {
            List<Map<String, Object>> roleRows = jdbcTemplate.queryForList(
                    "SELECT scope, reason, role_name, player_in_name, player_out_name, player_in_id FROM match_replacements WHERE match_id = ?",
                    roleMatchId
            );
            assertThat(roleRows).anySatisfy(r -> {
                assertThat(r.get("scope")).isEqualTo("ROLE");
                assertThat(r.get("reason")).isEqualTo("injury");
                assertThat(r.get("role_name")).isEqualTo("bowler");
                assertThat(r.get("player_in_name")).isEqualTo("CJ Anderson");
                assertThat(r.get("player_out_name")).isNull();
                assertThat(r.get("player_in_id")).isNotNull();
            });

            List<Map<String, Object>> soRows = jdbcTemplate.queryForList(
                    "SELECT is_super_over, super_over_round, reason, player_in_name, player_out_name FROM match_replacements WHERE match_id = ? AND is_super_over = TRUE",
                    soMatchId
            );
            assertThat(soRows).anySatisfy(r -> {
                assertThat(r.get("super_over_round")).isEqualTo(1);
                assertThat(r.get("reason")).isEqualTo("impact_player");
                assertThat(r.get("player_in_name")).isEqualTo("SB Dubey");
                assertThat(r.get("player_out_name")).isEqualTo("M Theekshana");
            });

            List<Map<String, Object>> nb4Balls = jdbcTemplate.queryForList(
                    "SELECT batter_runs, total_runs, non_boundary FROM ball_events WHERE match_id = ? AND non_boundary = TRUE",
                    nb4MatchId
            );
            assertThat(nb4Balls).isNotEmpty();
            assertThat(nb4Balls).anySatisfy(b -> assertThat(b.get("batter_runs")).isEqualTo(4));

            List<Map<String, Object>> nb6Balls = jdbcTemplate.queryForList(
                    "SELECT batter_runs, total_runs, non_boundary FROM ball_events WHERE match_id = ? AND non_boundary = TRUE",
                    nb6MatchId
            );
            assertThat(nb6Balls).isNotEmpty();
            assertThat(nb6Balls).anySatisfy(b -> assertThat(b.get("batter_runs")).isEqualTo(6));
        } finally {
            cleanupMatch(roleMatchId);
            cleanupMatch(soMatchId);
            cleanupMatch(nb4MatchId);
            cleanupMatch(nb6MatchId);
        }
    }

    @Test
    void awardedDlAndRevisedOversMatchesAreQuarantinedWithoutPartialRowsWhileParserCapturesExactSemantics() throws Exception {
        Assumptions.assumeTrue(Files.exists(T20I_ZIP), "T20I Cricsheet archive unavailable");
        // 1268191.json = Awarded, 1327504.json = revised target.overs=8.0 (48 legal balls), 1072316.json = D/L
        for (String fn : List.of("1268191.json", "1327504.json", "1072316.json")) {
            String json = readZipEntry(T20I_ZIP, fn);
            String stem = fn.replace(".json", "");
            BatchImportResponse resp = ingestionService.importRawPayloads(List.of(new ImportEntry(fn, json)));
            assertThat(resp.importedCount()).as("Expected quarantine for %s", fn).isZero();
            assertThat(resp.failedCount()).as("Expected failedCount=1 for %s", fn).isEqualTo(1);
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM matches WHERE cricsheet_match_id = ?", Integer.class, stem
            )).as("Zero partial rows for quarantined %s", fn).isZero();
        }

        var awarded = cricsheetParser.parse(readZipEntry(T20I_ZIP, "1268191.json"), UUID.randomUUID());
        assertThat(awarded.metadata().outcomeMethod()).isEqualTo("Awarded");
        assertThat(CricsheetParser.isApprovedOutcomeMethod(awarded.metadata().outcomeMethod())).isTrue();

        var revised = cricsheetParser.parse(readZipEntry(T20I_ZIP, "1327504.json"), UUID.randomUUID());
        assertThat(revised.inningsMetadata()).anySatisfy(meta -> {
            if (meta.inningsNumber() == 2) {
                assertThat(meta.revisedMaxLegalBalls()).isEqualTo(48);
            }
        });

        var dl = cricsheetParser.parse(readZipEntry(T20I_ZIP, "1072316.json"), UUID.randomUUID());
        assertThat(dl.metadata().outcomeMethod()).isEqualTo("D/L");
        assertThat(CricsheetParser.isApprovedOutcomeMethod(dl.metadata().outcomeMethod())).isTrue();
    }

    @Test
    void malformedReplacementsNonBoundaryAndOversAreRejectedAtomicallyWithZeroPartialRows() throws Exception {
        Assumptions.assumeTrue(Files.exists(IPL_ZIP), "IPL Cricsheet archive unavailable");
        String baseJson = readZipEntry(IPL_ZIP, "1082591.json");

        // 1. Invalid replacement scope
        ObjectNode badScope = (ObjectNode) objectMapper.readTree(baseJson);
        ((ObjectNode) badScope.path("innings").get(0).path("overs").get(0).path("deliveries").get(0))
                .putObject("replacements").putArray("bench").addObject().put("in", "X").put("reason", "injury");
        assertRejectedAtomically("9990001.json", objectMapper.writeValueAsString(badScope), "9990001");

        // 2. ROLE replacement missing role
        ObjectNode missingRole = (ObjectNode) objectMapper.readTree(baseJson);
        ((ObjectNode) missingRole.path("innings").get(0).path("overs").get(0).path("deliveries").get(0))
                .putObject("replacements").putArray("role").addObject().put("in", "X").put("reason", "injury");
        assertRejectedAtomically("9990002.json", objectMapper.writeValueAsString(missingRole), "9990002");

        // 3. MATCH replacement specifying unknown team
        ObjectNode badTeam = (ObjectNode) objectMapper.readTree(baseJson);
        ((ObjectNode) badTeam.path("innings").get(0).path("overs").get(0).path("deliveries").get(0))
                .putObject("replacements").putArray("match").addObject()
                .put("in", "X").put("reason", "impact_player").put("team", "Fake XI");
        assertRejectedAtomically("9990003.json", objectMapper.writeValueAsString(badTeam), "9990003");

        // 4. Non-boolean runs.non_boundary
        ObjectNode badNb = (ObjectNode) objectMapper.readTree(baseJson);
        ((ObjectNode) badNb.path("innings").get(0).path("overs").get(0).path("deliveries").get(0).path("runs"))
                .put("non_boundary", "yes");
        assertRejectedAtomically("9990004.json", objectMapper.writeValueAsString(badNb), "9990004");

        // 5. Invalid cricket overs notation 9.6
        ObjectNode badOvers = (ObjectNode) objectMapper.readTree(baseJson);
        ((ObjectNode) badOvers.path("innings").get(1).path("target")).put("overs", 9.6);
        assertRejectedAtomically("9990005.json", objectMapper.writeValueAsString(badOvers), "9990005");

        // 6. Malformed delivery late in innings 2 alongside valid replacement in innings 1 must roll back ALL rows
        ObjectNode rollback = (ObjectNode) objectMapper.readTree(baseJson);
        ((ObjectNode) rollback.path("innings").get(0).path("overs").get(0).path("deliveries").get(0))
                .putObject("replacements").putArray("match").addObject()
                .put("in", "Rollback Sub").put("reason", "impact_player").put("team", "Sunrisers Hyderabad");
        ((ObjectNode) rollback.path("innings").get(1).path("overs").get(0).path("deliveries").get(0).path("runs"))
                .put("total", 999);
        assertRejectedAtomically("9990006.json", objectMapper.writeValueAsString(rollback), "9990006");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM match_replacements WHERE player_in_name = 'Rollback Sub'", Integer.class
        )).isZero();

        // Direct parser check rejects MATCH replacement with non-null role
        ObjectNode matchWithRole = (ObjectNode) objectMapper.readTree(baseJson);
        ((ObjectNode) matchWithRole.path("innings").get(0).path("overs").get(0).path("deliveries").get(0))
                .putObject("replacements").putArray("match").addObject()
                .put("in", "X").put("reason", "injury").put("role", "bowler");
        assertThatThrownBy(() -> cricsheetParser.parse(objectMapper.writeValueAsString(matchWithRole), UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must not specify 'role'");
    }

    private void assertRejectedAtomically(String filename, String json, String stem) {
        BatchImportResponse resp = ingestionService.importRawPayloads(List.of(new ImportEntry(filename, json)));
        assertThat(resp.importedCount()).as("Expected 0 imported for %s", filename).isZero();
        assertThat(resp.failedCount()).as("Expected 1 failed for %s", filename).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM matches WHERE cricsheet_match_id = ?", Integer.class, stem
        )).as("Expected 0 match rows persisted for %s", filename).isZero();
    }

    @Test
    void concurrentImportOfReplacementMatchProducesSingleMatchAndNoDuplicateReplacements() throws Exception {
        Assumptions.assumeTrue(Files.exists(IPL_ZIP), "IPL Cricsheet archive unavailable");
        String json = readZipEntry(IPL_ZIP, "1359496.json");
        int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            Callable<BatchImportResponse> task = () ->
                    ingestionService.importRawPayloads(List.of(new ImportEntry("1359496.json", json)));
            List<Future<BatchImportResponse>> futures = pool.invokeAll(List.of(task, task, task, task));
            int totalImported = 0;
            int totalDuplicates = 0;
            UUID persistedMatchId = null;
            List<UUID> jobIds = new java.util.ArrayList<>();
            for (Future<BatchImportResponse> f : futures) {
                BatchImportResponse r = f.get();
                if (r.jobId() != null) {
                    jobIds.add(r.jobId());
                }
                totalImported += r.importedCount();
                totalDuplicates += r.skippedDuplicateCount();
                if (!r.importedMatches().isEmpty()) {
                    persistedMatchId = r.importedMatches().get(0).matchId();
                }
                assertThat(r.failedCount()).isZero();
            }
            assertThat(totalImported).isEqualTo(1);
            assertThat(totalDuplicates).isEqualTo(threads - 1);
            Integer matchCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM matches WHERE cricsheet_match_id = '1359496'", Integer.class
            );
            assertThat(matchCount).isEqualTo(1);
            if (persistedMatchId != null) {
                try {
                    Integer repCount = jdbcTemplate.queryForObject(
                            "SELECT COUNT(*) FROM match_replacements WHERE match_id = ?", Integer.class, persistedMatchId
                    );
                    assertThat(repCount).isEqualTo(2);
                } finally {
                    for (UUID jid : jobIds) {
                        cleanupMatch(null, jid);
                    }
                    cleanupMatch(persistedMatchId);
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void persistRevisedInningsLegalBallsStoresExactRevisedValueAndLeavesUnrevisedNull() throws Exception {
        Assumptions.assumeTrue(Files.exists(T20I_ZIP), "T20I Cricsheet archive unavailable");
        // Revised chase: target.overs=8.0 (48 legal balls) vs scheduled info.overs=20 (120 legal balls)
        var revised = cricsheetParser.parse(readZipEntry(T20I_ZIP, "1327504.json"), UUID.randomUUID());
        var tt = new org.springframework.transaction.support.TransactionTemplate(txManager);
        UUID revMatchId = tt.execute(status -> {
            var m = matchService.createMatchEntity(
                    revised.teamA(), revised.teamB(), revised.battingFirstTeam(), revised.venue(),
                    revised.matchDate(), revised.oversPerInnings(), revised.format(),
                    revised.competition(), revised.season(), revised.matchNumber(),
                    com.crickbro.domain.MatchOutcomeType.IN_PROGRESS, null, null,
                    "MANUAL", "t2-rev-" + UUID.randomUUID(), null, null, false, null
            );
            ingestionService.persistRevisedInningsLegalBalls(m.getId(), revised);
            return m.getId();
        });

        // Unrevised chase: target.overs=20 == info.overs=20 (120 == 120) -> MUST stay NULL
        var unrevised = cricsheetParser.parse(readZipEntry(IPL_ZIP, "1082591.json"), UUID.randomUUID());
        UUID unrevMatchId = tt.execute(status -> {
            var m = matchService.createMatchEntity(
                    unrevised.teamA(), unrevised.teamB(), unrevised.battingFirstTeam(), unrevised.venue(),
                    unrevised.matchDate(), unrevised.oversPerInnings(), unrevised.format(),
                    unrevised.competition(), unrevised.season(), unrevised.matchNumber(),
                    com.crickbro.domain.MatchOutcomeType.IN_PROGRESS, null, null,
                    "MANUAL", "t2-unrev-" + UUID.randomUUID(), null, null, false, null
            );
            ingestionService.persistRevisedInningsLegalBalls(m.getId(), unrevised);
            return m.getId();
        });

        try {
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT revised_max_legal_balls FROM innings WHERE match_id = ? AND innings_number = 2",
                    Integer.class, revMatchId
            )).isEqualTo(48);
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT revised_max_legal_balls FROM innings WHERE match_id = ? AND innings_number = 1",
                    Integer.class, revMatchId
            )).isNull();
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT revised_max_legal_balls FROM innings WHERE match_id = ? AND innings_number = 2",
                    Integer.class, unrevMatchId
            )).isNull();
        } finally {
            cleanupMatch(revMatchId);
            cleanupMatch(unrevMatchId);
        }
    }
}
