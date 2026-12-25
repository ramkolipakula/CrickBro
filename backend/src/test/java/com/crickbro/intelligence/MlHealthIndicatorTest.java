package com.crickbro.intelligence;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class MlHealthIndicatorTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    private static void sendJson(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    @Test
    void reportsHeuristicOnlyWhenDisabledHealthyMultiSlotWhenOkAndDownOnIntegrityFailure() throws Exception {
        AtomicReference<String> healthPayload = new AtomicReference<>("""
                {
                  "status": "ok",
                  "ml_enabled": true,
                  "tournament_sim_enabled": false,
                  "registry_generation": 4,
                  "integrity_status": "OK",
                  "slots": {
                    "win_probability:T20:WIN_PROBABILITY:MATCH": {"version": "wp-v2", "promoted": true, "gates_passed": true, "integrity_status": "OK"},
                    "player_forecast:T20:BATTING:NEXT_1_MATCH": {"version": "pf-v1", "promoted": true, "gates_passed": true, "integrity_status": "OK"}
                  }
                }
                """);

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/health", ex -> sendJson(ex, 200, healthPayload.get()));
        server.start();
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();

        // 1. ml.enabled=false -> UP HEURISTIC_ONLY
        MlInferenceClient disabled = new MlInferenceClient(
                new ObjectMapper(), false, baseUrl, 300, 300, 3, 30000,
                Clock.systemUTC(), "sim-tok-123", "admin-tok-999"
        );
        Health disabledHealth = new MlHealthIndicator(disabled).health();
        assertThat(disabledHealth.getStatus()).isEqualTo(Status.UP);
        assertThat(disabledHealth.getDetails())
                .containsEntry("mlEnabled", false)
                .containsEntry("mode", "HEURISTIC_ONLY");

        // 2. Healthy multi-slot -> UP with integrity/generation/counts and NO URL or token leaks
        MlInferenceClient enabled = new MlInferenceClient(
                new ObjectMapper(), true, baseUrl, 300, 300, 3, 30000,
                Clock.systemUTC(), "sim-tok-123", "admin-tok-999"
        );
        ModelRegistrySyncService sync = new ModelRegistrySyncService(
                enabled, null, List.of(baseUrl), 1000, 20, Clock.systemUTC()
        );
        Health upHealth = new MlHealthIndicator(enabled, sync).health();
        assertThat(upHealth.getStatus()).isEqualTo(Status.UP);
        assertThat(upHealth.getDetails())
                .containsEntry("mlEnabled", true)
                .containsEntry("integrityStatus", "OK")
                .containsEntry("registryGeneration", 4L)
                .containsEntry("activeSlotCount", 2)
                .containsEntry("promotedSlotCount", 2L);
        assertThat(upHealth.getDetails().toString())
                .doesNotContain("127.0.0.1")
                .doesNotContain("admin-tok-999")
                .doesNotContain("sim-tok-123");

        // 3. Integrity FAILED -> DOWN without leaking URL/tokens
        healthPayload.set("""
                {
                  "status": "degraded",
                  "ml_enabled": true,
                  "registry_generation": 4,
                  "integrity_status": "FAILED",
                  "slots": {}
                }
                """);
        Health degradedHealth = new MlHealthIndicator(enabled, sync).health();
        assertThat(degradedHealth.getStatus()).isEqualTo(Status.DOWN);
        assertThat(degradedHealth.getDetails())
                .containsEntry("integrityStatus", "FAILED")
                .containsEntry("registryGeneration", 4L);
        assertThat(degradedHealth.getDetails().toString())
                .doesNotContain("127.0.0.1")
                .doesNotContain("admin-tok-999");
    }

    @Test
    void actuatorHealthSynchronizesGenerationAndNonT20SlotsAndEvictsCachesInSingleRequest() throws Exception {
        AtomicInteger healthHttpCalls = new AtomicInteger(0);
        AtomicInteger cacheInvalidations = new AtomicInteger(0);
        AtomicReference<String> payload = new AtomicReference<>("""
                {
                  "status": "ok",
                  "ml_enabled": true,
                  "registry_generation": 10,
                  "integrity_status": "OK",
                  "slots": {
                    "win_probability:T20:WIN_PROBABILITY:MATCH": {"version": "wp-t20-v1", "promoted": true, "gates_passed": true, "integrity_status": "OK"},
                    "win_probability:ODI:WIN_PROBABILITY:MATCH": {"version": "wp-odi-v1", "promoted": true, "gates_passed": true, "integrity_status": "OK"},
                    "bowling_imitation:ODI:IMITATION:NEXT_OVER": {"version": "bi-odi-v1", "promoted": true, "gates_passed": true, "integrity_status": "OK"},
                    "player_forecast:TEST:BOWLING:ROLLING_5_MATCH": {"version": "pf-test-v1", "promoted": true, "gates_passed": true, "integrity_status": "OK"}
                  }
                }
                """);

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/health", ex -> {
            healthHttpCalls.incrementAndGet();
            sendJson(ex, 200, payload.get());
        });
        server.start();
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();

        // 1. Disabled ML does zero HTTP calls and remains UP HEURISTIC_ONLY
        MlInferenceClient disabled = new MlInferenceClient(
                new ObjectMapper(), false, baseUrl, 300, 300, 3, 30000,
                Clock.systemUTC(), "", ""
        );
        ModelRegistrySyncService disabledSync = new ModelRegistrySyncService(
                disabled, null, List.of(baseUrl), 1000, 20, Clock.systemUTC()
        );
        Health disHealth = new MlHealthIndicator(disabled, disabledSync).health();
        assertThat(disHealth.getStatus()).isEqualTo(Status.UP);
        assertThat(disHealth.getDetails()).containsEntry("mlEnabled", false).containsEntry("mode", "HEURISTIC_ONLY");
        assertThat(healthHttpCalls.get()).isZero();

        // 2. First enabled /actuator/health call syncs generation + all 4 slots in 1 HTTP call
        MlInferenceClient enabled = new MlInferenceClient(
                new ObjectMapper(), true, baseUrl, 300, 300, 3, 30000,
                Clock.systemUTC(), "", ""
        );
        ModelRegistrySyncService sync = new ModelRegistrySyncService(
                enabled, null, List.of(baseUrl), 1000, 20, Clock.systemUTC()
        );
        sync.addInvalidationListener(cacheInvalidations::incrementAndGet);
        MlHealthIndicator indicator = new MlHealthIndicator(enabled, sync);

        Health h1 = indicator.health();
        assertThat(h1.getStatus()).isEqualTo(Status.UP);
        assertThat(healthHttpCalls.get()).isEqualTo(1);
        assertThat(sync.getLastObservedGeneration()).isEqualTo(10L);
        assertThat(sync.resolveActiveSlotVersionOrNone("win_probability", "ODI", null, null)).isEqualTo("wp-odi-v1");
        assertThat(sync.resolveActiveSlotVersionOrNone("bowling_imitation", "ODI", null, null)).isEqualTo("bi-odi-v1");
        assertThat(sync.resolveActiveSlotVersionOrNone("player_forecast", "TEST", "BOWLING", "ROLLING_5_MATCH")).isEqualTo("pf-test-v1");
        assertThat(cacheInvalidations.get()).isEqualTo(1);

        // 3. Generation & ODI/bowling/player_forecast versions change while T20 win_probability stays unchanged!
        payload.set("""
                {
                  "status": "ok",
                  "ml_enabled": true,
                  "registry_generation": 11,
                  "integrity_status": "OK",
                  "slots": {
                    "win_probability:T20:WIN_PROBABILITY:MATCH": {"version": "wp-t20-v1", "promoted": true, "gates_passed": true, "integrity_status": "OK"},
                    "win_probability:ODI:WIN_PROBABILITY:MATCH": {"version": "wp-odi-v2", "promoted": true, "gates_passed": true, "integrity_status": "OK"},
                    "bowling_imitation:ODI:IMITATION:NEXT_OVER": {"version": "bi-odi-v2", "promoted": true, "gates_passed": true, "integrity_status": "OK"},
                    "player_forecast:TEST:BOWLING:ROLLING_5_MATCH": {"version": "pf-test-v2", "promoted": true, "gates_passed": true, "integrity_status": "OK"}
                  }
                }
                """);
        long epochBefore = sync.getCacheEpoch();
        Health h2 = indicator.health();
        assertThat(h2.getStatus()).isEqualTo(Status.UP);
        assertThat(h2.getDetails()).containsEntry("registryGeneration", 11L);
        assertThat(healthHttpCalls.get()).isEqualTo(2); // single HTTP call per health check
        assertThat(sync.getCacheEpoch()).isGreaterThan(epochBefore);
        assertThat(cacheInvalidations.get()).isEqualTo(2);
        assertThat(sync.resolveActiveSlotVersionOrNone("win_probability", "ODI", null, null)).isEqualTo("wp-odi-v2");
        assertThat(sync.resolveActiveSlotVersionOrNone("bowling_imitation", "ODI", null, null)).isEqualTo("bi-odi-v2");
        assertThat(sync.resolveActiveSlotVersionOrNone("player_forecast", "TEST", "BOWLING", "ROLLING_5_MATCH")).isEqualTo("pf-test-v2");
    }
}
