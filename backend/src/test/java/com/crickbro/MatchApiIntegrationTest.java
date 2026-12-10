package com.crickbro;

import com.crickbro.support.JwtTestHelper;
import com.crickbro.support.PostgresIntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MatchApiIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void createMatchSubmitBallsVerifyIdempotencyAndCompleteMatch() throws Exception {
        String createPayload = """
                {
                  "teamA": "Royal Challengers",
                  "teamB": "Super Kings",
                  "battingFirstTeam": "Royal Challengers",
                  "venue": "Chinnaswamy Stadium",
                  "matchDate": "2026-04-15",
                  "oversPerInnings": 1
                }
                """;

        MvcResult createResult = mockMvc.perform(post("/api/matches")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.teamA").value("Royal Challengers"))
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andReturn();

        JsonNode created = objectMapper.readTree(createResult.getResponse().getContentAsString());
        String matchId = created.get("matchId").asText();

        // Submit ball 1 with explicit idempotency key
        String ball1 = """
                {
                  "idempotencyKey": "rcb-csk-1-1",
                  "batter": "Kohli",
                  "nonStriker": "Faf",
                  "bowler": "Chahar",
                  "batterRuns": 4,
                  "extras": 0,
                  "extraType": "NONE",
                  "wicket": false
                }
                """;

        mockMvc.perform(post("/api/matches/" + matchId + "/events")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ball1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate").value(false))
                .andExpect(jsonPath("$.score.runs").value(4))
                .andExpect(jsonPath("$.score.overs").value("0.1"));

        // Re-submit SAME ball with SAME idempotency key -> must be marked duplicate and NOT alter score
        mockMvc.perform(post("/api/matches/" + matchId + "/events")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ball1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate").value(true))
                .andExpect(jsonPath("$.score.runs").value(4))
                .andExpect(jsonPath("$.score.overs").value("0.1"));

        // Submit 5 more legal balls to finish 1-over innings (4 + 1 + 0 + 2 + 6 + 1 = 14 runs -> target 15)
        int[] remainingRuns = {1, 0, 2, 6, 1};
        String[] strikers = {"Kohli", "Faf", "Faf", "Faf", "Faf"};
        String[] nonStrikers = {"Faf", "Kohli", "Kohli", "Kohli", "Kohli"};
        for (int i = 0; i < remainingRuns.length; i++) {
            String payload = """
                    {
                      "idempotencyKey": "rcb-csk-1-%d",
                      "batter": "%s",
                      "nonStriker": "%s",
                      "bowler": "Chahar",
                      "batterRuns": %d,
                      "extras": 0,
                      "extraType": "NONE",
                      "wicket": false
                    }
                    """.formatted(i + 2, strikers[i], nonStrikers[i], remainingRuns[i]);
            mockMvc.perform(post("/api/matches/" + matchId + "/events")
                            .header("Authorization", JwtTestHelper.defaultBearerToken())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isOk());
        }

        // Check score transitions to innings 2 with target 15
        mockMvc.perform(get("/api/matches/" + matchId + "/score")
                        .header("Authorization", JwtTestHelper.defaultBearerToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentInningsNumber").value(2))
                .andExpect(jsonPath("$.target").value(15))
                .andExpect(jsonPath("$.battingTeam").value("Super Kings"));

        // Innings 2: chase 15 in 3 balls (6, 6, 4 = 16)
        int[] chaseRuns = {6, 6, 4};
        for (int i = 0; i < chaseRuns.length; i++) {
            String payload = """
                    {
                      "idempotencyKey": "rcb-csk-2-%d",
                      "batter": "Ruturaj",
                      "nonStriker": "Conway",
                      "bowler": "Siraj",
                      "batterRuns": %d,
                      "extras": 0,
                      "extraType": "NONE",
                      "wicket": false
                    }
                    """.formatted(i + 1, chaseRuns[i]);
            mockMvc.perform(post("/api/matches/" + matchId + "/events")
                            .header("Authorization", JwtTestHelper.defaultBearerToken())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isOk());
        }

        MvcResult finalResult = mockMvc.perform(get("/api/matches/" + matchId)
                        .header("Authorization", JwtTestHelper.defaultBearerToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.winnerTeam").value("Super Kings"))
                .andExpect(jsonPath("$.resultSummary").value("Super Kings won by 10 wickets"))
                .andReturn();

        JsonNode finalJson = objectMapper.readTree(finalResult.getResponse().getContentAsString());
        assertThat(finalJson.get("innings1").get("totalRuns").asInt()).isEqualTo(14);
        assertThat(finalJson.get("innings2").get("totalRuns").asInt()).isEqualTo(16);

        // Verify persisted events count = 6 + 3 = 9 (duplicate was NOT persisted)
        MvcResult eventsResult = mockMvc.perform(get("/api/matches/" + matchId + "/events")
                        .header("Authorization", JwtTestHelper.defaultBearerToken()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode eventsJson = objectMapper.readTree(eventsResult.getResponse().getContentAsString());
        assertThat(eventsJson.size()).isEqualTo(9);
    }
}
