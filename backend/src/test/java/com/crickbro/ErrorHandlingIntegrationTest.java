package com.crickbro;

import com.crickbro.support.JwtTestHelper;
import com.crickbro.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ErrorHandlingIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void returns404ForMissingMatch() throws Exception {
        mockMvc.perform(get("/api/matches/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void returns400ForInvalidCreateMatchPayload() throws Exception {
        mockMvc.perform(post("/api/matches")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"teamA\":\"\",\"teamB\":\"Australia\",\"battingFirstTeam\":\"India\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.validationErrors.teamA").exists());
    }

    @Test
    void returns422ForUnsupportedCricketRule() throws Exception {
        mockMvc.perform(post("/api/matches")
                        .header("Authorization", JwtTestHelper.defaultBearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"teamA\":\"India\",\"teamB\":\"India\",\"battingFirstTeam\":\"India\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));
    }
}
