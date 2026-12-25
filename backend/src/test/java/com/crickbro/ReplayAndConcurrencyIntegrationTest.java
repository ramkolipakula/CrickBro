package com.crickbro;

import com.crickbro.support.JwtTestHelper;
import com.crickbro.support.PostgresIntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ReplayAndConcurrencyIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void invalidCricsheetImportFailsFastWithoutPersistingPartialMatch() throws Exception {
        int beforeCount = objectMapper.readTree(
                mockMvc.perform(get("/api/matches"))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString()
        ).size();

        String badCricsheet = """
                {
                  "info": { "match_type": "T20", "overs": 1, "teams": ["Alpha", "Beta"] },
                  "innings": [{
                    "team": "Alpha",
                    "overs": [{
                      "over": 0,
                      "deliveries": [
                        { "batter": "A1", "non_striker": "A2", "bowler": "B1", "runs": { "batter": 8, "extras": 0, "total": 8 } }
                      ]
                    }]
                  }]
                }
                """;

        String body = objectMapper.writeValueAsString(new ImportBody("bad.json", badCricsheet));
        mockMvc.perform(post("/api/replays/import")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnprocessableEntity());

        int afterCount = objectMapper.readTree(
                mockMvc.perform(get("/api/matches"))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString()
        ).size();
        assertThat(afterCount).isEqualTo(beforeCount);
    }

    @Test
    void sanitizesUploadedFilenameAgainstPathTraversal() throws Exception {
        String minimalValid = """
                {
                  "info": { "match_type": "T20", "overs": 1, "dates": ["2024-04-01"], "teams": ["T1", "T2"] },
                  "innings": [{
                    "team": "T1",
                    "overs": [{
                      "over": 0,
                      "deliveries": [
                        { "batter": "P1", "non_striker": "P2", "bowler": "Q1", "runs": { "batter": 1, "extras": 0, "total": 1 } }
                      ]
                    }]
                  }]
                }
                """;

        MockMultipartFile file = new MockMultipartFile(
                "file", "../../etc/passwd.json", "application/json", minimalValid.getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/replays/import/file")
                        .file(file)
                        .header("Authorization", JwtTestHelper.defaultBearerToken()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sourceName").value("passwd.json"));
    }

    @Test
    void concurrentDuplicateBallSubmissionsApplyEventOnlyOnce() throws Exception {
        String createPayload = """
                {
                  "teamA": "ConcurrentA",
                  "teamB": "ConcurrentB",
                  "battingFirstTeam": "ConcurrentA",
                  "oversPerInnings": 1
                }
                """;
        MvcResult createResult = mockMvc.perform(post("/api/matches")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload))
                .andExpect(status().isCreated())
                .andReturn();
        String matchId = objectMapper.readTree(createResult.getResponse().getContentAsString())
                .get("matchId").asText();

        String ballPayload = """
                {
                  "idempotencyKey": "concurrent-key-1",
                  "batter": "Open1",
                  "nonStriker": "Open2",
                  "bowler": "Bowl1",
                  "batterRuns": 4,
                  "extras": 0,
                  "extraType": "NONE",
                  "wicket": false
                }
                """;

        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            Callable<Boolean> submitTask = () -> {
                MvcResult res = mockMvc.perform(post("/api/matches/" + matchId + "/events")
                                .header("Authorization", JwtTestHelper.defaultBearerToken())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(ballPayload))
                        .andExpect(status().isOk())
                        .andReturn();
                return objectMapper.readTree(res.getResponse().getContentAsString()).get("duplicate").asBoolean();
            };

            List<Future<Boolean>> futures = pool.invokeAll(List.of(submitTask, submitTask, submitTask, submitTask));
            int freshApplications = 0;
            int duplicates = 0;
            for (Future<Boolean> f : futures) {
                if (f.get()) duplicates++;
                else freshApplications++;
            }
            assertThat(freshApplications).isEqualTo(1);
            assertThat(duplicates).isEqualTo(3);
        } finally {
            pool.shutdownNow();
        }

        mockMvc.perform(get("/api/matches/" + matchId + "/score")
                        .header("Authorization", JwtTestHelper.defaultBearerToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runs").value(4))
                .andExpect(jsonPath("$.legalBalls").value(1));

        JsonNode events = objectMapper.readTree(
                mockMvc.perform(get("/api/matches/" + matchId + "/events")
                                .header("Authorization", JwtTestHelper.defaultBearerToken()))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString()
        );
        assertThat(events.size()).isEqualTo(1);
    }

    private record ImportBody(String sourceName, String cricsheetJson) {
    }
}
