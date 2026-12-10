package com.crickbro;

import com.crickbro.ai.AiCompanionService;
import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.DismissalType;
import com.crickbro.domain.ExtraType;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.persistence.BallEventEntity;
import com.crickbro.persistence.BallEventRepository;
import com.crickbro.persistence.InningsEntity;
import com.crickbro.persistence.InningsRepository;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.persistence.PlayerEntity;
import com.crickbro.persistence.PlayerRepository;
import com.crickbro.social.ReelEntity;
import com.crickbro.social.ReelRepository;
import com.crickbro.support.JwtTestHelper;
import com.crickbro.support.PostgresIntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "crickbro.seed.demo-data=true")
class ValidationAndPaginationIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ReelRepository reelRepository;

    @Autowired
    private MatchRepository matchRepository;

    @Autowired
    private InningsRepository inningsRepository;

    @Autowired
    private BallEventRepository ballEventRepository;

    @Autowired
    private PlayerRepository playerRepository;

    @Test
    void queryParamBoundsAndTypedRequestBodiesReturn400WithCorrelationId() throws Exception {
        mockMvc.perform(get("/api/matches").param("page", "-1").param("size", "10"))
                .andExpect(status().isBadRequest())
                .andExpect(header().exists("X-Correlation-Id"))
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(get("/api/matches").param("page", "0").param("size", "500"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(post("/api/streaming/matchmaking/join")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientId\":\"fan-val\",\"mode\":\"INVALID_MODE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.mode").exists());

        mockMvc.perform(post("/api/streaming/matchmaking/report")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Spam\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.sessionId").exists());

        mockMvc.perform(put("/api/preferences")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientId\":\"fan-val\",\"email\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.email").exists());

        mockMvc.perform(post("/api/historical/tactical-decisions/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oversRemaining\":-2,\"limit\":500}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        String longTitle = "x".repeat(200);
        mockMvc.perform(post("/api/ai/conversations")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + longTitle + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.title").exists());
    }

    @Test
    void reelReportValidatesBodyAndChecksExistenceWithoutControllerRepoLeak() throws Exception {
        UUID missingReel = UUID.randomUUID();

        mockMvc.perform(post("/api/reels/" + missingReel + "/report")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.reason").exists());

        mockMvc.perform(post("/api/reels/" + missingReel + "/report")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Spam\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        List<ReelEntity> existing = reelRepository.findAll();
        assertThat(existing).isNotEmpty();
        UUID validId = existing.get(0).getId();

        mockMvc.perform(post("/api/reels/" + validId + "/report")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Misleading stat\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REPORTED"));
    }

    @Test
    void listEndpointsReturnBoundedArrayWithPaginationAndCorrelationHeaders() throws Exception {
        // Create 3 local matches
        List<String> matchIds = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            MvcResult res = mockMvc.perform(post("/api/matches")
                            .header("Authorization", JwtTestHelper.defaultBearerToken())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "teamA": "Team %dA",
                                      "teamB": "Team %dB",
                                      "battingFirstTeam": "Team %dA",
                                      "oversPerInnings": 20
                                    }
                                    """.formatted(i, i, i)))
                    .andExpect(status().isCreated())
                    .andReturn();
            matchIds.add(objectMapper.readTree(res.getResponse().getContentAsString()).get("matchId").asText());
        }

        // Submit 3 ball events on the first match
        String firstMatchId = matchIds.get(0);
        for (int i = 1; i <= 3; i++) {
            mockMvc.perform(post("/api/matches/" + firstMatchId + "/events")
                            .header("Authorization", JwtTestHelper.defaultBearerToken())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "idempotencyKey": "pag-ball-%d",
                                      "batter": "Batter A",
                                      "nonStriker": "Batter B",
                                      "bowler": "Bowler X",
                                      "batterRuns": 1,
                                      "extras": 0,
                                      "extraType": "NONE",
                                      "wicket": false
                                    }
                                    """.formatted(i)))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(get("/api/matches").param("page", "0").param("size", "2")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .header("X-Correlation-Id", "corr-match-123"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-Id", "corr-match-123"))
                .andExpect(header().string("X-Page", "0"))
                .andExpect(header().string("X-Size", "2"))
                .andExpect(header().exists("X-Total-Elements"))
                .andExpect(header().exists("X-Total-Pages"))
                .andExpect(jsonPath("$.length()").value(2));

        mockMvc.perform(get("/api/matches/" + firstMatchId + "/events")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Page", "1"))
                .andExpect(header().string("X-Size", "2"))
                .andExpect(header().string("X-Total-Elements", "3"))
                .andExpect(header().string("X-Total-Pages", "2"))
                .andExpect(jsonPath("$.length()").value(1));

        mockMvc.perform(get("/api/reels").param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Page", "0"))
                .andExpect(header().string("X-Size", "2"))
                .andExpect(jsonPath("$.length()").value(2));

        UUID reelId = reelRepository.findAll().get(0).getId();
        for (int i = 1; i <= 3; i++) {
            mockMvc.perform(post("/api/reels/" + reelId + "/comments")
                            .header("Authorization", JwtTestHelper.defaultBearerToken())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"authorName\":\"Fan\",\"body\":\"Comment " + i + "\"}"))
                    .andExpect(status().isCreated());
        }
        mockMvc.perform(get("/api/reels/" + reelId + "/comments").param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Page", "0"))
                .andExpect(header().string("X-Size", "2"))
                .andExpect(jsonPath("$.length()").value(2));

        for (int i = 1; i <= 3; i++) {
            mockMvc.perform(post("/api/ai/conversations")
                            .header("Authorization", JwtTestHelper.defaultBearerToken())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"title\":\"Briefing " + i + "\"}"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/ai/conversations").param("page", "0").param("size", "2")
                        .header("Authorization", JwtTestHelper.defaultBearerToken()))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Page", "0"))
                .andExpect(header().string("X-Size", "2"))
                .andExpect(jsonPath("$.length()").value(2));

        Instant now = Instant.now();
        for (int i = 1; i <= 3; i++) {
            UUID pid = UUID.randomUUID();
            playerRepository.saveAndFlush(new PlayerEntity(
                    pid, "p-" + pid, "Player " + i, "Player " + i, "player " + i, "India", now, now
            ));
        }
        mockMvc.perform(get("/api/historical/players").param("q", "").param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Page", "0"))
                .andExpect(header().string("X-Size", "2"))
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void aiCompanionSurfacesMatchContextLookupErrorNoticeInsteadOfSilentlyIgnoring() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/ai/chat")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "prompt": "Why does this over matter?",
                                  "matchId": "not-a-valid-uuid",
                                  "matchSource": "LOCAL"
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(json.get("responseMode").asText()).isEqualTo("GROUNDED_DEGRADED");
        assertThat(json.get("answer").asText()).containsIgnoringCase("unavailable");
    }

    @Test
    void discoveryProfileUnbeatenAverageIsNullAndDismissalTypesFollowDomainPredicates() throws Exception {
        Instant now = Instant.now();
        UUID matchId = UUID.randomUUID();
        matchRepository.saveAndFlush(new MatchEntity(
                matchId, "India", "England", "India", "Lords", java.time.LocalDate.of(2024, 7, 10), 90,
                MatchFormat.TEST, "Test Series", "2024", "1", MatchOutcomeType.WIN, "India", "India won",
                "CRICSHEET", null, "disc-" + matchId, null, true, 5, now, now
        ));
        inningsRepository.saveAndFlush(new InningsEntity(UUID.randomUUID(), matchId, 1, "India", "England", now));
        ballEventRepository.saveAndFlush(BallEventEntity.fromDomain(new BallEvent(
                UUID.randomUUID(), "d1", matchId, 1, 1, 0, 1,
                "Unbeaten Star", "Partner", "Bowler One",
                4, 0, ExtraType.NONE, 4, true, false, null, null, null, now
        ), now));
        ballEventRepository.saveAndFlush(BallEventEntity.fromDomain(new BallEvent(
                UUID.randomUUID(), "d2", matchId, 1, 2, 0, 2,
                "Unbeaten Star", "Partner", "Bowler One",
                0, 0, ExtraType.NONE, 0, true, true, DismissalType.RETIRED_HURT, "Unbeaten Star", null, now
        ), now));
        ballEventRepository.saveAndFlush(BallEventEntity.fromDomain(new BallEvent(
                UUID.randomUUID(), "d3", matchId, 1, 3, 0, 3,
                "Partner", "Unbeaten Star", "Bowler One",
                0, 0, ExtraType.NONE, 0, true, true, DismissalType.RUN_OUT, "Partner", null, now
        ), now));

        mockMvc.perform(get("/api/discovery/players/Unbeaten Star"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runs").value(4))
                .andExpect(jsonPath("$.average").doesNotExist());

        mockMvc.perform(get("/api/discovery/players/Bowler One"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.wickets").value(0));
    }

    @Test
    void testFourthInningsScenarioQueryAndDtoSizeBoundsEnforced() throws Exception {
        mockMvc.perform(post("/api/historical/scenarios/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "format": "TEST",
                                  "inningsNumber": 4,
                                  "oversRemaining": 85.0,
                                  "score": 180,
                                  "target": 300,
                                  "wicketsRemaining": 6
                                }
                                """))
                .andExpect(status().isOk());

        String over2000 = "x".repeat(2005);
        String over500 = "y".repeat(505);
        String over1000 = "z".repeat(1005);
        String over160 = "s".repeat(165);

        mockMvc.perform(post("/api/ai/chat")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"" + over2000 + "\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/reels")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Title\",\"caption\":\"" + over500 + "\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/reels/" + UUID.randomUUID() + "/comments")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"authorName\":\"Fan\",\"body\":\"" + over1000 + "\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/streaming/matchmaking/session/" + UUID.randomUUID() + "/message")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"senderAlias\":\"Fan\",\"body\":\"" + over1000 + "\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/replays/import")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceName\":\"" + over160 + "\",\"cricsheetJson\":\"{}\"}"))
                .andExpect(status().isBadRequest());

        List<String> tooManyTeams = new ArrayList<>();
        for (int i = 0; i < 26; i++) {
            tooManyTeams.add("\"Team" + i + "\"");
        }
        mockMvc.perform(put("/api/preferences")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientId\":\"test-client\",\"favoriteTeams\":[" + String.join(",", tooManyTeams) + "]}"))
                .andExpect(status().isBadRequest());
    }
}
