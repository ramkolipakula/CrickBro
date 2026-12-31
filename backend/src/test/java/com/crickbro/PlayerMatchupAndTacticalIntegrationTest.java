package com.crickbro;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.intelligence.BowlingAllocationPredictor;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import com.crickbro.support.JwtTestHelper;
import com.crickbro.support.PostgresIntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PlayerMatchupAndTacticalIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private BowlingAllocationPredictor bowlingAllocationPredictor;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void computesAuthenticBatterVsBowlerStatsWithFiltersDedupAndTacticalPrecedents() throws Exception {
        String matchT20 = """
                {
                  "info": {
                    "match_type": "T20",
                    "overs": 2,
                    "season": "2024",
                    "event": { "name": "Premier T20 League" },
                    "dates": ["2024-04-11"],
                    "teams": ["Royal Challengers", "Mumbai"],
                    "venue": "Wankhede Stadium",
                    "registry": {
                      "people": {
                        "V Kohli": "ba607b88",
                        "JJ Bumrah": "462411b3",
                        "F du Plessis": "ab12cd34"
                      }
                    },
                    "outcome": { "winner": "Mumbai", "by": { "wickets": 7 } }
                  },
                  "innings": [
                    {
                      "team": "Royal Challengers",
                      "overs": [
                        {
                          "over": 0,
                          "deliveries": [
                            { "batter": "V Kohli", "non_striker": "F du Plessis", "bowler": "JJ Bumrah", "runs": { "batter": 4, "extras": 0, "total": 4 } },
                            { "batter": "V Kohli", "non_striker": "F du Plessis", "bowler": "JJ Bumrah", "extras": { "wides": 1 }, "runs": { "batter": 0, "extras": 1, "total": 1 } },
                            { "batter": "V Kohli", "non_striker": "F du Plessis", "bowler": "JJ Bumrah", "extras": { "noballs": 1 }, "runs": { "batter": 6, "extras": 1, "total": 7 } },
                            { "batter": "V Kohli", "non_striker": "F du Plessis", "bowler": "JJ Bumrah", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "V Kohli", "non_striker": "F du Plessis", "bowler": "JJ Bumrah", "runs": { "batter": 0, "extras": 0, "total": 0 }, "wickets": [{ "kind": "caught", "player_out": "V Kohli", "fielders": [{ "name": "Ishan Kishan" }] }] },
                            { "batter": "RM Patidar", "non_striker": "F du Plessis", "bowler": "JJ Bumrah", "runs": { "batter": 1, "extras": 0, "total": 1 } },
                            { "batter": "F du Plessis", "non_striker": "RM Patidar", "bowler": "JJ Bumrah", "runs": { "batter": 0, "extras": 0, "total": 0 }, "wickets": [{ "kind": "run out", "player_out": "F du Plessis" }] }
                          ]
                        }
                      ]
                    },
                    {
                      "team": "Mumbai",
                      "overs": [
                        {
                          "over": 0,
                          "deliveries": [
                            { "batter": "RG Sharma", "non_striker": "Ishan Kishan", "bowler": "Mohammed Siraj", "runs": { "batter": 4, "extras": 0, "total": 4 } },
                            { "batter": "RG Sharma", "non_striker": "Ishan Kishan", "bowler": "Mohammed Siraj", "runs": { "batter": 2, "extras": 0, "total": 2 } },
                            { "batter": "RG Sharma", "non_striker": "Ishan Kishan", "bowler": "Mohammed Siraj", "runs": { "batter": 1, "extras": 0, "total": 1 } },
                            { "batter": "RG Sharma", "non_striker": "Ishan Kishan", "bowler": "Mohammed Siraj", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "RG Sharma", "non_striker": "Ishan Kishan", "bowler": "Mohammed Siraj", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "RG Sharma", "non_striker": "Ishan Kishan", "bowler": "Mohammed Siraj", "runs": { "batter": 0, "extras": 0, "total": 0 } }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """;

        String matchOdi = """
                {
                  "info": {
                    "match_type": "ODI",
                    "overs": 50,
                    "season": "2023",
                    "event": { "name": "India Inter-Squad ODI" },
                    "dates": ["2023-10-05"],
                    "teams": ["Blue XI", "Gold XI"],
                    "venue": "Chinnaswamy",
                    "registry": {
                      "people": {
                        "V Kohli": "ba607b88",
                        "JJ Bumrah": "462411b3"
                      }
                    },
                    "outcome": { "winner": "Blue XI", "by": { "runs": 10 } }
                  },
                  "innings": [
                    {
                      "team": "Blue XI",
                      "overs": [
                        {
                          "over": 0,
                          "deliveries": [
                            { "batter": "V Kohli", "non_striker": "KL Rahul", "bowler": "JJ Bumrah", "runs": { "batter": 4, "extras": 0, "total": 4 } },
                            { "batter": "V Kohli", "non_striker": "KL Rahul", "bowler": "JJ Bumrah", "runs": { "batter": 1, "extras": 0, "total": 1 } },
                            { "batter": "KL Rahul", "non_striker": "V Kohli", "bowler": "JJ Bumrah", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "KL Rahul", "non_striker": "V Kohli", "bowler": "JJ Bumrah", "runs": { "batter": 2, "extras": 0, "total": 2 } },
                            { "batter": "KL Rahul", "non_striker": "V Kohli", "bowler": "JJ Bumrah", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "KL Rahul", "non_striker": "V Kohli", "bowler": "JJ Bumrah", "runs": { "batter": 0, "extras": 0, "total": 0 } }
                          ]
                        }
                      ]
                    },
                    {
                      "team": "Gold XI",
                      "overs": [
                        {
                          "over": 0,
                          "deliveries": [
                            { "batter": "R Jadeja", "non_striker": "S Gill", "bowler": "M Shami", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "R Jadeja", "non_striker": "S Gill", "bowler": "M Shami", "runs": { "batter": 1, "extras": 0, "total": 1 } },
                            { "batter": "S Gill", "non_striker": "R Jadeja", "bowler": "M Shami", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "S Gill", "non_striker": "R Jadeja", "bowler": "M Shami", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "S Gill", "non_striker": "R Jadeja", "bowler": "M Shami", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "S Gill", "non_striker": "R Jadeja", "bowler": "M Shami", "runs": { "batter": 0, "extras": 0, "total": 0 } }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """;

        MockMultipartFile f1 = new MockMultipartFile("files", "t20.json", "application/json", matchT20.getBytes(StandardCharsets.UTF_8));
        MockMultipartFile f2 = new MockMultipartFile("files", "odi.json", "application/json", matchOdi.getBytes(StandardCharsets.UTF_8));
        MockMultipartFile f1Dup = new MockMultipartFile("files", "t20-dup.json", "application/json", matchT20.getBytes(StandardCharsets.UTF_8));

        MvcResult batchRes = mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(f1).file(f2).file(f1Dup)
                        .header("Authorization", JwtTestHelper.defaultBearerToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(2))
                .andExpect(jsonPath("$.skippedDuplicateCount").value(1))
                .andReturn();

        String t20MatchId = objectMapper.readTree(batchRes.getResponse().getContentAsString())
                .get("importedMatches").get(0).get("matchId").asText();

        // Full-name resolution: "Virat Kohli" vs "Jasprit Bumrah" across both T20 & ODI (4+6+0+0 + 4+1 = 15 runs; 4 + 2 = 6 ballsFaced; 5 legalBalls; 1 caught dismissal)
        MvcResult allRes = mockMvc.perform(get("/api/historical/matchups")
                        .param("batter", "Virat Kohli")
                        .param("bowler", "Jasprit Bumrah"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasHistoricalData").value(true))
                .andExpect(jsonPath("$.zeroDismissalsInObservedData").value(false))
                .andExpect(jsonPath("$.runs").value(15))
                .andExpect(jsonPath("$.ballsFaced").value(6))
                .andExpect(jsonPath("$.legalBalls").value(5))
                .andExpect(jsonPath("$.fours").value(2))
                .andExpect(jsonPath("$.sixes").value(1))
                .andExpect(jsonPath("$.dismissals").value(1))
                .andExpect(jsonPath("$.dismissalTypes.CAUGHT").value(1))
                .andReturn();

        JsonNode allJson = objectMapper.readTree(allRes.getResponse().getContentAsString());
        assertThat(allJson.get("formatBreakdown")).hasSize(2);

        // Run-out against F du Plessis must NOT count as Bumrah dismissal -> zeroDismissalsInObservedData = true
        mockMvc.perform(get("/api/historical/matchups")
                        .param("batter", "F du Plessis")
                        .param("bowler", "JJ Bumrah"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasHistoricalData").value(true))
                .andExpect(jsonPath("$.zeroDismissalsInObservedData").value(true))
                .andExpect(jsonPath("$.dismissals").value(0))
                .andExpect(jsonPath("$.nonBowlerDismissals").value(1))
                .andExpect(jsonPath("$.averageRunsPerDismissal").doesNotExist());

        // Never met pair -> hasHistoricalData = false (distinct from zero dismissals!)
        mockMvc.perform(get("/api/historical/matchups")
                        .param("batter", "V Kohli")
                        .param("bowler", "M Shami"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasHistoricalData").value(false))
                .andExpect(jsonPath("$.zeroDismissalsInObservedData").value(false))
                .andExpect(jsonPath("$.ballsFaced").value(0));

        // Format filter: ODI only -> 5 runs off 2 balls, 0 dismissals
        mockMvc.perform(get("/api/historical/matchups")
                        .param("batter", "V Kohli")
                        .param("bowler", "JJ Bumrah")
                        .param("format", "ODI"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runs").value(5))
                .andExpect(jsonPath("$.ballsFaced").value(2))
                .andExpect(jsonPath("$.dismissals").value(0))
                .andExpect(jsonPath("$.zeroDismissalsInObservedData").value(true));

        // Tactical decisions search
        String tacticalQuery = """
                {
                  "format": "T20",
                  "inningsNumber": 1,
                  "oversRemaining": 2.0,
                  "score": 0,
                  "wicketsRemaining": 10,
                  "limit": 5
                }
                """;
        mockMvc.perform(post("/api/historical/tactical-decisions/search")
                        .contentType("application/json")
                        .content(tacticalQuery))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evaluatedEventsCount").isNumber())
                .andExpect(jsonPath("$.precedents").isArray())
                .andExpect(jsonPath("$.precedents[0].bowlerChosen").exists())
                .andExpect(jsonPath("$.precedents[0].missingDataNotes").exists());

        mockMvc.perform(get("/api/matches/" + t20MatchId + "/tactical-precedents"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.precedents").isArray());

        // Win probability backtesting evaluation across canonical archived matches
        mockMvc.perform(get("/api/intelligence/win-probability/evaluation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalMatchesEvaluated").value(org.hamcrest.Matchers.greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.totalSnapshotsEvaluated").isNumber())
                .andExpect(jsonPath("$.calibrationBins").isArray())
                .andExpect(jsonPath("$.calibrationBins.length()").value(10));

        mockMvc.perform(get("/api/intelligence/win-probability/evaluation").param("format", "ODI"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalMatchesEvaluated").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));
    }

    @Test
    void historicalDeathBowlerTacticalPriorIsNonZeroAfterCanonicalDeathOverImport() throws Exception {
        String t20WithDeath = """
                {
                  "info": {
                    "match_type": "T20",
                    "overs": 5,
                    "season": "2024",
                    "event": { "name": "Death Prior Cup" },
                    "dates": ["2024-05-01"],
                    "teams": ["Mumbai", "Chennai"],
                    "venue": "Wankhede Stadium",
                    "registry": {
                      "people": {
                        "JJ Bumrah": "462411b3"
                      }
                    },
                    "outcome": { "winner": "Mumbai", "by": { "runs": 12 } }
                  },
                  "innings": [
                    {
                      "team": "Chennai",
                      "overs": [
                        {
                          "over": 0,
                          "deliveries": [
                            { "batter": "R Gaikwad", "non_striker": "D Conway", "bowler": "JJ Bumrah", "runs": { "batter": 1, "extras": 0, "total": 1 } },
                            { "batter": "D Conway", "non_striker": "R Gaikwad", "bowler": "JJ Bumrah", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "D Conway", "non_striker": "R Gaikwad", "bowler": "JJ Bumrah", "runs": { "batter": 2, "extras": 0, "total": 2 } },
                            { "batter": "D Conway", "non_striker": "R Gaikwad", "bowler": "JJ Bumrah", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "D Conway", "non_striker": "R Gaikwad", "bowler": "JJ Bumrah", "runs": { "batter": 1, "extras": 0, "total": 1 } },
                            { "batter": "R Gaikwad", "non_striker": "D Conway", "bowler": "JJ Bumrah", "runs": { "batter": 0, "extras": 0, "total": 0 } }
                          ]
                        },
                        {
                          "over": 1,
                          "deliveries": [
                            { "batter": "R Gaikwad", "non_striker": "D Conway", "bowler": "TA Boult", "runs": { "batter": 1, "extras": 0, "total": 1 } },
                            { "batter": "D Conway", "non_striker": "R Gaikwad", "bowler": "TA Boult", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "D Conway", "non_striker": "R Gaikwad", "bowler": "TA Boult", "runs": { "batter": 1, "extras": 0, "total": 1 } },
                            { "batter": "R Gaikwad", "non_striker": "D Conway", "bowler": "TA Boult", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "R Gaikwad", "non_striker": "D Conway", "bowler": "TA Boult", "runs": { "batter": 1, "extras": 0, "total": 1 } },
                            { "batter": "D Conway", "non_striker": "R Gaikwad", "bowler": "TA Boult", "runs": { "batter": 0, "extras": 0, "total": 0 } }
                          ]
                        },
                        {
                          "over": 2,
                          "deliveries": [
                            { "batter": "MS Dhoni", "non_striker": "R Jadeja", "bowler": "JJ Bumrah", "runs": { "batter": 1, "extras": 0, "total": 1 } },
                            { "batter": "R Jadeja", "non_striker": "MS Dhoni", "bowler": "JJ Bumrah", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "R Jadeja", "non_striker": "MS Dhoni", "bowler": "JJ Bumrah", "runs": { "batter": 4, "extras": 0, "total": 4 } },
                            { "batter": "R Jadeja", "non_striker": "MS Dhoni", "bowler": "JJ Bumrah", "runs": { "batter": 1, "extras": 0, "total": 1 } },
                            { "batter": "MS Dhoni", "non_striker": "R Jadeja", "bowler": "JJ Bumrah", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                            { "batter": "MS Dhoni", "non_striker": "R Jadeja", "bowler": "JJ Bumrah", "runs": { "batter": 0, "extras": 0, "total": 0 } }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """;

        MockMultipartFile file = new MockMultipartFile(
                "files", "t20-death.json", "application/json", t20WithDeath.getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(file)
                        .header("Authorization", JwtTestHelper.defaultBearerToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(1));

        MatchSituation deathSituation = new MatchSituation(
                "sim-death",
                "Mumbai vs Chennai",
                MatchFormat.T20,
                2,
                "Chennai",
                "Mumbai",
                160,
                5,
                108,
                20,
                175,
                15,
                8.89,
                7.50,
                false,
                null,
                java.util.List.of(),
                java.util.List.of(),
                java.util.List.of(),
                "SIM"
        );
        BowlingAllocationPredictor.PatternContext ctx = bowlingAllocationPredictor.loadHistoricalPatternContext(deathSituation, 19);
        assertThat(ctx.phaseSampleSize()).isGreaterThan(0);
        assertThat(ctx.strikeBowlerDeathShare()).isGreaterThan(0.0);
    }

    @Test
    void unkeyedDuplicateBowlerRemainsExplicitlyAmbiguousWithoutSilentMerge() throws Exception {
        String matchWithoutRegistry = """
                {
                  "info": {
                    "match_type": "T20",
                    "overs": 1,
                    "season": "2024",
                    "event": { "name": "Ambiguity Check Cup" },
                    "dates": ["2024-06-01"],
                    "teams": ["Iso Alpha", "Iso Beta"],
                    "venue": "Iso Ground",
                    "outcome": { "winner": "Iso Alpha", "by": { "runs": 5 } }
                  },
                  "innings": [
                    {
                      "team": "Iso Alpha",
                      "overs": [
                        {
                          "over": 0,
                          "deliveries": [
                            { "batter": "ZZ TestBatter", "non_striker": "ZZ TestPartner", "bowler": "ZZ TestBowler", "runs": { "batter": 1, "extras": 0, "total": 1 } }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """;
        String matchWithRegistry = """
                {
                  "info": {
                    "match_type": "T20",
                    "overs": 1,
                    "season": "2024",
                    "event": { "name": "Ambiguity Check Cup" },
                    "dates": ["2024-06-02"],
                    "teams": ["Iso Alpha", "Iso Beta"],
                    "venue": "Iso Ground",
                    "registry": {
                      "people": {
                        "ZZ TestBowler": "zz88test"
                      }
                    },
                    "outcome": { "winner": "Iso Alpha", "by": { "runs": 6 } }
                  },
                  "innings": [
                    {
                      "team": "Iso Alpha",
                      "overs": [
                        {
                          "over": 0,
                          "deliveries": [
                            { "batter": "ZZ TestBatter", "non_striker": "ZZ TestPartner", "bowler": "ZZ TestBowler", "runs": { "batter": 2, "extras": 0, "total": 2 } }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """;

        UUID m1 = null;
        UUID m2 = null;
        try {
            MvcResult r1 = mockMvc.perform(multipart("/api/historical/import/batch")
                            .file(new MockMultipartFile("files", "iso-unkeyed.json", "application/json", matchWithoutRegistry.getBytes(StandardCharsets.UTF_8)))
                            .header("Authorization", JwtTestHelper.defaultBearerToken()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.importedCount").value(1))
                    .andReturn();
            m1 = UUID.fromString(objectMapper.readTree(r1.getResponse().getContentAsString()).get("importedMatches").get(0).get("matchId").asText());

            MvcResult r2 = mockMvc.perform(multipart("/api/historical/import/batch")
                            .file(new MockMultipartFile("files", "iso-keyed.json", "application/json", matchWithRegistry.getBytes(StandardCharsets.UTF_8)))
                            .header("Authorization", JwtTestHelper.defaultBearerToken()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.importedCount").value(1))
                    .andReturn();
            m2 = UUID.fromString(objectMapper.readTree(r2.getResponse().getContentAsString()).get("importedMatches").get(0).get("matchId").asText());

            mockMvc.perform(get("/api/historical/matchups")
                            .param("batter", "ZZ TestBatter")
                            .param("bowler", "ZZ TestBowler"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.hasHistoricalData").value(false))
                    .andExpect(jsonPath("$.ambiguousBowlerCandidates.length()").value(2));
        } finally {
            if (m1 != null) jdbcTemplate.update("DELETE FROM matches WHERE id = ?", m1);
            if (m2 != null) jdbcTemplate.update("DELETE FROM matches WHERE id = ?", m2);
            jdbcTemplate.update("DELETE FROM players WHERE normalized_name IN ('zz testbowler', 'zz testbatter', 'zz testpartner')");
        }
    }
}
