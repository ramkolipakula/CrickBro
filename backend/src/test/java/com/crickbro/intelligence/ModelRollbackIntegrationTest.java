package com.crickbro.intelligence;

import com.crickbro.intelligence.MlInferenceClient.DriftEvaluationMlRequest;
import com.crickbro.intelligence.MlInferenceClient.DriftFeatureBaselineInput;
import com.crickbro.intelligence.ModelDriftMonitoringService.DriftOperationalStatusDto;
import com.crickbro.intelligence.ModelRegistrySyncService.RollbackCommand;
import com.crickbro.intelligence.ModelRegistrySyncService.RollbackOrchestrationResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class ModelRollbackIntegrationTest {

    private HttpServer instance1;
    private HttpServer instance2;

    @AfterEach
    void tearDown() {
        if (instance1 != null) instance1.stop(0);
        if (instance2 != null) instance2.stop(0);
    }

    private static void sendJson(HttpExchange exchange, int statusCode, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    @Test
    void multiInstanceRollbackConvergesUnder5000msAndEvictsCaches() throws Exception {
        AtomicReference<String> inst1Version = new AtomicReference<>("wp-v2");
        AtomicLong inst1Gen = new AtomicLong(2L);
        AtomicReference<String> inst2Version = new AtomicReference<>("wp-v2");
        AtomicLong inst2Gen = new AtomicLong(2L);
        AtomicReference<String> seenAdminAuth = new AtomicReference<>();
        AtomicInteger driftCalls = new AtomicInteger(0);

        instance1 = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        instance1.createContext("/health", ex -> sendJson(ex, 200, """
                {
                  "status": "ok",
                  "ml_enabled": true,
                  "tournament_sim_enabled": false,
                  "registry_generation": %d,
                  "integrity_status": "OK",
                  "slots": {
                    "win_probability:T20:WIN_PROBABILITY:MATCH": {
                      "version": "%s",
                      "promoted": true,
                      "gates_passed": true,
                      "integrity_status": "OK"
                    }
                  }
                }
                """.formatted(inst1Gen.get(), inst1Version.get())));
        instance1.createContext("/registry/rollback", ex -> {
            seenAdminAuth.set(ex.getRequestHeaders().getFirst("Authorization"));
            inst1Version.set("wp-v1");
            inst1Gen.set(3L);
            sendJson(ex, 200, """
                    {
                      "status": "ROLLED_BACK",
                      "slot": "win_probability:T20:WIN_PROBABILITY:MATCH",
                      "active_version": "wp-v1",
                      "previous_version": "wp-v2",
                      "registry_generation": 3,
                      "mode": "MODEL_ACTIVE"
                    }
                    """);
        });
        instance1.createContext("/monitoring/drift", ex -> {
            driftCalls.incrementAndGet();
            sendJson(ex, 200, """
                    {
                      "slot_key": "win_probability:T20:WIN_PROBABILITY:MATCH",
                      "model_version": "%s",
                      "status": "INVESTIGATION_REQUIRED",
                      "investigation_required": true,
                      "auto_demote": false,
                      "sample_count": 150,
                      "min_sample_count": 100,
                      "max_psi": 0.28,
                      "features": [{"feature": "runs", "psi": 0.28, "status": "INVESTIGATION_REQUIRED"}],
                      "reason": "PSI exceeded 0.20 investigation threshold; no auto-demote."
                    }
                    """.formatted(inst1Version.get()));
        });
        instance1.start();

        // Replica starts slightly behind on wp-v2/gen=2 until /registry/refresh nudges it
        instance2 = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        instance2.createContext("/health", ex -> sendJson(ex, 200, """
                {
                  "status": "ok",
                  "ml_enabled": true,
                  "registry_generation": %d,
                  "integrity_status": "OK",
                  "slots": {
                    "win_probability:T20:WIN_PROBABILITY:MATCH": {
                      "version": "%s",
                      "promoted": true,
                      "gates_passed": true,
                      "integrity_status": "OK"
                    }
                  }
                }
                """.formatted(inst2Gen.get(), inst2Version.get())));
        instance2.createContext("/registry/refresh", ex -> {
            inst2Version.set("wp-v1");
            inst2Gen.set(3L);
            sendJson(ex, 200, """
                    {
                      "status": "OK",
                      "registry_generation": 3,
                      "integrity_status": "OK",
                      "slots": {
                        "win_probability:T20:WIN_PROBABILITY:MATCH": {
                          "version": "wp-v1",
                          "promoted": true,
                          "gates_passed": true,
                          "integrity_status": "OK"
                        }
                      }
                    }
                    """);
        });
        instance2.start();

        String base1 = "http://127.0.0.1:" + instance1.getAddress().getPort();
        String base2 = "http://127.0.0.1:" + instance2.getAddress().getPort();

        MlInferenceClient client = new MlInferenceClient(
                new ObjectMapper(), true, base1, 500, 1000, 3, 30000,
                Clock.systemUTC(), "", "registry-admin-secret"
        );
        ModelRegistrySyncService syncService = new ModelRegistrySyncService(
                client, null, List.of(base1, base2), 4500, 25, Clock.systemUTC()
        );
        ModelDriftMonitoringService driftService = new ModelDriftMonitoringService(client, null, syncService);

        // Initial health sync & drift cache population on wp-v2
        var initialSync = syncService.syncHealth();
        assertThat(initialSync.registryGeneration()).isEqualTo(2L);
        assertThat(syncService.resolveActiveSlotVersionOrNone("win_probability", "T20", null, null)).isEqualTo("wp-v2");
        long epochBefore = syncService.getCacheEpoch();

        var driftOutcome = driftService.evaluateAndRecordDrift(new DriftEvaluationMlRequest(
                "win_probability", "T20", null, null,
                Map.of("runs", new DriftFeatureBaselineInput(List.of(0.0, 50.0, 200.0), List.of(0.5, 0.5))),
                Map.of("runs", List.of(10.0, 20.0)),
                100, 30, null, null, null, null
        ));
        assertThat(driftOutcome.status()).isEqualTo("INVESTIGATION_REQUIRED");
        assertThat(driftOutcome.autoDemote()).isFalse();
        assertThat(driftCalls.get()).isEqualTo(1);

        // Execute multi-instance rollback to wp-v1 and assert < 5000ms convergence + cache eviction
        RollbackOrchestrationResult rollback = syncService.orchestrateRollback(
                new RollbackCommand("win_probability", "T20", null, null, "wp-v1")
        );

        assertThat(seenAdminAuth.get()).isEqualTo("Bearer registry-admin-secret");
        assertThat(rollback.status()).isEqualTo("ROLLED_BACK");
        assertThat(rollback.activeVersion()).isEqualTo("wp-v1");
        assertThat(rollback.previousVersion()).isEqualTo("wp-v2");
        assertThat(rollback.registryGeneration()).isEqualTo(3L);
        assertThat(rollback.instancesConverged()).isEqualTo(2);
        assertThat(rollback.instancesTotal()).isEqualTo(2);
        assertThat(rollback.cacheEvicted()).isTrue();
        assertThat(rollback.fallbackActive()).isFalse();
        assertThat(rollback.elapsedMs()).isLessThan(5000L);

        assertThat(syncService.getCacheEpoch()).isGreaterThan(epochBefore);
        assertThat(syncService.resolveActiveSlotVersionOrNone("win_probability", "T20", null, null)).isEqualTo("wp-v1");

        // Stale v2 drift snapshot was evicted by rollback
        DriftOperationalStatusDto postRollbackDrift = driftService.getDriftStatus("win_probability", "T20", null, null);
        assertThat(postRollbackDrift.status()).isEqualTo("INSUFFICIENT_DATA");
        assertThat(postRollbackDrift.registryGeneration()).isEqualTo(3L);
    }
}
