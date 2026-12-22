package com.crickbro.intelligence;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.intelligence.IntelligenceModels.BowlerQuotaState;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import com.crickbro.intelligence.IntelligenceModels.ModelSource;
import com.crickbro.intelligence.IntelligenceModels.TacticalIntelligenceReport;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BowlingAllocationModelTest {

    private static MatchSituation sampleT20Situation() {
        return new MatchSituation(
                "m-bowl-1",
                "TeamA vs TeamB",
                MatchFormat.T20,
                1,
                "TeamA",
                "TeamB",
                120,
                3,
                90,
                20,
                null,
                null,
                8.0,
                null,
                false,
                "SpinB",
                List.of(
                        new BowlerQuotaState("PaceA", 12, "2.0", 4, 12, "2.0", 18, 1, 9.0, 82.0, false),
                        new BowlerQuotaState("SpinB", 18, "3.0", 4, 6, "1.0", 24, 0, 8.0, 74.0, false)
                ),
                List.of(),
                List.of(),
                "TEST_FIXTURE"
        );
    }

    @Test
    void disabledMlPreservesAuthoritativeStage1BowlingAllocation() {
        MlInferenceClient disabledClient = new MlInferenceClient(
                new ObjectMapper(), false, "http://localhost:8000", 500, 500, 3, 30000, Clock.systemUTC()
        );
        MatchIntelligenceService svc = new MatchIntelligenceService(
                null,
                null,
                new BowlingQuotaCalculator(),
                new BowlingAllocationPredictor(),
                new KeyOverAnalyzer(new WinProbabilityService()),
                new WinProbabilityService(),
                disabledClient,
                null
        );

        TacticalIntelligenceReport report = svc.analyzeSituation(sampleT20Situation());
        assertFalse(report.predictedAllocations().isEmpty());
        assertNull(report.bowlingMlSummary());
        assertEquals(ModelSource.HEURISTIC_FALLBACK, report.modelSource());
    }

    @Test
    void pythonMlBowlingAllocationPropagatesCorrelationIdAndHandlesInsufficientDataAndFallback() throws Exception {
        AtomicReference<String> seenCorrelationId = new AtomicReference<>();
        AtomicReference<String> responseBody = new AtomicReference<>("""
                {
                  "status": "OK",
                  "historical_decision_imitation": {
                    "status": "OK",
                    "prediction_type": "HISTORICAL_DECISION_IMITATION",
                    "disclaimer": "pattern only",
                    "top_role": "PACE",
                    "entropy": 0.42,
                    "model_version": "bi-v1"
                  },
                  "tactical_outcomes": {
                    "status": "INSUFFICIENT_DATA",
                    "prediction_type": "OBSERVATIONAL_TACTICAL_OUTCOME",
                    "disclaimer": "observational only",
                    "estimates": [],
                    "reason": "No promoted Tactical Outcome artifact is active."
                  }
                }
                """);

        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/predict/win-probability", exchange -> {
            byte[] bytes = "{\"status\":\"INSUFFICIENT_DATA\",\"reason\":\"no wp\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.createContext("/predict/bowling-allocation", exchange -> {
            seenCorrelationId.set(exchange.getRequestHeaders().getFirst("X-Correlation-Id"));
            byte[] bytes = responseBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        try {
            String baseUrl = "http://localhost:" + server.getAddress().getPort();
            MlInferenceClient enabledClient = new MlInferenceClient(
                    new ObjectMapper(), true, baseUrl, 1000, 1000, 2, 30000, Clock.systemUTC()
            );
            MatchIntelligenceService svc = new MatchIntelligenceService(
                    null, null, new BowlingQuotaCalculator(), new BowlingAllocationPredictor(),
                    new KeyOverAnalyzer(new WinProbabilityService()), new WinProbabilityService(), enabledClient, null
            );

            MDC.put("correlationId", "corr-18-02");
            TacticalIntelligenceReport report = svc.analyzeSituation(sampleT20Situation());
            assertEquals("corr-18-02", seenCorrelationId.get());
            assertFalse(report.predictedAllocations().isEmpty());
            assertNotNull(report.bowlingMlSummary());
            assertEquals(ModelSource.PYTHON_ML, report.bowlingMlSummary().modelSource());
            assertEquals("OK", report.bowlingMlSummary().imitationStatus());
            assertEquals("PACE", report.bowlingMlSummary().imitationTopRole());
            assertEquals("INSUFFICIENT_DATA", report.bowlingMlSummary().outcomeStatus());
            assertFalse(report.bowlingMlSummary().fallbackUsed());

            // When server returns INSUFFICIENT_DATA overall, fallbackUsed=true and Stage 1 allocations remain intact
            responseBody.set("""
                    {
                      "status": "INSUFFICIENT_DATA",
                      "reason": "No promoted models",
                      "historical_decision_imitation": {"status": "INSUFFICIENT_DATA", "disclaimer": "x"},
                      "tactical_outcomes": {"status": "INSUFFICIENT_DATA", "disclaimer": "y", "estimates": []}
                    }
                    """);
            TacticalIntelligenceReport insRep = svc.analyzeSituation(sampleT20Situation());
            assertNotNull(insRep.bowlingMlSummary());
            assertEquals(ModelSource.INSUFFICIENT_DATA, insRep.bowlingMlSummary().modelSource());
            assertTrue(insRep.bowlingMlSummary().fallbackUsed());
            assertFalse(insRep.predictedAllocations().isEmpty());
        } finally {
            MDC.clear();
            server.stop(0);
        }
    }

    @Test
    void handles5xxTimeoutMalformedAndCircuitBreakerOpenWithStage1Fallback() throws Exception {
        AtomicReference<String> seenBody = new AtomicReference<>();
        AtomicReference<Integer> statusCode = new AtomicReference<>(503);
        AtomicReference<String> body = new AtomicReference<>("service error");
        AtomicReference<Long> delayMs = new AtomicReference<>(0L);

        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/predict/bowling-allocation", exchange -> {
            seenBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            long d = delayMs.get();
            if (d > 0) {
                try {
                    Thread.sleep(d);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] bytes = body.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(statusCode.get(), bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();

        try {
            String baseUrl = "http://localhost:" + server.getAddress().getPort();
            MlInferenceClient client = new MlInferenceClient(
                    new ObjectMapper(), true, baseUrl, 300, 150, 2, 30000, Clock.systemUTC()
            );

            // 1. Verify lastCompletedOverBowler ("SpinB") sets bowled_previous_over:true, and HTTP 503 -> SERVICE_UNAVAILABLE
            var res503 = client.predictBowlingAllocation(sampleT20Situation());
            assertEquals(ModelSource.SERVICE_UNAVAILABLE, res503.source());
            assertTrue(seenBody.get().contains("\"name\":\"SpinB\""));
            assertTrue(seenBody.get().contains("\"bowled_previous_over\":true"));

            // 2. Malformed JSON -> SERVICE_UNAVAILABLE and opens circuit (2nd failure)
            statusCode.set(200);
            body.set("{malformed-json");
            var resMalformed = client.predictBowlingAllocation(sampleT20Situation());
            assertEquals(ModelSource.SERVICE_UNAVAILABLE, resMalformed.source());
            assertTrue(client.isCircuitOpen());

            // 3. Open circuit -> short-circuits immediately without hitting server, Stage 1 remains authoritative
            MatchIntelligenceService svc = new MatchIntelligenceService(
                    null, null, new BowlingQuotaCalculator(), new BowlingAllocationPredictor(),
                    new KeyOverAnalyzer(new WinProbabilityService()), new WinProbabilityService(), client, null
            );
            TacticalIntelligenceReport openCircuitReport = svc.analyzeSituation(sampleT20Situation());
            assertEquals(ModelSource.SERVICE_UNAVAILABLE, openCircuitReport.bowlingMlSummary().modelSource());
            assertTrue(openCircuitReport.bowlingMlSummary().fallbackUsed());
            assertFalse(openCircuitReport.predictedAllocations().isEmpty());

            // 4. Timeout test on fresh client -> SERVICE_UNAVAILABLE
            MlInferenceClient timeoutClient = new MlInferenceClient(
                    new ObjectMapper(), true, baseUrl, 300, 80, 3, 30000, Clock.systemUTC()
            );
            statusCode.set(200);
            body.set("{\"status\":\"OK\"}");
            delayMs.set(300L);
            var resTimeout = timeoutClient.predictBowlingAllocation(sampleT20Situation());
            assertEquals(ModelSource.SERVICE_UNAVAILABLE, resTimeout.source());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void degradedRegistryPreventsBowlingMlInferenceAndHealthyRegistryTracksVersions() throws Exception {
        AtomicInteger bowlingPredictCalls = new AtomicInteger(0);
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/predict/win-probability", exchange -> {
            byte[] bytes = "{\"status\":\"INSUFFICIENT_DATA\",\"reason\":\"no wp\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.createContext("/predict/bowling-allocation", exchange -> {
            bowlingPredictCalls.incrementAndGet();
            byte[] bytes = """
                    {
                      "status": "OK",
                      "historical_decision_imitation": {
                        "status": "OK",
                        "prediction_type": "HISTORICAL_DECISION_IMITATION",
                        "disclaimer": "historical tendencies only",
                        "top_role": "SPIN",
                        "entropy": 0.31,
                        "model_version": "bi-t20-v3"
                      },
                      "tactical_outcomes": {
                        "status": "OK",
                        "prediction_type": "OBSERVATIONAL_TACTICAL_OUTCOME",
                        "disclaimer": "observational selection bias applies",
                        "model_version": "bo-t20-v4",
                        "estimates": [
                          {"bowler": "PaceA", "role": "PACE", "expected_runs": 7.5, "wicket_prob": 0.25}
                        ]
                      }
                    }
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.createContext("/registry/rollback", exchange -> {
            byte[] bytes = """
                    {
                      "status": "ROLLBACK_FAILED",
                      "slot": "bowling_outcome:T20:OUTCOME:NEXT_OVER",
                      "registry_generation": 2,
                      "mode": "FAILED",
                      "reason": "Simulated checksum mismatch"
                    }
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(422, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();

        try {
            String baseUrl = "http://localhost:" + server.getAddress().getPort();
            MlInferenceClient client = new MlInferenceClient(
                    new ObjectMapper(), true, baseUrl, 300, 500, 3, 30000, Clock.systemUTC()
            );
            ModelRegistrySyncService syncService = new ModelRegistrySyncService(
                    client, null, List.of(baseUrl), 1000, 20, Clock.systemUTC()
            );
            MatchIntelligenceService svc = new MatchIntelligenceService(
                    null, null, new BowlingQuotaCalculator(), new BowlingAllocationPredictor(),
                    new KeyOverAnalyzer(new WinProbabilityService()), new WinProbabilityService(), client, null
            );
            ReflectionTestUtils.setField(svc, "registrySyncService", syncService);

            // 1. Healthy registry: invokes bowling ML and records both imitation & outcome versions
            TacticalIntelligenceReport healthy = svc.analyzeSituation(sampleT20Situation());
            assertEquals(1, bowlingPredictCalls.get());
            assertNotNull(healthy.bowlingMlSummary());
            assertEquals(ModelSource.PYTHON_ML, healthy.bowlingMlSummary().modelSource());
            assertEquals("bi-t20-v3", syncService.resolveActiveSlotVersionOrNone("bowling_imitation", "T20", null, null));
            assertEquals("bo-t20-v4", syncService.resolveActiveSlotVersionOrNone("bowling_outcome", "T20", null, null));

            // 2. Rollback failure marks registry degraded -> must NOT call Python bowling ML and must return honest Stage 1 fallback
            var rollbackFail = syncService.orchestrateRollback(
                    new ModelRegistrySyncService.RollbackCommand("bowling_outcome", "T20", null, null, "bo-t20-v3")
            );
            assertTrue(rollbackFail.fallbackActive());
            TacticalIntelligenceReport degraded = svc.analyzeSituation(sampleT20Situation());
            assertEquals(1, bowlingPredictCalls.get()); // zero new Python calls!
            assertNotNull(degraded.bowlingMlSummary());
            assertEquals(ModelSource.HEURISTIC_FALLBACK, degraded.bowlingMlSummary().modelSource());
            assertEquals("UNAVAILABLE", degraded.bowlingMlSummary().imitationStatus());
            assertEquals("UNAVAILABLE", degraded.bowlingMlSummary().outcomeStatus());
            assertNull(degraded.bowlingMlSummary().imitationTopRole());
            assertTrue(degraded.bowlingMlSummary().outcomeEstimates().isEmpty());
            assertNull(degraded.bowlingMlSummary().imitationModelVersion());
            assertNull(degraded.bowlingMlSummary().outcomeModelVersion());
            assertTrue(degraded.bowlingMlSummary().fallbackUsed());
            assertFalse(degraded.predictedAllocations().isEmpty());
        } finally {
            server.stop(0);
        }
    }
}
