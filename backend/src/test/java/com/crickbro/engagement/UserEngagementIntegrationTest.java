package com.crickbro.engagement;

import com.crickbro.support.JwtTestHelper;
import com.crickbro.support.PostgresIntegrationTestSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class UserEngagementIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void anonymousRequestsAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/users/saved-matches")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/users/saved-matches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"matchId\":\"m1\",\"matchSource\":\"LIVE\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/users/saved-players")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/discovery/notifications")).andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/discovery/notifications/read-all")).andExpect(status().isUnauthorized());
    }

    @Test
    void savedMatchesAndPlayersEnforceOwnershipIdempotencyAndValidation() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        String tokenA = JwtTestHelper.bearerToken(userA);
        String tokenB = JwtTestHelper.bearerToken(userB);

        // User A creates a PRIVATE local match
        MvcResult matchRes = mockMvc.perform(post("/api/matches")
                        .header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "teamA": "Alpha",
                                  "teamB": "Beta",
                                  "battingFirstTeam": "Alpha",
                                  "venue": "Local",
                                  "oversPerInnings": 20
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String privateMatchId = objectMapper.readTree(matchRes.getResponse().getContentAsString())
                .get("matchId").asText();

        // User B cannot save User A's private match (403)
        mockMvc.perform(post("/api/users/saved-matches")
                        .header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"matchId\":\"" + privateMatchId + "\",\"matchSource\":\"LOCAL\"}"))
                .andExpect(status().isForbidden());

        // Invalid local match UUID returns 400
        mockMvc.perform(post("/api/users/saved-matches")
                        .header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"matchId\":\"not-a-uuid\",\"matchSource\":\"LOCAL\"}"))
                .andExpect(status().isBadRequest());

        // User A saves own match twice (idempotent)
        mockMvc.perform(post("/api/users/saved-matches")
                        .header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"matchId\":\"" + privateMatchId + "\",\"matchSource\":\"LOCAL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Alpha vs Beta"));

        mockMvc.perform(post("/api/users/saved-matches")
                        .header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"matchId\":\"" + privateMatchId + "\",\"matchSource\":\"LOCAL\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/users/saved-matches").header("Authorization", tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        // User B cannot see or delete User A's saved match
        mockMvc.perform(get("/api/users/saved-matches").header("Authorization", tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(delete("/api/users/saved-matches/" + privateMatchId).header("Authorization", tokenB))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/users/saved-matches").header("Authorization", tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        // User A saves and unsaves a player (idempotent)
        mockMvc.perform(post("/api/users/saved-players")
                        .header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"Virat Kohli\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.playerName").value("Virat Kohli"));

        mockMvc.perform(post("/api/users/saved-players")
                        .header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"virat kohli\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/users/saved-players").header("Authorization", tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mockMvc.perform(delete("/api/users/saved-players/Virat Kohli").header("Authorization", tokenA))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/users/saved-players").header("Authorization", tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void notificationsAreOwnerIsolatedAndMarkAllReadPersists() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        String tokenA = JwtTestHelper.bearerToken(userA);
        String tokenB = JwtTestHelper.bearerToken(userB);

        // Sync user profiles via authenticated calls
        mockMvc.perform(get("/api/discovery/notifications").header("Authorization", tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/discovery/notifications").header("Authorization", tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        jdbcTemplate.update(
                "INSERT INTO user_notifications (id, owner_user_id, title, body, category, is_read) VALUES (?, ?, ?, ?, ?, false)",
                UUID.randomUUID(), userA, "Alert A", "Body A", "MATCH");
        jdbcTemplate.update(
                "INSERT INTO user_notifications (id, owner_user_id, title, body, category, is_read) VALUES (?, ?, ?, ?, ?, false)",
                UUID.randomUUID(), userB, "Alert B", "Body B", "MATCH");

        mockMvc.perform(get("/api/discovery/notifications").header("Authorization", tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("Alert A"))
                .andExpect(jsonPath("$[0].read").value(false));

        mockMvc.perform(patch("/api/discovery/notifications/read-all").header("Authorization", tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").value(1));

        mockMvc.perform(get("/api/discovery/notifications").header("Authorization", tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].read").value(true));

        // User B's notification remains unread
        MvcResult resB = mockMvc.perform(get("/api/discovery/notifications").header("Authorization", tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andReturn();
        assertThat(objectMapper.readTree(resB.getResponse().getContentAsString()).get(0).get("read").asBoolean()).isFalse();
    }
}
