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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class HistoricalScenarioIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void retrievesSimilarHistoricalScenariosAndLocalMatchIntelligence() throws Exception {
        String fixtureJson = new ClassPathResource("fixtures/sample-cricsheet-t20.json")
                .getContentAsString(StandardCharsets.UTF_8);

        String importBody = objectMapper.writeValueAsString(new ImportBody("scenario-seed.json", fixtureJson));
        MvcResult imported = mockMvc.perform(post("/api/replays/import")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(importBody))
                .andExpect(status().isCreated())
                .andReturn();
        String matchId = objectMapper.readTree(imported.getResponse().getContentAsString())
                .get("matchId").asText();

        // Replay deterministically so persisted events represent a full completed historical match
        mockMvc.perform(post("/api/matches/" + matchId + "/replay")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mode\":\"DETERMINISTIC\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        // Also import as canonical archive so historical scenario search finds a completed match
        MockMultipartFile canonicalFile = new MockMultipartFile(
                "files", "scenario-seed.json", "application/json", fixtureJson.getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/historical/import/batch")
                        .file(canonicalFile)
                        .header("Authorization", JwtTestHelper.defaultBearerToken()))
                .andExpect(status().isOk());

        // Search for a closely matching 2nd-innings chase scenario
        String searchPayload = """
                {
                  "format": "T20",
                  "inningsNumber": 2,
                  "oversRemaining": 1.0,
                  "score": 13,
                  "target": 26,
                  "wicketsRemaining": 9,
                  "requiredRunRate": 13.0,
                  "limit": 5
                }
                """;

        MvcResult searchRes = mockMvc.perform(post("/api/historical/scenarios/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(searchPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matches").isArray())
                .andReturn();

        JsonNode matches = objectMapper.readTree(searchRes.getResponse().getContentAsString()).get("matches");
        assertThat(matches.size()).isGreaterThanOrEqualTo(1);
        assertThat(matches.get(0).get("teams").asText()).isEqualTo("India vs South Africa");
        assertThat(matches.get(0).get("similarityScore").asDouble()).isGreaterThan(35.0);
        assertThat(matches.get(0).get("finalResult").asText()).isEqualTo("India won by 2 runs");

        // Verify local match tactical intelligence endpoint works for owner
        mockMvc.perform(get("/api/matches/" + matchId + "/intelligence")
                        .header("Authorization", JwtTestHelper.defaultBearerToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.winProbability.battingWinProbability").exists())
                .andExpect(jsonPath("$.winProbability.trend").isArray());

        // Verify unconfigured live dashboard returns clear config message instead of fake data
        mockMvc.perform(get("/api/live-matches/dashboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(false))
                .andExpect(jsonPath("$.freshnessStatus").value("UNCONFIGURED"))
                .andExpect(jsonPath("$.liveMatches").isEmpty());
    }

    private record ImportBody(String sourceName, String cricsheetJson) {
    }
}
