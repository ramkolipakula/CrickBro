package com.crickbro.intelligence;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import com.crickbro.intelligence.IntelligenceModels.ModelSource;
import com.crickbro.intelligence.IntelligenceModels.TacticalIntelligenceReport;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class MlInferenceClientTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    private MatchSituation sampleT20Chase(Integer target) {
        return new MatchSituation(
                "live-t20-1",
                "India vs Australia",
                MatchFormat.T20,
                2,
                "India",
                "Australia",
                85,
                2,
                60,
                20,
                target,
                target != null ? Math.max(0, target - 85) : null,
                8.5,
                7.5,
                false,
                "M Starc",
                List.of(),
                List.of(),
                List.of(),
                "LOCAL"
        );
    }

    private MatchIntelligenceService buildService(MlInferenceClient client) {
        return new MatchIntelligenceService(
                null,
                null,
                null,
                new BowlingAllocationPredictor(),
                new KeyOverAnalyzer(new WinProbabilityService()),
                new WinProbabilityService(),
                client,
                null
        );
    }

    @Test
    void returnsPythonMlMetadataWhenFastApiReturnsOk() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/predict/win-probability", exchange -> {
            byte[] body = """
                    {"status":"OK","batting_win_prob":0.642,"bowling_win_prob":0.358,"model_version":"wp-20261210","calibration_ece":0.031}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        server.start();

        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        MlInferenceClient client = new MlInferenceClient(new ObjectMapper(), true, baseUrl, 500, 1000, 3, 30000, Clock.systemUTC());
        TacticalIntelligenceReport report = buildService(client).analyzeSituation(sampleT20Chase(160));

        assertThat(report.modelSource()).isEqualTo(ModelSource.PYTHON_ML);
        assertThat(report.modelVersion()).isEqualTo("wp-20261210");
        assertThat(report.fallbackUsed()).isFalse();
        assertThat(report.winProbability().battingWinProbability()).isEqualTo(64.2);
        assertThat(report.winProbability().calibrationEce()).isEqualTo(0.031);
    }

    @Test
    void neverConvertsInsufficientDataIntoHeuristicFallback() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/predict/win-probability", exchange -> {
            byte[] body = """
                    {"status":"INSUFFICIENT_DATA","reason":"No promoted Win Probability ML artifact is active.","model_version":null}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        server.start();

        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        MlInferenceClient client = new MlInferenceClient(new ObjectMapper(), true, baseUrl, 500, 1000, 3, 30000, Clock.systemUTC());
        TacticalIntelligenceReport report = buildService(client).analyzeSituation(sampleT20Chase(160));

        assertThat(report.modelSource()).isEqualTo(ModelSource.INSUFFICIENT_DATA);
        assertThat(report.fallbackUsed()).isFalse();
        assertThat(report.winProbability().battingWinProbability()).isEqualTo(0.0);
        assertThat(report.winProbability().dataLimitations()).contains("No promoted Win Probability ML artifact");
    }

    @Test
    void usesHeuristicFallbackOnTimeoutOnlyWhenHeuristicDataIsValid() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/predict/win-probability", exchange -> {
            try {
                Thread.sleep(400);
            } catch (InterruptedException ignored) {
            }
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });
        server.start();

        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        MlInferenceClient client = new MlInferenceClient(new ObjectMapper(), true, baseUrl, 100, 100, 3, 30000, Clock.systemUTC());
        MatchIntelligenceService service = buildService(client);

        // Valid chase data -> HEURISTIC_FALLBACK
        TacticalIntelligenceReport validFallback = service.analyzeSituation(sampleT20Chase(160));
        assertThat(validFallback.modelSource()).isEqualTo(ModelSource.HEURISTIC_FALLBACK);
        assertThat(validFallback.fallbackUsed()).isTrue();
        assertThat(validFallback.winProbability().battingWinProbability()).isGreaterThan(0.0);

        // Missing 2nd-innings target -> SERVICE_UNAVAILABLE (no fabricated fallback)
        TacticalIntelligenceReport noTarget = service.analyzeSituation(sampleT20Chase(null));
        assertThat(noTarget.modelSource()).isEqualTo(ModelSource.SERVICE_UNAVAILABLE);
        assertThat(noTarget.fallbackUsed()).isFalse();
    }

    @Test
    void circuitBreakerOpensAfterThresholdFailuresAndShortCircuits() throws IOException {
        AtomicInteger calls = new AtomicInteger(0);
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/predict/win-probability", exchange -> {
            calls.incrementAndGet();
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
        });
        server.start();

        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        MlInferenceClient client = new MlInferenceClient(new ObjectMapper(), true, baseUrl, 500, 500, 2, 30000, Clock.systemUTC());

        client.predictWinProbability(sampleT20Chase(160), 0);
        client.predictWinProbability(sampleT20Chase(160), 0);
        assertThat(client.isCircuitOpen()).isTrue();

        // 3rd call must short-circuit without hitting HTTP server
        var third = client.predictWinProbability(sampleT20Chase(160), 0);
        assertThat(third.source()).isEqualTo(ModelSource.SERVICE_UNAVAILABLE);
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void rejectsInvalidProbabilitiesAndMissingVersionAsServiceUnavailable() throws IOException {
        AtomicInteger idx = new AtomicInteger(0);
        List<String> badPayloads = List.of(
                "{\"status\":\"OK\",\"batting_win_prob\":1.5,\"bowling_win_prob\":-0.5,\"model_version\":\"wp-1\"}",
                "{\"status\":\"OK\",\"batting_win_prob\":0.7,\"bowling_win_prob\":0.7,\"model_version\":\"wp-1\"}",
                "{\"status\":\"OK\",\"batting_win_prob\":\"NaN\",\"bowling_win_prob\":0.5,\"model_version\":\"wp-1\"}",
                "{\"status\":\"OK\",\"batting_win_prob\":0.6,\"bowling_win_prob\":0.4}"
        );
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/predict/win-probability", exchange -> {
            String payload = badPayloads.get(idx.getAndIncrement() % badPayloads.size());
            byte[] body = payload.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        server.start();

        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        MlInferenceClient client = new MlInferenceClient(new ObjectMapper(), true, baseUrl, 500, 500, 10, 30000, Clock.systemUTC());
        for (int i = 0; i < badPayloads.size(); i++) {
            var outcome = client.predictWinProbability(sampleT20Chase(160), 0);
            assertThat(outcome.source()).isEqualTo(ModelSource.SERVICE_UNAVAILABLE);
        }
    }

    @Test
    void circuitBreakerRecoversAfterCooldownWhenProbeSucceeds() throws IOException {
        AtomicInteger mode = new AtomicInteger(0); // 0 = fail, 1 = succeed
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/predict/win-probability", exchange -> {
            if (mode.get() == 0) {
                exchange.sendResponseHeaders(503, -1);
                exchange.close();
            } else {
                byte[] body = "{\"status\":\"OK\",\"batting_win_prob\":0.6,\"bowling_win_prob\":0.4,\"model_version\":\"wp-rec-1\",\"calibration_ece\":0.02}"
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(body);
                }
            }
        });
        server.start();

        long[] nowMs = {1_000_000L};
        Clock mutableClock = new Clock() {
            @Override public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public java.time.Instant instant() { return java.time.Instant.ofEpochMilli(nowMs[0]); }
        };

        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        MlInferenceClient client = new MlInferenceClient(new ObjectMapper(), true, baseUrl, 500, 500, 2, 5000, mutableClock);

        client.predictWinProbability(sampleT20Chase(160), 0);
        client.predictWinProbability(sampleT20Chase(160), 0);
        assertThat(client.isCircuitOpen()).isTrue();

        // Advance past cooldown and recover
        mode.set(1);
        nowMs[0] += 6000L;
        assertThat(client.isCircuitOpen()).isFalse();
        var recovered = client.predictWinProbability(sampleT20Chase(160), 0);
        assertThat(recovered.source()).isEqualTo(ModelSource.PYTHON_ML);
        assertThat(client.isCircuitOpen()).isFalse();
    }
}
