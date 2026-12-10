package com.crickbro;

import com.crickbro.support.JwtTestHelper;
import com.crickbro.support.PostgresIntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class HistoricalReplayIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void deterministicAndStepReplayProduceConsistentFinalScore() throws Exception {
        String fixtureJson = new ClassPathResource("fixtures/sample-cricsheet-t20.json")
                .getContentAsString(StandardCharsets.UTF_8);

        String importPayload = objectMapper.writeValueAsString(
                new ImportBody("sample-cricsheet-t20.json", fixtureJson));

        MvcResult importResult = mockMvc.perform(post("/api/replays/import")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(importPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.currentPosition").value(0))
                .andExpect(jsonPath("$.totalEvents").value(26))
                .andReturn();

        JsonNode imported = objectMapper.readTree(importResult.getResponse().getContentAsString());
        String matchId = imported.get("matchId").asText();

        // Step 2 events: 4 runs + 1 wide = 5 runs, 0.1 overs
        mockMvc.perform(post("/api/matches/" + matchId + "/replay")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mode\":\"STEP\",\"steps\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAUSED"))
                .andExpect(jsonPath("$.currentPosition").value(2))
                .andExpect(jsonPath("$.score.runs").value(5))
                .andExpect(jsonPath("$.score.overs").value("0.1"));

        // Deterministic full replay of remaining events
        MvcResult fullResult = mockMvc.perform(post("/api/matches/" + matchId + "/replay")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mode\":\"DETERMINISTIC\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.currentPosition").value(26))
                .andExpect(jsonPath("$.score.innings1.totalRuns").value(25))
                .andExpect(jsonPath("$.score.innings1.wickets").value(2))
                .andExpect(jsonPath("$.score.innings1.overs").value("2.0"))
                .andExpect(jsonPath("$.score.target").value(26))
                .andExpect(jsonPath("$.score.innings2.totalRuns").value(23))
                .andExpect(jsonPath("$.score.innings2.wickets").value(2))
                .andExpect(jsonPath("$.score.innings2.overs").value("2.0"))
                .andExpect(jsonPath("$.score.winnerTeam").value("India"))
                .andExpect(jsonPath("$.score.resultSummary").value("India won by 2 runs"))
                .andReturn();

        JsonNode firstRun = objectMapper.readTree(fullResult.getResponse().getContentAsString());

        // Reset and replay deterministically from start -> must yield identical score
        mockMvc.perform(post("/api/matches/" + matchId + "/replay")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"RESET\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.currentPosition").value(0));

        MvcResult secondFullResult = mockMvc.perform(post("/api/matches/" + matchId + "/replay")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mode\":\"DETERMINISTIC\"}"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode secondRun = objectMapper.readTree(secondFullResult.getResponse().getContentAsString());
        assertThat(secondRun.get("score").get("innings1").get("totalRuns").asInt())
                .isEqualTo(firstRun.get("score").get("innings1").get("totalRuns").asInt());
        assertThat(secondRun.get("score").get("innings2").get("totalRuns").asInt())
                .isEqualTo(firstRun.get("score").get("innings2").get("totalRuns").asInt());
        assertThat(secondRun.get("score").get("resultSummary").asText())
                .isEqualTo(firstRun.get("score").get("resultSummary").asText());

        // Verify replay status endpoint matches
        mockMvc.perform(get("/api/matches/" + matchId + "/replay/status")
                        .header("Authorization", JwtTestHelper.defaultBearerToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.progressPercent").value(100.0));
    }

    private record ImportBody(String sourceName, String cricsheetJson) {
    }
}
