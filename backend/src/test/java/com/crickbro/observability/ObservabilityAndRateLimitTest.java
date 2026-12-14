package com.crickbro.observability;

import com.crickbro.historical.HistoricalRateLimiter;
import com.crickbro.historical.RateLimitExceededException;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import com.crickbro.intelligence.MlHealthIndicator;
import com.crickbro.intelligence.MlInferenceClient;
import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.support.PostgresIntegrationTestSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.Status;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ObservabilityAndRateLimitTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void correlationIdIsValidatedGeneratedAndReturnedInApiErrorResponse() throws Exception {
        String validId = "obs-trace-123.abc:456";
        mockMvc.perform(get("/api/matches/" + UUID.randomUUID())
                        .header("X-Correlation-Id", validId))
                .andExpect(status().isNotFound())
                .andExpect(header().string("X-Correlation-Id", validId))
                .andExpect(jsonPath("$.correlationId").value(validId));

        // Malformed correlation ID (spaces / newline / >128 chars) must be replaced with a UUID
        String badId = "bad id with spaces\n<script>";
        String echoed = mockMvc.perform(get("/api/matches/" + UUID.randomUUID())
                        .header("X-Correlation-Id", badId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.correlationId").isNotEmpty())
                .andReturn()
                .getResponse()
                .getHeader("X-Correlation-Id");

        assertThat(echoed).isNotNull().isNotEqualTo(badId);
        assertThat(UUID.fromString(echoed)).isNotNull();
    }

    @Test
    void actuatorHealthReportsUpWithDisabledMlMode() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void mlInferenceClientPropagatesCorrelationIdAndMlHealthIndicatorReportsStates() throws Exception {
        AtomicReference<String> capturedHeader = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/health", exchange -> {
            byte[] body = "{\"status\":\"ok\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        server.createContext("/predict/win-probability", exchange -> {
            capturedHeader.set(exchange.getRequestHeaders().getFirst("X-Correlation-Id"));
            byte[] body = "{\"status\":\"INSUFFICIENT_DATA\",\"reason\":\"test\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();

            MlInferenceClient disabledClient = new MlInferenceClient(objectMapper, false, baseUrl, 500, 500, 3, 30000, Clock.systemUTC());
            assertThat(new MlHealthIndicator(disabledClient).health().getStatus()).isEqualTo(Status.UP);
            assertThat(new MlHealthIndicator(disabledClient).health().getDetails())
                    .containsEntry("mlEnabled", false)
                    .containsEntry("mode", "HEURISTIC_ONLY");

            MlInferenceClient enabledClient = new MlInferenceClient(objectMapper, true, baseUrl, 500, 500, 3, 30000, Clock.systemUTC());
            MDC.put("correlationId", "ml-corr-999");
            try {
                enabledClient.predictWinProbability(
                        new MatchSituation(
                                "m-obs", "Obs Match", MatchFormat.T20, 1, "India", "Australia",
                                50, 1, 30, 20, null, null, 10.0, null, false, null,
                                List.of(), List.of(), List.of(), "LIVE"
                        ), 0
                );
            } finally {
                MDC.remove("correlationId");
            }
            assertThat(capturedHeader.get()).isEqualTo("ml-corr-999");
            assertThat(new MlHealthIndicator(enabledClient).health().getStatus()).isEqualTo(Status.UP);
        } finally {
            server.stop(0);
        }

        // Unreachable ML service -> DOWN without leaking URL
        MlInferenceClient unreachable = new MlInferenceClient(objectMapper, true, "http://127.0.0.1:1", 200, 200, 3, 30000, Clock.systemUTC());
        var downHealth = new MlHealthIndicator(unreachable).health();
        assertThat(downHealth.getStatus()).isEqualTo(Status.DOWN);
        assertThat(downHealth.getDetails().toString()).doesNotContain("127.0.0.1");

        // Open circuit -> DOWN with circuitOpen=true
        MlInferenceClient openCircuitClient = new MlInferenceClient(objectMapper, true, "http://127.0.0.1:1", 200, 200, 1, 30000, Clock.systemUTC());
        openCircuitClient.predictWinProbability(
                new MatchSituation(
                        "m-open", "Open Circuit Match", MatchFormat.T20, 1, "India", "Australia",
                        50, 1, 30, 20, null, null, 10.0, null, false, null,
                        List.of(), List.of(), List.of(), "LIVE"
                ), 0
        );
        var openCircuitHealth = new MlHealthIndicator(openCircuitClient).health();
        assertThat(openCircuitHealth.getStatus()).isEqualTo(Status.DOWN);
        assertThat(openCircuitHealth.getDetails())
                .containsEntry("mlEnabled", true)
                .containsEntry("circuitOpen", true);
    }

    @Test
    void aiChatRateLimiterEnforcesQuotaAndBoundedKeys() {
        HistoricalRateLimiter limiter = new HistoricalRateLimiter(20, 120, 2, 60);
        UUID userId = UUID.randomUUID();
        limiter.checkAiChatAllowed(userId, "10.0.0.1");
        limiter.checkAiChatAllowed(userId, "10.0.0.1");

        assertThatThrownBy(() -> limiter.checkAiChatAllowed(userId, "10.0.0.1"))
                .isInstanceOf(RateLimitExceededException.class)
                .hasMessageContaining("AI chat rate limit exceeded");
    }

    @Test
    void aiChatRateLimiterIsThreadSafeUnderConcurrentRequests() throws Exception {
        int quota = 5;
        int totalThreads = 20;
        HistoricalRateLimiter limiter = new HistoricalRateLimiter(20, 120, quota, 60);
        UUID userId = UUID.randomUUID();
        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch startGate = new CountDownLatch(1);
        AtomicInteger allowed = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        List<Future<?>> futures = new java.util.ArrayList<>();

        for (int i = 0; i < totalThreads; i++) {
            futures.add(pool.submit(() -> {
                startGate.await();
                try {
                    limiter.checkAiChatAllowed(userId, "10.0.0.1");
                    allowed.incrementAndGet();
                } catch (RateLimitExceededException ex) {
                    rejected.incrementAndGet();
                }
                return null;
            }));
        }
        startGate.countDown();
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();

        assertThat(allowed.get()).isEqualTo(quota);
        assertThat(rejected.get()).isEqualTo(totalThreads - quota);
    }

    @Test
    void aiChatRateLimiterDoesNotEvictActiveUserOnIdentityChurnAndBoundsOverflow() {
        int quota = 2;
        HistoricalRateLimiter limiter = new HistoricalRateLimiter(20, 120, quota, 60);
        UUID targetUser = UUID.randomUUID();

        // Exhaust target user's quota
        limiter.checkAiChatAllowed(targetUser, "10.0.0.1");
        limiter.checkAiChatAllowed(targetUser, "10.0.0.1");

        // Churn > 4096 distinct identities to fill primary store and spill into shared overflow
        for (int i = 0; i < 4100; i++) {
            try {
                limiter.checkAiChatAllowed(null, "192.0.2." + i);
            } catch (RateLimitExceededException ignored) {
                // Expected once shared overflow bucket reaches quota
            }
        }

        // Target user's bucket must NOT have been evicted
        assertThatThrownBy(() -> limiter.checkAiChatAllowed(targetUser, "10.0.0.1"))
                .isInstanceOf(RateLimitExceededException.class)
                .hasMessageContaining("AI chat rate limit exceeded");

        // Additional new overflow identities share the bounded overflow bucket and are deterministically rate-limited
        assertThatThrownBy(() -> limiter.checkAiChatAllowed(null, "198.51.100.99"))
                .isInstanceOf(RateLimitExceededException.class)
                .hasMessageContaining("AI chat rate limit exceeded");
    }
}
