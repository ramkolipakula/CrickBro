package com.crickbro;

import com.crickbro.security.SecurityConfig;
import com.crickbro.support.JwtTestHelper;
import com.crickbro.support.PostgresIntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SecurityAndAuthorizationIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void jwksDecoderSupportsEs256Rs256KeyRotationAndRejectsInvalidClaimsAndHs256InSupabaseProfile() throws Exception {
        ECKey ecKey1 = new ECKeyGenerator(Curve.P_256).keyID("ec-1").generate();
        ECKey ecKeyRotated = new ECKeyGenerator(Curve.P_256).keyID("ec-2").generate();
        RSAKey rsaKey1 = new RSAKeyGenerator(2048).keyID("rsa-1").generate();

        AtomicReference<String> jwksBody = new AtomicReference<>(
                new JWKSet(List.of(ecKey1.toPublicJWK(), rsaKey1.toPublicJWK())).toString()
        );

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/auth/v1/.well-known/jwks.json", exchange -> {
            byte[] bytes = jwksBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            String issuer = "http://127.0.0.1:" + port + "/auth/v1";
            String jwksUri = issuer + "/.well-known/jwks.json";

            SecurityConfig cfg = new SecurityConfig();
            MockEnvironment supabaseEnv = new MockEnvironment().withProperty("dummy", "1");
            supabaseEnv.setActiveProfiles("supabase");
            JwtDecoder decoder = cfg.jwtDecoder(
                    jwksUri, issuer, "", "authenticated", false, supabaseEnv, new RestTemplateBuilder()
            );

            UUID uid = JwtTestHelper.DEFAULT_USER_ID;
            String es256Token = JwtTestHelper.signEs256(ecKey1, "ec-1", uid, issuer, List.of("authenticated"), Instant.now().plusSeconds(300));
            Jwt decodedEs = decoder.decode(es256Token);
            assertThat(decodedEs.getSubject()).isEqualTo(uid.toString());

            String rs256Token = JwtTestHelper.signRs256(rsaKey1, "rsa-1", uid, issuer, List.of("authenticated"), Instant.now().plusSeconds(300));
            Jwt decodedRs = decoder.decode(rs256Token);
            assertThat(decodedRs.getSubject()).isEqualTo(uid.toString());

            // Key rotation: publish ec-2 and verify unknown-kid triggers JWKS refresh cleanly
            jwksBody.set(new JWKSet(List.of(ecKey1.toPublicJWK(), ecKeyRotated.toPublicJWK(), rsaKey1.toPublicJWK())).toString());
            String rotatedToken = JwtTestHelper.signEs256(ecKeyRotated, "ec-2", uid, issuer, List.of("authenticated"), Instant.now().plusSeconds(300));
            assertThat(decoder.decode(rotatedToken).getSubject()).isEqualTo(uid.toString());

            // Wrong issuer, wrong audience, expired, non-UUID sub, HS256 downgrade -> all rejected
            String wrongIss = JwtTestHelper.signEs256(ecKey1, "ec-1", uid, "https://evil.example/auth/v1", List.of("authenticated"), Instant.now().plusSeconds(300));
            String wrongAud = JwtTestHelper.signEs256(ecKey1, "ec-1", uid, issuer, List.of("anon"), Instant.now().plusSeconds(300));
            String expired = JwtTestHelper.signEs256(ecKey1, "ec-1", uid, issuer, List.of("authenticated"), Instant.now().minusSeconds(120));
            String hs256Token = JwtTestHelper.signHs256(uid, issuer, List.of("authenticated"), Instant.now().plusSeconds(300));

            for (String bad : List.of(wrongIss, wrongAud, expired, hs256Token)) {
                assertThatThrownBy(() -> decoder.decode(bad)).isInstanceOf(JwtException.class);
            }

            // Supabase profile rejects missing JWKS / HS256-only startup cleanly
            assertThatThrownBy(() -> cfg.jwtDecoder("", issuer, JwtTestHelper.TEST_HS256_SECRET, "authenticated", true, supabaseEnv, new RestTemplateBuilder()))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void enforcesPublicReadAuthenticatedMutationsPrivateMatchIsolationAndClientIdAntiSpoofing() throws Exception {
        String userAToken = JwtTestHelper.bearerToken(JwtTestHelper.DEFAULT_USER_ID);
        String userBToken = JwtTestHelper.bearerToken(JwtTestHelper.SECOND_USER_ID);

        // 1. Public read endpoints succeed anonymously
        mockMvc.perform(get("/api/live-matches/dashboard")).andExpect(status().isOk());
        mockMvc.perform(get("/api/historical/matchups").param("batter", "V Kohli").param("bowler", "JJ Bumrah")).andExpect(status().isOk());
        mockMvc.perform(get("/api/reels")).andExpect(status().isOk());

        // 2. Mutations & user-owned endpoints reject anonymous callers & invalid JWTs with 401 JSON ApiErrorResponse
        mockMvc.perform(post("/api/matches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"teamA\":\"India\",\"teamB\":\"Australia\",\"battingFirstTeam\":\"India\",\"oversPerInnings\":20}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get("/api/preferences"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        String badSubToken = "Bearer " + JwtTestHelper.signHs256Subject("not-a-uuid", JwtTestHelper.TEST_ISSUER, List.of("authenticated"), Instant.now().plusSeconds(300));
        mockMvc.perform(get("/api/preferences").header("Authorization", badSubToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // 3. User A creates a match -> defaults to PRIVATE, hidden from User B across all direct & indirect routes
        MvcResult createRes = mockMvc.perform(post("/api/matches")
                        .header("Authorization", userAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"teamA\":\"Secret Alpha\",\"teamB\":\"Secret Beta\",\"battingFirstTeam\":\"Secret Alpha\",\"oversPerInnings\":20}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.visibility").value("PRIVATE"))
                .andReturn();
        String privateMatchId = objectMapper.readTree(createRes.getResponse().getContentAsString()).get("matchId").asText();

        for (String privateRoute : List.of(
                "/api/matches/" + privateMatchId,
                "/api/matches/" + privateMatchId + "/score",
                "/api/matches/" + privateMatchId + "/events",
                "/api/matches/" + privateMatchId + "/intelligence",
                "/api/matches/" + privateMatchId + "/ball-insights",
                "/api/matches/" + privateMatchId + "/similar-matches",
                "/api/matches/" + privateMatchId + "/tactical-precedents"
        )) {
            mockMvc.perform(get(privateRoute).header("Authorization", userBToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403));
        }

        // User B listing / searching matches does not see User A's PRIVATE match
        MvcResult listB = mockMvc.perform(get("/api/matches").header("Authorization", userBToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(listB.getResponse().getContentAsString()).doesNotContain(privateMatchId);

        MvcResult searchB = mockMvc.perform(get("/api/discovery/search").param("q", "Secret Alpha").header("Authorization", userBToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(searchB.getResponse().getContentAsString()).doesNotContain(privateMatchId);

        // User B cannot ground AI chat on User A's PRIVATE match
        mockMvc.perform(post("/api/ai/chat")
                        .header("Authorization", userBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"Summarize match\",\"matchId\":\"" + privateMatchId + "\",\"matchSource\":\"LOCAL\"}"))
                .andExpect(status().isForbidden());

        // User A explicitly publishes match -> becomes PUBLIC -> User B can read, still cannot mutate
        mockMvc.perform(post("/api/matches/" + privateMatchId + "/publish").header("Authorization", userAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visibility").value("PUBLIC"));

        mockMvc.perform(get("/api/matches/" + privateMatchId)).andExpect(status().isOk());
        mockMvc.perform(post("/api/matches/" + privateMatchId + "/events")
                        .header("Authorization", userBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"batter\":\"A\",\"nonStriker\":\"B\",\"bowler\":\"C\",\"batterRuns\":1}"))
                .andExpect(status().isForbidden());

        // 4. AI conversations & preferences isolate User A vs User B and ignore forged clientId
        MvcResult convRes = mockMvc.perform(post("/api/ai/conversations")
                        .header("Authorization", userAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"User A Private Brief\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String convId = objectMapper.readTree(convRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(get("/api/ai/conversations/" + convId).header("Authorization", userBToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/preferences")
                        .header("Authorization", userAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientId\":\"forged-user-b-id\",\"displayName\":\"Real User A\",\"favoriteTeams\":[\"India\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Real User A"));

        mockMvc.perform(get("/api/preferences")
                        .header("Authorization", userBToken)
                        .param("clientId", "user-" + JwtTestHelper.DEFAULT_USER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("user-" + JwtTestHelper.SECOND_USER_ID));
    }
}
