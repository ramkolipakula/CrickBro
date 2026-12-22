package com.crickbro.intelligence;

import com.crickbro.discovery.DiscoveryService;
import com.crickbro.discovery.DiscoveryService.PlayerFormatStatsDto;
import com.crickbro.discovery.DiscoveryService.PlayerProfileDto;
import com.crickbro.intelligence.PlayerForecastService.PlayerForecastReport;
import com.crickbro.intelligence.PlayerForecastService.PlayerForecastSnapshot;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

class PlayerForecastServiceTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void enforcesIndependentBattingAndBowlingThresholdsAndRejectsAmbiguousPlayers() {
        MlInferenceClient disabled = new MlInferenceClient(
                new ObjectMapper(), false, "http://localhost:8000", 300, 300, 3, 30000, Clock.systemUTC()
        );
        DiscoveryService discovery = Mockito.mock(DiscoveryService.class);
        PlayerForecastService svc = new PlayerForecastService(discovery, disabled);

        // Batting: 9 innings (< 10) -> INSUFFICIENT_DATA
        PlayerForecastReport batTooFewInn = svc.forecastFromSnapshot(
                new PlayerForecastSnapshot("p1", "T20", "BATTING", "NEXT_1_MATCH", 9, 120, 30.0, 35.0, 30.0, 20.0, 140.0)
        );
        assertThat(batTooFewInn.status()).isEqualTo("INSUFFICIENT_DATA");
        assertThat(batTooFewInn.source()).isEqualTo("INSUFFICIENT_DATA");
        assertThat(batTooFewInn.pointEstimate()).isNull();

        // Batting: 12 innings, 59 balls (< 60) -> INSUFFICIENT_DATA
        PlayerForecastReport batTooFewBalls = svc.forecastFromSnapshot(
                new PlayerForecastSnapshot("p1", "T20", "BATTING", "NEXT_1_MATCH", 12, 59, 12.0, 12.0, 12.0, 4.9, 120.0)
        );
        assertThat(batTooFewBalls.status()).isEqualTo("INSUFFICIENT_DATA");
        assertThat(batTooFewBalls.source()).isEqualTo("INSUFFICIENT_DATA");

        // Bowling: 10 innings, 59 legal balls -> INSUFFICIENT_DATA
        PlayerForecastReport bowlTooFewBalls = svc.forecastFromSnapshot(
                new PlayerForecastSnapshot("p1", "ODI", "BOWLING", "ROLLING_5_MATCH", 10, 59, 1.5, 1.5, 1.5, 5.9, 6.0)
        );
        assertThat(bowlTooFewBalls.status()).isEqualTo("INSUFFICIENT_DATA");
        assertThat(bowlTooFewBalls.source()).isEqualTo("INSUFFICIENT_DATA");

        // Unsupported format -> INSUFFICIENT_DATA
        PlayerForecastReport badFormat = svc.forecastFromSnapshot(
                new PlayerForecastSnapshot("p1", "T10", "BATTING", "NEXT_1_MATCH", 20, 200, 25.0, 25.0, 25.0, 15.0, 130.0)
        );
        assertThat(badFormat.status()).isEqualTo("INSUFFICIENT_DATA");

        // Cross-task isolation via DiscoveryService: eligible for BATTING (15 inn / 200 balls) but 0 bowling -> BOWLING is INSUFFICIENT_DATA
        PlayerProfileDto batOnlyProfile = new PlayerProfileDto(
                "Batter One", "Batter", true, 15, 450, 300, 32.14, 150.0, 40, 15, 82, 0, 0.0,
                List.of(), "CRICSHEET_ARCHIVE", UUID.randomUUID(), "Batter One", "abc", "READY", "ok", List.of(),
                15, 1, 3, 0, 0, 0, 0, null, null, null, 15,
                List.of(new PlayerFormatStatsDto(
                        "T20", 15, 15, 450, 300, 1, 32.14, 150.0, 40, 15, 82, 3, 0,
                        0, 0, 0, 0, 0.0, null, null, null, 0, 0
                )),
                List.of(), "Cricsheet"
        );
        when(discovery.getPlayerProfile("Batter One", "T20", null)).thenReturn(batOnlyProfile);

        PlayerForecastReport batOk = svc.forecastForPlayer("Batter One", "T20", "BATTING", "NEXT_1_MATCH");
        assertThat(batOk.status()).isEqualTo("OK");
        assertThat(batOk.source()).isEqualTo("STAGE1_DETERMINISTIC_FALLBACK");
        assertThat(batOk.pointEstimate()).isEqualTo(30.0); // 450 / 15

