package com.crickbro.discovery;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.DismissalType;
import com.crickbro.domain.ExtraType;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.historical.HistoricalIngestionService;
import com.crickbro.historical.HistoricalIngestionService.BatchImportResponse;
import com.crickbro.historical.HistoricalIngestionService.ImportEntry;
import com.crickbro.historical.HistoricalRateLimiter;
import com.crickbro.historical.PlayerMatchupService;
import com.crickbro.persistence.BallEventEntity;
import com.crickbro.persistence.BallEventRepository;
import com.crickbro.persistence.InningsEntity;
import com.crickbro.persistence.InningsRepository;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.persistence.PlayerEntity;
import com.crickbro.persistence.PlayerMatchupStatRepository;
import com.crickbro.persistence.PlayerRepository;
import com.crickbro.persistence.UserProfileEntity;
import com.crickbro.persistence.UserProfileRepository;
import com.crickbro.support.JwtTestHelper;
import com.crickbro.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SeriesHubIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HistoricalIngestionService ingestionService;

    @Autowired
    private MatchRepository matchRepository;

    @Autowired
    private InningsRepository inningsRepository;

    @Autowired
    private BallEventRepository ballEventRepository;

    @Autowired
    private PlayerRepository playerRepository;

    @Autowired
    private PlayerMatchupStatRepository matchupStatRepository;

    @Autowired
    private UserProfileRepository userProfileRepository;

    @Autowired
    private PlayerMatchupService playerMatchupService;

    @Autowired
    private HistoricalRateLimiter rateLimiter;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    @AfterEach
    void cleanup() {
        matchupStatRepository.deleteAll();
        ballEventRepository.deleteAll();
        inningsRepository.deleteAll();
        matchRepository.deleteAll();
    }

    @Test
    void seriesCatalogAndStandingsAggregateV6DataAndEnforceCanonicalPublicIsolation() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 6);
        String compName = "Series Premier League " + tag;

        // Ingest 3 canonical T20 matches across 3 teams (linked to V6 competitions, seasons, teams) including a Super Over
        String m1 = """
                {
                  "meta": { "data_version": "1.1.0" },
                  "info": {
                    "match_type": "T20",
                    "overs": 20,
                    "teams": ["Alpha-%s", "Beta-%s"],
                    "dates": ["2024-04-01"],
                    "venue": "Stadium A",
                    "event": { "name": "%s", "match_number": 1 },
                    "season": "2024",
                    "outcome": { "winner": "Alpha-%s", "by": { "runs": 4 } }
                  },
                  "innings": [
                    { "team": "Alpha-%s", "overs": [{ "over": 0, "deliveries": [{ "batter": "A1-%s", "non_striker": "A2", "bowler": "B1-%s", "runs": { "batter": 6, "extras": 0, "total": 6 } }] }] },
                    { "team": "Beta-%s", "overs": [{ "over": 0, "deliveries": [{ "batter": "B2", "non_striker": "B3", "bowler": "A3-%s", "runs": { "batter": 2, "extras": 0, "total": 2 }, "wickets": [{ "kind": "bowled", "player_out": "B2" }] }] }] }
                  ]
                }
                """.formatted(tag, tag, compName, tag, tag, tag, tag, tag, tag);

        String m2 = """
                {
                  "meta": { "data_version": "1.1.0" },
                  "info": {
                    "match_type": "T20",
                    "overs": 20,
                    "teams": ["Beta-%s", "Gamma-%s"],
                    "dates": ["2024-04-05"],
                    "venue": "Stadium B",
                    "event": { "name": "%s", "match_number": 2 },
                    "season": "2024",
                    "outcome": { "winner": "Gamma-%s", "by": { "runs": 1 }, "eliminator": "Gamma-%s" }
                  },
                  "innings": [
                    { "team": "Beta-%s", "overs": [{ "over": 0, "deliveries": [{ "batter": "B2", "non_striker": "B3", "bowler": "G1", "runs": { "batter": 4, "extras": 0, "total": 4 } }] }] },
                    { "team": "Gamma-%s", "overs": [{ "over": 0, "deliveries": [{ "batter": "G2", "non_striker": "G3", "bowler": "B1-%s", "runs": { "batter": 4, "extras": 0, "total": 4 } }] }] },
                    { "team": "Gamma-%s", "super_over": true, "overs": [{ "over": 0, "deliveries": [{ "batter": "G2", "non_striker": "G3", "bowler": "B1-%s", "runs": { "batter": 6, "extras": 0, "total": 6 } }] }] },
                    { "team": "Beta-%s", "super_over": true, "target": { "runs": 7 }, "overs": [{ "over": 0, "deliveries": [{ "batter": "B2", "non_striker": "B3", "bowler": "G1", "runs": { "batter": 1, "extras": 0, "total": 1 } }] }] }
                  ]
                }
                """.formatted(tag, tag, compName, tag, tag, tag, tag, tag, tag, tag, tag);

        BatchImportResponse imported = ingestionService.importRawPayloads(List.of(
                new ImportEntry("spl-1-" + tag + ".json", m1),
                new ImportEntry("spl-2-" + tag + ".json", m2)
        ));
        assertThat(imported.importedCount()).isEqualTo(2);

        // Add PRIVATE canonical, non-canonical PUBLIC, and MANUAL PUBLIC matches in the SAME competition name -> MUST NOT be counted!
        Instant now = Instant.now();
        UUID ownerId = JwtTestHelper.DEFAULT_USER_ID;
        if (!userProfileRepository.existsById(ownerId)) {
            userProfileRepository.saveAndFlush(new UserProfileEntity(ownerId, "owner@test.local", "Owner", now, now));
        }

        UUID privId = UUID.randomUUID();
        MatchEntity privMatch = new MatchEntity(
                privId, "SecretTeam-" + tag, "Alpha-" + tag, "SecretTeam-" + tag, "V", LocalDate.of(2024, 4, 10), 20,
                MatchFormat.T20, compName, "2024", "99", MatchOutcomeType.WIN, "SecretTeam-" + tag, "Secret won",
                "CRICSHEET", null, "priv-" + tag, null, true, null, now, now
        );
        privMatch.setVisibility("PRIVATE");
        privMatch.setCreatedByUserId(ownerId);

        UUID nonCanonId = UUID.randomUUID();
        MatchEntity nonCanonMatch = new MatchEntity(
                nonCanonId, "NonCanTeam-" + tag, "Alpha-" + tag, "NonCanTeam-" + tag, "V", LocalDate.of(2024, 4, 11), 20,
                MatchFormat.T20, compName, "2024", "100", MatchOutcomeType.WIN, "NonCanTeam-" + tag, "Won",
                "CRICSHEET", null, "noncan-" + tag, null, false, null, now, now
        );
        nonCanonMatch.setVisibility("PUBLIC");

        UUID manualId = UUID.randomUUID();
        MatchEntity manualMatch = new MatchEntity(
                manualId, "ManualTeam-" + tag, "Alpha-" + tag, "ManualTeam-" + tag, "V", LocalDate.of(2024, 4, 12), 20,
                MatchFormat.T20, compName, "2024", "101", MatchOutcomeType.WIN, "ManualTeam-" + tag, "Won",
                "MANUAL", null, null, null, true, null, now, now
        );
        manualMatch.setVisibility("PUBLIC");

        matchRepository.saveAllAndFlush(List.of(privMatch, nonCanonMatch, manualMatch));

        // 1. List Series with pagination headers (owner JWT attached to prove PRIVATE still excluded)
        MvcResult listRes = mockMvc.perform(get("/api/discovery/series")
                        .param("q", tag)
                        .param("format", "T20")
                        .param("season", "2024")
                        .header("Authorization", JwtTestHelper.bearerToken(ownerId)))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Total-Elements"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value(compName))
                .andExpect(jsonPath("$[0].matchesCount").value(2)) // strictly excludes priv, nonCanon, manual
                .andExpect(jsonPath("$[0].teamsCount").value(3))
                .andExpect(jsonPath("$[0].hasStandings").value(true))
                .andReturn();

        UUID seriesId = SeriesIntelligenceService.deterministicSeriesId(compName.toLowerCase(), "2024");
        assertThat(listRes.getResponse().getContentAsString()).contains(seriesId.toString());

        // 2. Get Series Standings -> excludes SecretTeam/NonCanTeam/ManualTeam, computes ICC NRR without Super Over runs
        mockMvc.perform(get("/api/discovery/series/{seriesId}/standings", seriesId)
                        .header("Authorization", JwtTestHelper.bearerToken(ownerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.series.name").value(compName))
                .andExpect(jsonPath("$.pointsAvailable").value(true))
                .andExpect(jsonPath("$.nrrAvailable").value(true))
                .andExpect(jsonPath("$.pointsRuleBasis").value("STANDARD_LIMITED_OVERS_2_1_0"))
                .andExpect(jsonPath("$.standings.length()").value(3))
                .andExpect(jsonPath("$.fixtures.length()").value(2))
                .andExpect(jsonPath("$.topRunScorers[0].playerName").value("A1-" + tag))
                .andExpect(jsonPath("$.topWicketTakers[0].playerName").value("A3-" + tag));

        // 3. Unknown seriesId -> 404
        mockMvc.perform(get("/api/discovery/series/{seriesId}/standings", UUID.randomUUID()))
                .andExpect(status().isNotFound());

        // 4. Matchup endpoint validation (400 on inverted date range and oversized batter)
        mockMvc.perform(get("/api/historical/matchups")
                        .param("batter", "A1-" + tag)
                        .param("bowler", "B1-" + tag)
                        .param("fromDate", "2024-05-01")
                        .param("toDate", "2024-04-01"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/historical/matchups")
                        .param("batter", "x".repeat(125))
                        .param("bowler", "B1-" + tag))
                .andExpect(status().isBadRequest());

        // 5. Verify crickbro_app NOBYPASSRLS isolates PRIVATE match privId for anon & non-owner while allowing owner
        UUID otherUserId = UUID.randomUUID();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Integer anonCount = tx.execute(st -> {
            st.setRollbackOnly();
            jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
            jdbcTemplate.execute("SELECT set_config('app.current_user_id', '', true)");
            return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM matches WHERE id = ?", Integer.class, privId);
        });
        Integer otherCount = tx.execute(st -> {
            st.setRollbackOnly();
            jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
            jdbcTemplate.execute("SELECT set_config('app.current_user_id', '" + otherUserId + "', true)");
            return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM matches WHERE id = ?", Integer.class, privId);
        });
        Integer ownerCount = tx.execute(st -> {
            st.setRollbackOnly();
            jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
            jdbcTemplate.execute("SELECT set_config('app.current_user_id', '" + ownerId + "', true)");
            return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM matches WHERE id = ?", Integer.class, privId);
        });
        assertThat(anonCount).isZero();
        assertThat(otherCount).isZero();
        assertThat(ownerCount).isEqualTo(1);
    }

    @Test
    void mixedFormatDlsAndCompetitionIdLookupEnforceHonestUnavailableStates() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 6);

        // 1. DLS T20 tournament match -> excluded from NRR ("N/A", nrrAvailable = false)
        String dlsComp = "DLS Cup " + tag;
        String dlsJson = """
                {
                  "meta": { "data_version": "1.1.0" },
                  "info": {
                    "match_type": "T20",
                    "overs": 20,
                    "teams": ["DlsA-%s", "DlsB-%s"],
                    "dates": ["2024-06-01"],
                    "venue": "Rain Park",
                    "event": { "name": "%s", "match_number": 1 },
                    "season": "2024",
                    "outcome": { "winner": "DlsA-%s", "by": { "runs": 12 }, "method": "D/L" }
                  },
                  "innings": [
                    { "team": "DlsA-%s", "overs": [{ "over": 0, "deliveries": [{ "batter": "DA1", "non_striker": "DA2", "bowler": "DB1", "runs": { "batter": 6, "extras": 0, "total": 6 } }] }] },
                    { "team": "DlsB-%s", "target": { "runs": 18 }, "overs": [{ "over": 0, "deliveries": [{ "batter": "DB2", "non_striker": "DB3", "bowler": "DA3", "runs": { "batter": 4, "extras": 0, "total": 4 } }] }] }
                  ]
                }
                """.formatted(tag, tag, dlsComp, tag, tag, tag);

        // 2. Mixed-format 3-team competition (TEST + T20) -> pointsAvailable=false, nrrAvailable=false, MIXED_FORMAT_NO_POINTS
        String mixedComp = "Mixed Tour " + tag;
        String mixedTestJson = """
                {
                  "meta": { "data_version": "1.1.0" },
                  "info": {
                    "match_type": "Test",
                    "days": 5,
                    "teams": ["MixA-%s", "MixB-%s"],
                    "dates": ["2024-07-01"],
                    "event": { "name": "%s", "match_number": 1 },
                    "season": "2024",
                    "outcome": { "result": "draw" }
                  },
                  "innings": [
                    { "team": "MixA-%s", "overs": [{ "over": 0, "deliveries": [{ "batter": "M1", "non_striker": "M2", "bowler": "M3", "runs": { "batter": 4, "extras": 0, "total": 4 } }] }] }
                  ]
                }
                """.formatted(tag, tag, mixedComp, tag);
        String mixedT20Json = """
                {
                  "meta": { "data_version": "1.1.0" },
                  "info": {
                    "match_type": "T20",
                    "overs": 20,
                    "teams": ["MixA-%s", "MixC-%s"],
                    "dates": ["2024-07-05"],
                    "event": { "name": "%s", "match_number": 2 },
                    "season": "2024",
                    "outcome": { "winner": "MixA-%s", "by": { "runs": 5 } }
                  },
                  "innings": [
                    { "team": "MixA-%s", "overs": [{ "over": 0, "deliveries": [{ "batter": "M1", "non_striker": "M2", "bowler": "M4", "runs": { "batter": 6, "extras": 0, "total": 6 } }] }] },
                    { "team": "MixC-%s", "overs": [{ "over": 0, "deliveries": [{ "batter": "M5", "non_striker": "M6", "bowler": "M7", "runs": { "batter": 1, "extras": 0, "total": 1 } }] }] }
                  ]
                }
                """.formatted(tag, tag, mixedComp, tag, tag, tag);

        BatchImportResponse batchResp = ingestionService.importRawPayloads(List.of(
                new ImportEntry("dls-" + tag + ".json", dlsJson),
                new ImportEntry("mix-t20-" + tag + ".json", mixedT20Json)
        ));
        // Phase 24-B Round 2 quarantines D/L matches during Cricsheet ingestion (revised overs unrepresentable in V1-V10)
        assertThat(batchResp.failedCount()).isEqualTo(1);
        assertThat(batchResp.importedCount()).isEqualTo(1);

        // Attach a canonical PUBLIC D/L match row directly to verify SeriesStandingsCalculator reports N/A NRR honestly
        Instant mixNow = Instant.now();
        UUID dlsMatchId = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO matches (
                    id, team_a, team_b, batting_first_team, match_date, overs_per_innings, format,
                    competition, season, match_number, outcome_type, winner_team, result_summary,
                    source, canonical_archive, visibility, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, 20, 'T20', ?, '2024', '1', 'WIN', ?, ?, 'CRICSHEET', TRUE, 'PUBLIC', ?, ?)
                """,
                dlsMatchId, "DlsA-" + tag, "DlsB-" + tag, "DlsA-" + tag,
                java.sql.Date.valueOf(LocalDate.of(2024, 6, 1)),
                dlsComp, "DlsA-" + tag, "DlsA-" + tag + " won by 12 runs (D/L)",
                java.sql.Timestamp.from(mixNow), java.sql.Timestamp.from(mixNow)
        );
        jdbcTemplate.update(
                "INSERT INTO innings (id, match_id, innings_number, batting_team, bowling_team, created_at) VALUES (?, ?, 1, ?, ?, ?)",
                UUID.randomUUID(), dlsMatchId, "DlsA-" + tag, "DlsB-" + tag, java.sql.Timestamp.from(mixNow)
        );
        jdbcTemplate.update(
                "INSERT INTO innings (id, match_id, innings_number, batting_team, bowling_team, target_runs, created_at) VALUES (?, ?, 2, ?, ?, 18, ?)",
                UUID.randomUUID(), dlsMatchId, "DlsB-" + tag, "DlsA-" + tag, java.sql.Timestamp.from(mixNow)
        );

        // Phase 16 curated ingestion excludes TEST matches from Cricsheet ingestion (IPL/T20I/ODI only);
        // attach a canonical PUBLIC TEST match to the same V6 competition/season to test mixed-format standings.
        UUID mixedCompId = jdbcTemplate.queryForObject(
                "SELECT id FROM competitions WHERE normalized_name = ?",
                UUID.class,
                mixedComp.toLowerCase()
        );
        UUID mixedSeasonId = jdbcTemplate.queryForObject(
                "SELECT season_id FROM matches WHERE competition_id = ? LIMIT 1",
                UUID.class,
                mixedCompId
        );
        jdbcTemplate.update(
                """
                INSERT INTO matches (
                    id, team_a, team_b, batting_first_team, match_date, format,
                    competition, competition_id, season, season_id, match_number,
                    outcome_type, source, canonical_archive, visibility, days_scheduled, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, 'TEST', ?, ?, '2024', ?, '1', 'DRAW', 'CRICSHEET', TRUE, 'PUBLIC', 5, ?, ?)
                """,
                UUID.randomUUID(), "MixA-" + tag, "MixB-" + tag, "MixA-" + tag,
                java.sql.Date.valueOf(LocalDate.of(2024, 7, 1)),
                mixedComp, mixedCompId, mixedSeasonId,
                java.sql.Timestamp.from(mixNow), java.sql.Timestamp.from(mixNow)
        );

        UUID dlsSeriesId = SeriesIntelligenceService.deterministicSeriesId(dlsComp.toLowerCase(), "2024");
        mockMvc.perform(get("/api/discovery/series/{seriesId}/standings", dlsSeriesId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nrrAvailable").value(false))
                .andExpect(jsonPath("$.status").value("PARTIAL_DATA"))
                .andExpect(jsonPath("$.standings[0].netRunRateFormatted").value("N/A"));

        // Lookup by V6 competitions.id directly
        mockMvc.perform(get("/api/discovery/series/{seriesId}/standings", mixedCompId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pointsAvailable").value(false))
                .andExpect(jsonPath("$.nrrAvailable").value(false))
                .andExpect(jsonPath("$.pointsRuleBasis").value("MIXED_FORMAT_NO_POINTS"))
                .andExpect(jsonPath("$.status").value("SERIES_RECORD_ONLY"))
                .andExpect(jsonPath("$.standings[0].points").doesNotExist())
                .andExpect(jsonPath("$.standings[0].netRunRateFormatted").value("N/A"));
    }

    @Test
    void matchupsAndSeriesEnforce429RateLimit() throws Exception {
        HistoricalRateLimiter tightLimiter = new HistoricalRateLimiter(10, 1, 60);
        com.crickbro.historical.HistoricalController histCtrl = new com.crickbro.historical.HistoricalController(
                Mockito.mock(com.crickbro.historical.HistoricalScenarioService.class),
                ingestionService,
                Mockito.mock(com.crickbro.historical.HistoricalDatasetService.class),
                Mockito.mock(com.crickbro.historical.HistoricalMatchQueryService.class),
                Mockito.mock(com.crickbro.historical.HistoricalIngestionAuthorizationService.class),
                tightLimiter,
                Mockito.mock(com.crickbro.historical.PlayerDirectoryService.class),
                playerMatchupService,
                Mockito.mock(com.crickbro.historical.HistoricalTacticalService.class)
        );
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(histCtrl)
                .setControllerAdvice(new com.crickbro.api.GlobalExceptionHandler())
                .build();

        mvc.perform(get("/api/historical/matchups").param("batter", "Kohli").param("bowler", "Starc"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/historical/matchups").param("batter", "Kohli").param("bowler", "Starc"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void seriesLeaderboardsPreserveDistinctPlayerIdsAndLegacyNullIdRows() throws Exception {
        Instant now = Instant.now();
        String tag = UUID.randomUUID().toString().substring(0, 6);
        UUID dup1 = UUID.randomUUID();
        UUID dup2 = UUID.randomUUID();
        String sharedName = "R Khan " + tag;
        playerRepository.saveAllAndFlush(List.of(
                new PlayerEntity(dup1, "rk1-" + tag, "Rashid Khan " + tag, sharedName, ("rashid khan " + tag), "T1", now, now),
                new PlayerEntity(dup2, "rk2-" + tag, "Raza Khan " + tag, sharedName, ("raza khan " + tag), "T1", now, now)
        ));

        UUID mId = UUID.randomUUID();
        String compName = "Identity Cup " + tag;
        matchRepository.saveAndFlush(new MatchEntity(
                mId, "T1-" + tag, "T2-" + tag, "T1-" + tag, "V", LocalDate.of(2024, 8, 1), 20,
                MatchFormat.T20, compName, "2024", "1", MatchOutcomeType.WIN, "T1-" + tag, "Win",
                "CRICSHEET", null, "sl-" + tag, null, true, null, now, now
        ));
        inningsRepository.saveAllAndFlush(List.of(
                new InningsEntity(UUID.randomUUID(), mId, 1, "T1-" + tag, "T2-" + tag, now),
                new InningsEntity(UUID.randomUUID(), mId, 2, "T2-" + tag, "T1-" + tag, now)
        ));
        ballEventRepository.saveAllAndFlush(List.of(
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "sb1", mId, 1, 1, 0, 1, "Rashid", "N", "B1", 6, 0, ExtraType.NONE, 6, true, false, null, null, null, now, 0, 0, 0, 0, 0, null, dup1, null, null, null), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "sb2", mId, 1, 2, 0, 2, "Raza", "N", "B1", 4, 0, ExtraType.NONE, 4, true, false, null, null, null, now, 0, 0, 0, 0, 0, null, dup2, null, null, null), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "sb3", mId, 1, 3, 0, 3, sharedName, "N", "B1", 2, 0, ExtraType.NONE, 2, true, false, null, null, null, now, 0, 0, 0, 0, 0, null, null, null, null, null), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "sw1", mId, 2, 1, 0, 1, "B2", "N", "Rashid", 0, 0, ExtraType.NONE, 0, true, true, DismissalType.BOWLED, "B2", null, now, 0, 0, 0, 0, 0, null, null, null, dup1, null), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "sw2", mId, 2, 2, 0, 2, "B3", "N", sharedName, 0, 0, ExtraType.NONE, 0, true, true, DismissalType.LBW, "B3", null, now, 0, 0, 0, 0, 0, null, null, null, null, null), now)
        ));

        UUID sid = SeriesIntelligenceService.deterministicSeriesId(compName.toLowerCase(), "2024");
        mockMvc.perform(get("/api/discovery/series/{seriesId}/standings", sid))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.topRunScorers.length()").value(5))
                .andExpect(jsonPath("$.topRunScorers[0].playerName").value(sharedName))
                .andExpect(jsonPath("$.topRunScorers[0].primaryValue").value(6))
                .andExpect(jsonPath("$.topRunScorers[1].playerName").value(sharedName))
                .andExpect(jsonPath("$.topRunScorers[1].primaryValue").value(4))
                .andExpect(jsonPath("$.topRunScorers[2].playerName").value(sharedName))
                .andExpect(jsonPath("$.topRunScorers[2].primaryValue").value(2))
                .andExpect(jsonPath("$.topWicketTakers.length()").value(2));
    }
}
