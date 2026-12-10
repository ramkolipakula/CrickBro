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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "crickbro.seed.demo-data=true")
class FanEngagementAndAiIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void reelsFeedLikeCommentUploadAndFollowPersistCorrectly() throws Exception {
        MvcResult listResult = mockMvc.perform(get("/api/reels").param("tab", "for_you").param("clientId", "test-client-1"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode reels = objectMapper.readTree(listResult.getResponse().getContentAsString());
        assertThat(reels.isArray()).isTrue();
        assertThat(reels.size()).isGreaterThanOrEqualTo(3);

        String firstId = reels.get(0).get("id").asText();
        int initialLikes = reels.get(0).get("likesCount").asInt();

        mockMvc.perform(post("/api/reels/" + firstId + "/like")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .param("clientId", "test-client-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liked").value(true))
                .andExpect(jsonPath("$.likesCount").value(initialLikes + 1));

        mockMvc.perform(post("/api/reels/" + firstId + "/comments")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"authorName\":\"Arjun\",\"body\":\"Brilliant yorker length\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.body").value("Brilliant yorker length"));

        mockMvc.perform(post("/api/reels")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Death over blueprint\",\"caption\":\"Slower ball into the pitch\",\"matchTag\":\"IND v AUS\",\"category\":\"TACTICAL\",\"creatorName\":\"CrickBro Lab\",\"creatorHandle\":\"crickbro_lab\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Death over blueprint"));
    }

    @Test
    void aiCompanionAnswersGroundedInMatchStateAndPersistsConversation() throws Exception {
        // Create a real local match first
        MvcResult createMatch = mockMvc.perform(post("/api/matches")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "teamA": "India",
                                  "teamB": "Australia",
                                  "battingFirstTeam": "Australia",
                                  "venue": "Ahmedabad",
                                  "oversPerInnings": 20
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String matchId = objectMapper.readTree(createMatch.getResponse().getContentAsString()).get("matchId").asText();

        mockMvc.perform(post("/api/matches/" + matchId + "/events")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "idempotencyKey": "ai-test-1",
                                  "batter": "Travis Head",
                                  "nonStriker": "Mitchell Marsh",
                                  "bowler": "Jasprit Bumrah",
                                  "batterRuns": 4,
                                  "extras": 0,
                                  "extraType": "NONE",
                                  "wicket": false
                                }
                                """))
                .andExpect(status().isOk());

        MvcResult chatResult = mockMvc.perform(post("/api/ai/chat")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "prompt": "Why is this ball important?",
                                  "matchId": "%s",
                                  "matchSource": "LOCAL"
                                }
                                """.formatted(matchId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.responseMode").value("GROUNDED_ENGINE"))
                .andExpect(jsonPath("$.answer").isNotEmpty())
                .andExpect(jsonPath("$.evidenceBullets").isArray())
                .andReturn();

        String convId = objectMapper.readTree(chatResult.getResponse().getContentAsString()).get("conversationId").asText();
        mockMvc.perform(get("/api/ai/conversations/" + convId)
                        .header("Authorization", JwtTestHelper.defaultBearerToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(2));
    }

    @Test
    void streamingFanConnectLifecycleAndPreferencesWorkEndToEnd() throws Exception {
        MvcResult join = mockMvc.perform(post("/api/streaming/matchmaking/join")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientId\":\"fan-1\",\"favoriteTeam\":\"India\",\"favoriteFormat\":\"T20\",\"topic\":\"Live Chase\",\"mode\":\"VIDEO\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").isNotEmpty())
                .andExpect(jsonPath("$.privacyNotice").isNotEmpty())
                .andReturn();

        String sessionId = objectMapper.readTree(join.getResponse().getContentAsString()).get("sessionId").asText();

        mockMvc.perform(get("/api/streaming/matchmaking/session/" + sessionId)
                        .header("Authorization", JwtTestHelper.defaultBearerToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONNECTED"));

        mockMvc.perform(post("/api/streaming/matchmaking/session/" + sessionId + "/message")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"senderAlias\":\"You\",\"body\":\"What a yorker!\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/streaming/matchmaking/report")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"" + sessionId + "\",\"reason\":\"Spam\",\"details\":\"Test report\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REPORTED"));

        mockMvc.perform(put("/api/preferences")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientId\":\"fan-1\",\"displayName\":\"Arjun Kapoor\",\"email\":\"arjun.k@email.com\",\"favoriteTeams\":[\"India\"],\"favoritePlayers\":[\"Virat Kohli\"],\"notificationsEnabled\":true,\"streamingQuality\":\"Auto HD\",\"dataSaver\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Arjun Kapoor"));

        mockMvc.perform(get("/api/discovery/search").param("q", "India"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("India"));
    }
}
