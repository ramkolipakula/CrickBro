package com.crickbro.historical;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.historical.HistoricalIngestionService.BatchImportResponse;
import com.crickbro.historical.HistoricalIngestionService.ImportEntry;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.support.JwtTestHelper;
import com.crickbro.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class HistoricalMatchExplorerIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HistoricalIngestionService ingestionService;

    @Autowired
    private MatchRepository matchRepository;

    @Autowired
    private com.crickbro.persistence.InningsRepository inningsRepository;

    @Autowired
    private com.crickbro.persistence.BallEventRepository ballEventRepository;

    @Autowired
    private com.crickbro.persistence.PlayerMatchupStatRepository matchupStatRepository;

    @Autowired
    private com.crickbro.persistence.HistoricalTacticalEventRepository tacticalEventRepository;

    @Autowired
    private com.crickbro.persistence.UserProfileRepository userProfileRepository;

    @Autowired
    private com.crickbro.intelligence.BowlingAllocationPredictor bowlingAllocationPredictor;

    @Autowired
    private com.crickbro.intelligence.WinProbabilityEvaluator winProbabilityEvaluator;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Test
    void historicalBrowserFiltersPaginatesExcludesPrivateMatchesAndExposesSuperOverScorecards() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 8);

        String superOverT20Json = """
                {
                  "meta": { "data_version": "1.1.0" },
                  "info": {
                    "match_type": "T20",
                    "overs": 20,
                    "teams": ["ExpRoyals-%s", "ExpKings-%s"],
                    "dates": ["2024-04-14"],
                    "venue": "Exp Wankhede %s",
                    "event": { "name": "Exp Premier League %s", "match_number": 12 },
                    "season": "2024-%s",
                    "toss": { "winner": "ExpRoyals-%s", "decision": "bat" },
                    "player_of_match": ["SO Hero"],
                    "outcome": { "winner": "ExpKings-%s", "by": { "runs": 1 }, "eliminator": "ExpKings-%s" }
                  },
                  "innings": [
                    {
                      "team": "ExpRoyals-%s",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "R1", "non_striker": "R2", "bowler": "K1", "runs": { "batter": 6, "extras": 0, "total": 6 } }] }]
                    },
                    {
                      "team": "ExpKings-%s",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "K2", "non_striker": "K3", "bowler": "R3", "runs": { "batter": 6, "extras": 0, "total": 6 } }] }]
                    },
                    {
                      "team": "ExpKings-%s",
                      "super_over": true,
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "K2", "non_striker": "K3", "bowler": "R3", "runs": { "batter": 2, "extras": 0, "total": 2 } }] }]
                    },
                    {
                      "team": "ExpRoyals-%s",
                      "super_over": true,
                      "target": { "runs": 3 },
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "R1", "non_striker": "R2", "bowler": "K1", "runs": { "batter": 1, "extras": 0, "total": 1 } }] }]
                    }
                  ]
                }
                """.formatted(tag, tag, tag, tag, tag, tag, tag, tag, tag, tag, tag, tag);

        String odiJson = """
                {
                  "meta": { "data_version": "1.1.0" },
                  "info": {
                    "match_type": "ODI",
                    "overs": 50,
                    "teams": ["ExpSharks-%s", "ExpTitans-%s"],
                    "dates": ["2023-11-10"],
                    "venue": "Exp Lords %s",
                    "event": { "name": "Exp World Cup %s", "match_number": 5 },
                    "season": "2023-%s",
                    "outcome": { "winner": "ExpSharks-%s", "by": { "wickets": 4 } }
                  },
                  "innings": [
                    {
                      "team": "ExpSharks-%s",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "S1", "non_striker": "S2", "bowler": "T1", "runs": { "batter": 4, "extras": 0, "total": 4 } }] }]
                    },
                    {
                      "team": "ExpTitans-%s",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "T2", "non_striker": "T3", "bowler": "S3", "runs": { "batter": 1, "extras": 0, "total": 1 } }] }]
                    }
                  ]
                }
                """.formatted(tag, tag, tag, tag, tag, tag, tag, tag);

        BatchImportResponse imported = ingestionService.importRawPayloads(List.of(
                new ImportEntry("exp-so-" + tag + ".json", superOverT20Json),
                new ImportEntry("exp-odi-" + tag + ".json", odiJson)
        ));
        UUID superOverMatchId = imported.importedMatches().get(0).matchId();

        // Create PRIVATE user match (via API) and PUBLIC MANUAL match that must never leak into archive browser/facets
        mockMvc.perform(post("/api/matches")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "teamA": "SecretClub-%s",
                                  "teamB": "HiddenXI-%s",
                                  "battingFirstTeam": "SecretClub-%s",
                                  "venue": "Secret Ground %s",
                                  "oversPerInnings": 20,
                                  "visibility": "PRIVATE"
                                }
                                """.formatted(tag, tag, tag, tag)))
                .andExpect(status().isCreated());

        Instant now = Instant.now();

        MatchEntity manualPublicMatch = new MatchEntity(
                UUID.randomUUID(),
                "ManualPublic-" + tag,
                "ManualOpp-" + tag,
                "ManualPublic-" + tag,
                "Club Park " + tag,
                LocalDate.of(2024, 9, 2),
                20,
                MatchFormat.T20,
                "ClubCup-" + tag,
                "2024-Club-" + tag,
                null,
                MatchOutcomeType.WIN,
                "ManualPublic-" + tag,
                "Won",
                "MANUAL",
                null,
                null,
                null,
                true,
                null,
                now,
                now
        );
        manualPublicMatch.setVisibility("PUBLIC");
        matchRepository.saveAndFlush(manualPublicMatch);

        // Adversarial match: canonicalArchive=true yet visibility='PRIVATE' with ball/matchup/tactical rows (M-04)
        UUID privCanonId = UUID.randomUUID();
        MatchEntity privateCanonicalMatch = new MatchEntity(
                privCanonId,
                "PrivCanon-" + tag,
                "PrivCanonOpp-" + tag,
                "PrivCanon-" + tag,
                "Secret Oval " + tag,
                LocalDate.of(2024, 9, 3),
                20,
                MatchFormat.T20,
                "PrivCup-" + tag,
                "2024",
                null,
                MatchOutcomeType.WIN,
                "PrivCanon-" + tag,
                "PrivCanon won",
                "CRICSHEET_ARCHIVE",
                null,
                null,
                null,
                true,
                null,
                now,
                now
        );
        privateCanonicalMatch.setVisibility("PRIVATE");
        matchRepository.saveAndFlush(privateCanonicalMatch);
        inningsRepository.saveAndFlush(new com.crickbro.persistence.InningsEntity(
                UUID.randomUUID(), privCanonId, 1, "PrivCanon-" + tag, "PrivCanonOpp-" + tag, now));
        ballEventRepository.saveAndFlush(com.crickbro.persistence.BallEventEntity.fromDomain(
                new com.crickbro.domain.BallEvent(
                        UUID.randomUUID(), "pc-ev-" + tag, privCanonId, 1, 1, 0, 1,
                        "PrivBat-" + tag, "PrivNS-" + tag, "PrivBowl-" + tag,
                        4, 0, com.crickbro.domain.ExtraType.NONE, 4, true, false, null, null, null, now
                ), now));
        matchupStatRepository.saveAndFlush(new com.crickbro.persistence.PlayerMatchupStatEntity(
                UUID.randomUUID(), privCanonId, 1, null, null, "PrivBat-" + tag, "PrivBowl-" + tag,
                4, 1, 1, 0, 1, 0, 0, 0, "{}", now
        ));
        tacticalEventRepository.saveAndFlush(new com.crickbro.persistence.HistoricalTacticalEventEntity(
                UUID.randomUUID(), privCanonId, "T20",
                "PrivCup-" + tag, "2024", LocalDate.of(2024, 9, 3), 1, 1,
                "PrivCanon-" + tag, "PrivCanonOpp-" + tag,
                0, 0, 120, 20.0,
                160, 160, 8.0, "POWERPLAY",
                "NEW_BALL_BOWLING", "PrivBowl-" + tag, 0.0, 0.0,
                "PrivBat-" + tag, "PrivNS-" + tag, "[]", "[]",
                "0/0", 4, 0,
                4, 0, Boolean.TRUE, "PrivCanon won",
                "Private tactical note", "", "HIGH", now
        ));

        // 1. Pagination + superOverOnly filter
        mockMvc.perform(get("/api/historical/matches")
                        .param("q", tag)
                        .param("superOverOnly", "true")
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Page", "0"))
                .andExpect(header().string("X-Size", "10"))
                .andExpect(header().string("X-Total-Elements", "1"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].matchId").value(superOverMatchId.toString()))
                .andExpect(jsonPath("$[0].hasSuperOver").value(true))
                .andExpect(jsonPath("$[0].superOverRounds").value(1))
                .andExpect(jsonPath("$[0].inningsSummaries.length()").value(4));

        // 2. Multi-filter query for ODI match
        mockMvc.perform(get("/api/historical/matches")
                        .param("format", "ODI")
                        .param("team", "ExpSharks-" + tag)
                        .param("venue", "Exp Lords " + tag)
                        .param("competition", "Exp World Cup " + tag)
                        .param("season", "2023-" + tag)
                        .param("fromDate", "2023-01-01")
                        .param("toDate", "2023-12-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].format").value("ODI"))
                .andExpect(jsonPath("$[0].teamA").value("ExpSharks-" + tag));

        // 3. PRIVATE & MANUAL matches excluded from both browser and SQL facets
        mockMvc.perform(get("/api/historical/matches").param("q", tag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[*].teamA", everyItem(not(containsString("SecretClub")))))
                .andExpect(jsonPath("$[*].teamA", everyItem(not(containsString("ManualPublic")))))
                .andExpect(jsonPath("$[*].teamA", everyItem(not(containsString("PrivCanon")))));

        // M-04: Historical scenarios, matchups, and tactical queries exclude PRIVATE and MANUAL matches
        mockMvc.perform(post("/api/historical/scenarios/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "format": "T20",
                                  "inningsNumber": 1,
                                  "oversRemaining": 19.0,
                                  "score": 4,
                                  "wicketsRemaining": 10,
                                  "limit": 10
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matches[*].teams", everyItem(not(containsString("PrivCanon")))))
                .andExpect(jsonPath("$.matches[*].teams", everyItem(not(containsString("ManualPublic")))));

        mockMvc.perform(get("/api/historical/matchups")
                        .param("batter", "PrivBat-" + tag)
                        .param("bowler", "PrivBowl-" + tag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasHistoricalData").value(false));

        mockMvc.perform(post("/api/historical/tactical-decisions/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "format": "T20",
                                  "competition": "PrivCup-%s",
                                  "inningsNumber": 1,
                                  "overNumber": 1,
                                  "limit": 10
                                }
                                """.formatted(tag)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.precedents.length()").value(0));

        mockMvc.perform(get("/api/historical/facets"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCanonicalMatches", greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.teams", hasItem("ExpRoyals-" + tag)))
                .andExpect(jsonPath("$.venues", hasItem("Exp Wankhede " + tag)))
                .andExpect(jsonPath("$.teams", not(hasItem("SecretClub-" + tag))))
                .andExpect(jsonPath("$.teams", not(hasItem("ManualPublic-" + tag))))
                .andExpect(jsonPath("$.teams", not(hasItem("PrivCanon-" + tag))))
                .andExpect(jsonPath("$.venues", not(hasItem("Secret Oval " + tag))))
                .andExpect(jsonPath("$.competitions", not(hasItem("PrivCup-" + tag))));

        // 4. MatchDetailResponse returns both regulation innings AND Super Over rounds/deliveries
        mockMvc.perform(get("/api/matches/" + superOverMatchId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.innings1.totalRuns").value(6))
                .andExpect(jsonPath("$.innings2.totalRuns").value(6))
                .andExpect(jsonPath("$.superOvers.length()").value(2))
                .andExpect(jsonPath("$.superOvers[0].superOverRound").value(1))
                .andExpect(jsonPath("$.superOvers[0].totalRuns").value(2))
                .andExpect(jsonPath("$.superOvers[0].deliveries.length()").value(1))
                .andExpect(jsonPath("$.superOvers[1].targetRuns").value(3))
                .andExpect(jsonPath("$.superOvers[1].totalRuns").value(1));

        // 5. Validation bounds on oversized/invalid parameters return 400
        mockMvc.perform(get("/api/historical/matches").param("q", "x".repeat(121)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/historical/matches").param("size", "51"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/historical/matches").param("format", "BAD_FMT"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/historical/matches")
                        .param("fromDate", "2024-06-01")
                        .param("toDate", "2024-05-01"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void m04EnforcesAllFourIsolationCombinationsAcrossAllPublicArchiveAndIntelligencePaths() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        Instant now = Instant.now();

        UUID ownerId = JwtTestHelper.DEFAULT_USER_ID;
        UUID otherUserId = JwtTestHelper.SECOND_USER_ID;
        if (userProfileRepository.findById(ownerId).isEmpty()) {
            userProfileRepository.saveAndFlush(new com.crickbro.persistence.UserProfileEntity(
                    ownerId, "m04-owner@test.crickbro.app", "M04 Owner", now, now));
        }
        if (userProfileRepository.findById(otherUserId).isEmpty()) {
            userProfileRepository.saveAndFlush(new com.crickbro.persistence.UserProfileEntity(
                    otherUserId, "m04-other@test.crickbro.app", "M04 Other", now, now));
        }

        // Measure baseline before inserting excluded combos (2, 3, 4) using newest future dates (2099-xx)
        // so any leaked row would sit at the top of ORDER BY match_date DESC (even with PageRequest(0, 200)).
        var odiDeathSituation = new com.crickbro.intelligence.IntelligenceModels.MatchSituation(
                "m04-odi-death-" + tag,
                "ProbeA vs ProbeB",
                MatchFormat.ODI,
                2,
                "ProbeA",
                "ProbeB",
                220,
                5,
                264,
                50,
                250,
                30,
                8.8,
                5.0,
                false,
                null,
                List.of(),
                List.of(),
                List.of(),
                "LIVE"
        );
        var ctxBefore = bowlingAllocationPredictor.loadHistoricalPatternContext(odiDeathSituation, 45);
        var evalBefore = winProbabilityEvaluator.evaluateArchive("ODI");

        // Excluded Combo 2: canonical=true + visibility='PRIVATE' + non-MANUAL
        UUID privCanonId = seedIsolationMatchWithChildren(
                "M04PrivCanA-" + tag, "M04PrivCanB-" + tag, "M04PrivCanVenue-" + tag,
                "M04PrivCanComp-" + tag, "2099-PC-" + tag, LocalDate.of(2099, 1, 10),
                true, "PRIVATE", "CRICSHEET_ARCHIVE", ownerId,
                "M04PrivCanBat-" + tag, "M04PrivCanBowl-" + tag, "BOWLER_ROTATION_CHANGE", now
        );

        // Excluded Combo 3: canonical=false + visibility='PUBLIC' + non-MANUAL
        seedIsolationMatchWithChildren(
                "M04NonCanA-" + tag, "M04NonCanB-" + tag, "M04NonCanVenue-" + tag,
                "M04NonCanComp-" + tag, "2099-NC-" + tag, LocalDate.of(2099, 1, 11),
                false, "PUBLIC", "CRICSHEET_REPLAY", ownerId,
                "M04NonCanBat-" + tag, "M04NonCanBowl-" + tag, "BOWLER_ROTATION_CHANGE", now
        );

        // Excluded Combo 4: canonical=true + visibility='PUBLIC' + MANUAL
        seedIsolationMatchWithChildren(
                "M04ManA-" + tag, "M04ManB-" + tag, "M04ManVenue-" + tag,
                "M04ManComp-" + tag, "2099-MN-" + tag, LocalDate.of(2099, 1, 12),
                true, "PUBLIC", "MANUAL", ownerId,
                "M04ManBat-" + tag, "M04ManBowl-" + tag, "BOWLER_ROTATION_CHANGE", now
        );

        // Assert Combos 2, 3, 4 caused ZERO change to BowlingAllocationPredictor and WinProbabilityEvaluator
        var ctxAfterExcluded = bowlingAllocationPredictor.loadHistoricalPatternContext(odiDeathSituation, 45);
        var evalAfterExcluded = winProbabilityEvaluator.evaluateArchive("ODI");
        org.assertj.core.api.Assertions.assertThat(ctxAfterExcluded).isEqualTo(ctxBefore);
        org.assertj.core.api.Assertions.assertThat(evalAfterExcluded.totalMatchesEvaluated())
                .isEqualTo(evalBefore.totalMatchesEvaluated());
        org.assertj.core.api.Assertions.assertThat(evalAfterExcluded.totalSnapshotsEvaluated())
                .isEqualTo(evalBefore.totalSnapshotsEvaluated());

        // Included Combo 1: canonical=true + visibility='PUBLIC' + non-MANUAL
        UUID validCanonId = seedIsolationMatchWithChildren(
                "M04ValidA-" + tag, "M04ValidB-" + tag, "M04ValidVenue-" + tag,
                "M04ValidComp-" + tag, "2099-OK-" + tag, LocalDate.of(2099, 1, 13),
                true, "PUBLIC", "CRICSHEET_ARCHIVE", ownerId,
                "M04ValidBat-" + tag, "M04ValidBowl-" + tag, "DEATH_BOWLER_DEPLOYED", now
        );

        // 1. Historical match browser: ONLY Combo 1 included
        mockMvc.perform(get("/api/historical/matches").param("q", tag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].matchId").value(validCanonId.toString()))
                .andExpect(jsonPath("$[0].teamA").value("M04ValidA-" + tag));

        // 2. Archive facets: Combo 1 present, Combos 2/3/4 absent
        mockMvc.perform(get("/api/historical/facets"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teams", hasItem("M04ValidA-" + tag)))
                .andExpect(jsonPath("$.venues", hasItem("M04ValidVenue-" + tag)))
                .andExpect(jsonPath("$.competitions", hasItem("M04ValidComp-" + tag)))
                .andExpect(jsonPath("$.seasons", hasItem("2099-OK-" + tag)))
                .andExpect(jsonPath("$.teams", not(hasItem("M04PrivCanA-" + tag))))
                .andExpect(jsonPath("$.teams", not(hasItem("M04NonCanA-" + tag))))
                .andExpect(jsonPath("$.teams", not(hasItem("M04ManA-" + tag))))
                .andExpect(jsonPath("$.venues", not(hasItem("M04PrivCanVenue-" + tag))))
                .andExpect(jsonPath("$.venues", not(hasItem("M04NonCanVenue-" + tag))))
                .andExpect(jsonPath("$.venues", not(hasItem("M04ManVenue-" + tag))))
                .andExpect(jsonPath("$.competitions", not(hasItem("M04PrivCanComp-" + tag))))
                .andExpect(jsonPath("$.competitions", not(hasItem("M04NonCanComp-" + tag))))
                .andExpect(jsonPath("$.competitions", not(hasItem("M04ManComp-" + tag))))
                .andExpect(jsonPath("$.seasons", not(hasItem("2099-PC-" + tag))))
                .andExpect(jsonPath("$.seasons", not(hasItem("2099-NC-" + tag))))
                .andExpect(jsonPath("$.seasons", not(hasItem("2099-MN-" + tag))));

        // 3. Scenario search: ONLY Combo 1 matched
        mockMvc.perform(post("/api/historical/scenarios/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "format": "ODI",
                                  "inningsNumber": 1,
                                  "oversRemaining": 49.0,
                                  "score": 6,
                                  "wicketsRemaining": 10,
                                  "limit": 20
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matches[*].teams", hasItem("M04ValidA-" + tag + " vs M04ValidB-" + tag)))
                .andExpect(jsonPath("$.matches[*].teams", everyItem(not(containsString("M04PrivCanA-" + tag)))))
                .andExpect(jsonPath("$.matches[*].teams", everyItem(not(containsString("M04NonCanA-" + tag)))))
                .andExpect(jsonPath("$.matches[*].teams", everyItem(not(containsString("M04ManA-" + tag)))));

        // 4. Player matchups: Combo 1 returns exact stats, Combos 2/3/4 return hasHistoricalData=false
        mockMvc.perform(get("/api/historical/matchups")
                        .param("batter", "M04ValidBat-" + tag)
                        .param("bowler", "M04ValidBowl-" + tag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasHistoricalData").value(true))
                .andExpect(jsonPath("$.runs").value(6))
                .andExpect(jsonPath("$.ballsFaced").value(6));

        for (String excludedPrefix : List.of("M04PrivCan", "M04NonCan", "M04Man")) {
            mockMvc.perform(get("/api/historical/matchups")
                            .param("batter", excludedPrefix + "Bat-" + tag)
                            .param("bowler", excludedPrefix + "Bowl-" + tag))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.hasHistoricalData").value(false));
        }

        // 5. Tactical decisions: Combo 1 returns 1 precedent, Combos 2/3/4 return 0
        mockMvc.perform(post("/api/historical/tactical-decisions/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "format": "ODI",
                                  "competition": "M04ValidComp-%s",
                                  "limit": 10
                                }
                                """.formatted(tag)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.precedents.length()").value(1))
                .andExpect(jsonPath("$.precedents[0].matchId").value(validCanonId.toString()));

        for (String excludedComp : List.of("M04PrivCanComp-" + tag, "M04NonCanComp-" + tag, "M04ManComp-" + tag)) {
            mockMvc.perform(post("/api/historical/tactical-decisions/search")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "format": "ODI",
                                      "competition": "%s",
                                      "limit": 10
                                    }
                                    """.formatted(excludedComp)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.precedents.length()").value(0));
        }

        // 6. Player discovery: Combo 1 returns real stats, Combos 2/3/4 return no archive data
        mockMvc.perform(get("/api/discovery/players/{name}", "M04ValidBat-" + tag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasArchiveData").value(true))
                .andExpect(jsonPath("$.matches").value(1))
                .andExpect(jsonPath("$.runs").value(6));

        for (String excludedBat : List.of("M04PrivCanBat-" + tag, "M04NonCanBat-" + tag, "M04ManBat-" + tag)) {
            mockMvc.perform(get("/api/discovery/players/{name}", excludedBat))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.hasArchiveData").value(false))
                    .andExpect(jsonPath("$.matches").value(0))
                    .andExpect(jsonPath("$.runs").value(0));
        }

        // 7. Bowling allocation historical context & Win-probability evaluation: ONLY Combo 1 increments metrics
        var ctxAfterValid = bowlingAllocationPredictor.loadHistoricalPatternContext(odiDeathSituation, 45);
        org.assertj.core.api.Assertions.assertThat(ctxAfterValid.phaseSampleSize())
                .isEqualTo(Math.min(200, ctxBefore.phaseSampleSize() + 1));
        org.assertj.core.api.Assertions.assertThat(ctxAfterValid.strikeBowlerDeathShare()).isGreaterThan(0.0);

        var evalAfterValid = winProbabilityEvaluator.evaluateArchive("ODI");
        org.assertj.core.api.Assertions.assertThat(evalAfterValid.totalMatchesEvaluated())
                .isEqualTo(evalBefore.totalMatchesEvaluated() + 1);
        org.assertj.core.api.Assertions.assertThat(evalAfterValid.totalSnapshotsEvaluated())
                .isGreaterThan(evalBefore.totalSnapshotsEvaluated());

        // 8. Private canonical match isolation vs legitimate owner access across MatchService, Discovery, MatchPreview & RLS
        String ownerAuth = JwtTestHelper.bearerToken(ownerId);
        String otherAuth = JwtTestHelper.bearerToken(otherUserId);

        // Anonymous & non-owner cannot read private canonical match or see it in list/search/team/preview
        mockMvc.perform(get("/api/matches/" + privCanonId))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/matches/" + privCanonId).header("Authorization", otherAuth))
                .andExpect(status().isForbidden());

        String anonMatches = mockMvc.perform(get("/api/matches"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(anonMatches).doesNotContain(privCanonId.toString());

        String otherMatches = mockMvc.perform(get("/api/matches").header("Authorization", otherAuth))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(otherMatches).doesNotContain(privCanonId.toString());

        String anonSearch = mockMvc.perform(get("/api/discovery/search").param("q", "M04PrivCanA-" + tag))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(anonSearch).doesNotContain(privCanonId.toString());

        mockMvc.perform(get("/api/discovery/teams/{name}", "M04PrivCanA-" + tag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.wins").value(0))
                .andExpect(jsonPath("$.hasArchiveData").value(false));

        mockMvc.perform(get("/api/live-matches/m04-priv-preview/preview")
                        .param("teamA", "M04PrivCanA-" + tag)
                        .param("teamB", "M04PrivCanB-" + tag)
                        .param("venue", "M04PrivCanVenue-" + tag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasArchiveData").value(false))
                .andExpect(jsonPath("$.headToHead.totalMatches").value(0));

        // Owner retains authorized access to their own private canonical match
        mockMvc.perform(get("/api/matches/" + privCanonId).header("Authorization", ownerAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchId").value(privCanonId.toString()));
        String ownerMatches = mockMvc.perform(get("/api/matches").header("Authorization", ownerAuth))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(ownerMatches).contains(privCanonId.toString());
        String ownerSearch = mockMvc.perform(get("/api/discovery/search")
                        .param("q", "M04PrivCanA-" + tag)
                        .header("Authorization", ownerAuth))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(ownerSearch).contains(privCanonId.toString());

        // V9 RLS enforces visibility='PRIVATE' even when canonical_archive=true
        var tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Integer anonRlsCount = tx.execute(st -> {
            st.setRollbackOnly();
            jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
            jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
            jdbcTemplate.execute("SELECT set_config('app.current_user_id', '', true)");
            return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM matches WHERE id = ?", Integer.class, privCanonId);
        });
        Integer otherRlsCount = tx.execute(st -> {
            st.setRollbackOnly();
            jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
            jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
            jdbcTemplate.execute("SELECT set_config('app.current_user_id', '" + otherUserId + "', true)");
            return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM matches WHERE id = ?", Integer.class, privCanonId);
        });
        Integer ownerRlsCount = tx.execute(st -> {
            st.setRollbackOnly();
            jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
            jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
            jdbcTemplate.execute("SELECT set_config('app.current_user_id', '" + ownerId + "', true)");
            return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM matches WHERE id = ?", Integer.class, privCanonId);
        });
        org.assertj.core.api.Assertions.assertThat(anonRlsCount).isZero();
        org.assertj.core.api.Assertions.assertThat(otherRlsCount).isZero();
        org.assertj.core.api.Assertions.assertThat(ownerRlsCount).isEqualTo(1);
    }

    private UUID seedIsolationMatchWithChildren(
            String teamA,
            String teamB,
            String venue,
            String competition,
            String season,
            LocalDate matchDate,
            boolean canonicalArchive,
            String visibility,
            String source,
            UUID ownerId,
            String batterName,
            String bowlerName,
            String decisionCategory,
            Instant now
    ) {
        UUID matchId = UUID.randomUUID();
        MatchEntity entity = new MatchEntity(
                matchId,
                teamA,
                teamB,
                teamA,
                venue,
                matchDate,
                50,
                MatchFormat.ODI,
                competition,
                season,
                "1",
                MatchOutcomeType.WIN,
                teamA,
                teamA + " won by 2 runs",
                source,
                null,
                null,
                null,
                canonicalArchive,
                null,
                now,
                now
        );
        entity.setVisibility(visibility);
        entity.setCreatedByUserId(ownerId);
        matchRepository.saveAndFlush(entity);

        inningsRepository.saveAndFlush(new com.crickbro.persistence.InningsEntity(
                UUID.randomUUID(), matchId, 1, teamA, teamB, now));
        inningsRepository.saveAndFlush(new com.crickbro.persistence.InningsEntity(
                UUID.randomUUID(), matchId, 2, teamB, teamA, now));

        for (int b = 1; b <= 6; b++) {
            ballEventRepository.save(com.crickbro.persistence.BallEventEntity.fromDomain(
                    new com.crickbro.domain.BallEvent(
                            UUID.randomUUID(), "iso-" + matchId + "-1-" + b, matchId, 1, b, 0, b,
                            batterName, batterName + "-NS", bowlerName,
                            1, 0, com.crickbro.domain.ExtraType.NONE, 1, true, false, null, null, null, now
                    ), now));
            ballEventRepository.save(com.crickbro.persistence.BallEventEntity.fromDomain(
                    new com.crickbro.domain.BallEvent(
                            UUID.randomUUID(), "iso-" + matchId + "-2-" + b, matchId, 2, b, 0, b,
                            teamB + "-Bat", teamB + "-NS", teamA + "-Bowl",
                            b == 1 ? 4 : 0, 0, com.crickbro.domain.ExtraType.NONE, b == 1 ? 4 : 0, true, false, null, null, null, now
                    ), now));
        }
        ballEventRepository.flush();

        matchupStatRepository.saveAndFlush(new com.crickbro.persistence.PlayerMatchupStatEntity(
                UUID.randomUUID(), matchId, 1, null, null, batterName, bowlerName,
                6, 6, 6, 0, 0, 0, 0, 0, "{}", now
        ));

        tacticalEventRepository.saveAndFlush(new com.crickbro.persistence.HistoricalTacticalEventEntity(
                UUID.randomUUID(), matchId, "ODI",
                competition, season, matchDate, 1, 45,
                teamA, teamB,
                220, 4, 264, 6.0,
                null, null, null, "DEATH",
                decisionCategory, bowlerName, 7.0, 5.1,
                batterName, batterName + "-NS", "[]", "[]",
                "Prior 2 overs: 10 runs, 0 wickets", 6, 0,
                18, 1, Boolean.FALSE, teamA + " won by 2 runs",
                "ODI death over precedent", "Archive note", "HIGH", now
        ));
        return matchId;
    }
}