        PlayerForecastReport bowlBlocked = svc.forecastForPlayer("Batter One", "T20", "BOWLING", "NEXT_1_MATCH");
        assertThat(bowlBlocked.status()).isEqualTo("INSUFFICIENT_DATA");
        assertThat(bowlBlocked.source()).isEqualTo("INSUFFICIENT_DATA");
    }

    @Test
    void disabledMlNeverCallsPythonAndReturnsStage1DeterministicFallback() throws Exception {
        AtomicInteger calls = new AtomicInteger(0);
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/predict/player-forecast", exchange -> {
            calls.incrementAndGet();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();

        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        MlInferenceClient disabledClient = new MlInferenceClient(
                new ObjectMapper(), false, baseUrl, 300, 300, 3, 30000, Clock.systemUTC()
        );
        PlayerForecastService svc = new PlayerForecastService(null, disabledClient);

        PlayerForecastReport report = svc.forecastFromSnapshot(
                new PlayerForecastSnapshot("p1", "T20", "BATTING", "NEXT_1_MATCH", 15, 220, 31.25, 45.0, 38.0, 18.0, 142.0)
        );
        assertThat(calls.get()).isZero();
        assertThat(report.status()).isEqualTo("OK");
        assertThat(report.source()).isEqualTo("STAGE1_DETERMINISTIC_FALLBACK");
        assertThat(report.pointEstimate()).isEqualTo(31.25);
        assertThat(report.intervalLow()).isNull();
        assertThat(report.intervalHigh()).isNull();
        assertThat(report.modelVersion()).isNull();
        assertThat(report.fallbackUsed()).isTrue();
    }

    @Test
    void enabledMlHandlesPromotedModelInsufficientDataAndTimeoutFallback() throws Exception {
        AtomicReference<String> payload = new AtomicReference<>("""
                {
                  "status": "OK",
                  "source": "ML_MODEL",
                  "player_id": "p1",
                  "format": "T20",
                  "task": "BATTING",
                  "horizon": "NEXT_1_MATCH",
                  "innings_count": 15,
                  "balls_count": 220,
                  "point_estimate": 36.4,
                  "interval_low": 18.2,
                  "interval_high": 54.6,
                  "model_version": "pf-t20-bat-v1"
                }
                """);
        AtomicReference<Integer> statusCode = new AtomicReference<>(200);
        AtomicReference<Long> delayMs = new AtomicReference<>(0L);

        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/predict/player-forecast", exchange -> {
            long d = delayMs.get();
            if (d > 0) {
                try {
                    Thread.sleep(d);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] bytes = payload.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(statusCode.get(), bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();

        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        MlInferenceClient client = new MlInferenceClient(
                new ObjectMapper(), true, baseUrl, 300, 120, 3, 30000, Clock.systemUTC()
        );
        PlayerForecastService svc = new PlayerForecastService(null, client);
        PlayerForecastSnapshot snap = new PlayerForecastSnapshot(
                "p1", "T20", "BATTING", "NEXT_1_MATCH", 15, 220, 31.25, 45.0, 38.0, 18.0, 142.0
        );

        // 1. Valid promoted ML response
        PlayerForecastReport mlReport = svc.forecastFromSnapshot(snap);
        assertThat(mlReport.status()).isEqualTo("OK");
        assertThat(mlReport.source()).isEqualTo("ML_MODEL");
        assertThat(mlReport.pointEstimate()).isEqualTo(36.4);
        assertThat(mlReport.intervalLow()).isEqualTo(18.2);
        assertThat(mlReport.intervalHigh()).isEqualTo(54.6);
        assertThat(mlReport.modelVersion()).isEqualTo("pf-t20-bat-v1");
        assertThat(mlReport.fallbackUsed()).isFalse();

        // 2. Unpromoted / NO_PROMOTED_MODEL -> INSUFFICIENT_DATA (fail closed)
        payload.set("""
                {
                  "status": "INSUFFICIENT_DATA",
                  "source": "NO_PROMOTED_MODEL",
                  "player_id": "p1",
                  "format": "T20",
                  "task": "BATTING",
                  "horizon": "NEXT_1_MATCH",
                  "innings_count": 15,
                  "balls_count": 220,
                  "reason": "No explicitly approved/promoted player forecast artifact is active."
                }
                """);
        PlayerForecastReport noModel = svc.forecastFromSnapshot(snap);
        assertThat(noModel.status()).isEqualTo("INSUFFICIENT_DATA");
        assertThat(noModel.source()).isEqualTo("INSUFFICIENT_DATA");
        assertThat(noModel.pointEstimate()).isNull();

        // 3. Timeout -> STAGE1_DETERMINISTIC_FALLBACK
        delayMs.set(300L);
        PlayerForecastReport timeoutFallback = svc.forecastFromSnapshot(snap);
        assertThat(timeoutFallback.status()).isEqualTo("OK");
        assertThat(timeoutFallback.source()).isEqualTo("STAGE1_DETERMINISTIC_FALLBACK");
        assertThat(timeoutFallback.pointEstimate()).isEqualTo(31.25);
        assertThat(timeoutFallback.fallbackUsed()).isTrue();
    }
}
