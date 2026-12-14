package com.crickbro.ai;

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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AiCompanionIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void anonymousAccessIsRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/ai/conversations"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"team India\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void crossUserConversationAndPrivateMatchAccessAreBlockedWith403() throws Exception {
        String userAToken = JwtTestHelper.bearerToken(JwtTestHelper.DEFAULT_USER_ID);
        String userBToken = JwtTestHelper.bearerToken(JwtTestHelper.SECOND_USER_ID);

        // User A creates a conversation
        MvcResult convRes = mockMvc.perform(post("/api/ai/chat")
                        .header("Authorization", userAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"What is a doosra?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.responseMode").value("GROUNDED_ENGINE"))
                .andExpect(jsonPath("$.citations[0].entityType").value("CONCEPT"))
                .andReturn();

        String convId = objectMapper.readTree(convRes.getResponse().getContentAsString())
                .get("conversationId").asText();

        // User B cannot read or post to User A's conversation
        mockMvc.perform(get("/api/ai/conversations/" + convId)
                        .header("Authorization", userBToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/ai/chat")
                        .header("Authorization", userBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conversationId\":\"" + convId + "\",\"prompt\":\"Hello\"}"))
                .andExpect(status().isForbidden());

        // User A creates a PRIVATE local match
        MvcResult matchRes = mockMvc.perform(post("/api/matches")
                        .header("Authorization", userAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "teamA": "SecretXI",
                                  "teamB": "HiddenXI",
                                  "battingFirstTeam": "SecretXI",
                                  "venue": "Local Ground",
                                  "oversPerInnings": 20
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String matchId = objectMapper.readTree(matchRes.getResponse().getContentAsString())
                .get("matchId").asText();

        // User B cannot query User A's private match via AI chat
        mockMvc.perform(post("/api/ai/chat")
                        .header("Authorization", userBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"Win probability?\",\"matchId\":\"" + matchId + "\",\"matchSource\":\"LOCAL\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void unsupportedAndUnknownEntityQuestionsAreHonest() throws Exception {
        String userToken = JwtTestHelper.bearerToken(JwtTestHelper.DEFAULT_USER_ID);

        MvcResult unsupported = mockMvc.perform(post("/api/ai/chat")
                        .header("Authorization", userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"What is the stock price of Apple?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.responseMode").value("UNSUPPORTED_QUESTION"))
                .andReturn();
        JsonNode root = objectMapper.readTree(unsupported.getResponse().getContentAsString());
        assertThat(root.get("citations").size()).isZero();
    }
}
