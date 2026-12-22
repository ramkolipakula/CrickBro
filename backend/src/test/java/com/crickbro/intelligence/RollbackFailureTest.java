package com.crickbro.intelligence;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.discovery.SeriesStandingsCalculator.TeamStandingRow;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import com.crickbro.intelligence.IntelligenceModels.ModelSource;
import com.crickbro.intelligence.ModelRegistrySyncService.RollbackCommand;
import com.crickbro.intelligence.PlayerForecastService.PlayerForecastSnapshot;
import com.crickbro.intelligence.TournamentIntelligenceService.TournamentEvaluationInput;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class RollbackFailureTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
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
    void corruptArtifactFailureActivatesFailClosedStage1FallbackAcrossServices() throws Exception {
        AtomicInteger mlPredictCalls = new AtomicInteger(0);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/registry/rollback", ex -> sendJson(ex, 422, """
                {
                  "status": "ROLLBACK_FAILED",
                  "slot": "win_probability:T20:WIN_PROBABILITY:MATCH",
                  "registry_generation": 4,
                  "mode": "FAILED",
                  "reason": "Artifact checksum verification failed for version v1."
                }
                """));
        server.createContext("/predict/win-probability", ex -> {
            mlPredictCalls.incrementAndGet();
            sendJson(ex, 200, "{\"status\":\"OK\",\"batting_win_prob\":0.99,\"bowling_win_prob\":0.01,\"model_version\":\"stale-v2\"}");
        });
        server.start();

        int port = server.getAddress().getPort();
        String baseUrl = "http://127.0.0.1:" + port;
        MlInferenceClient client = new MlInferenceClient(
                new ObjectMapper(), true, baseUrl, 300, 300, 3, 30000,
                Clock.systemUTC(), "", "admin-secret"
        );
        ModelRegistrySyncService syncService = new ModelRegistrySyncService(
                client, null, List.of(baseUrl), 1000, 20, Clock.systemUTC()
        );

        // Pre-populate stale observed slot version
        syncService.onObservedModelVersion("win_probability:T20:WIN_PROBABILITY:MATCH", "stale-v2");
        long epochBefore = syncService.getCacheEpoch();

        var failResult = syncService.orchestrateRollback(
                new RollbackCommand("win_probability", "T20", null, null, "v1")
        );

        assertThat(failResult.status()).isEqualTo("ROLLBACK_FAILED");
        assertThat(failResult.mode()).isEqualTo("STAGE1_FALLBACK");
        assertThat(failResult.fallbackActive()).isTrue();
        assertThat(failResult.cacheEvicted()).isTrue();
        assertThat(failResult.reason()).contains("checksum").doesNotContain(String.valueOf(port));
        assertThat(syncService.isDegradedFallbackActive()).isTrue();
        assertThat(syncService.getCacheEpoch()).isGreaterThan(epochBefore);

        // PlayerForecastService refuses stale ML and serves Stage 1 deterministic average honestly
        PlayerForecastService pfService = new PlayerForecastService(null, client);
        pfService.setRegistrySyncService(syncService);
        var pfReport = pfService.forecastFromSnapshot(
                new PlayerForecastSnapshot("V Kohli", "T20", "BATTING", "NEXT_1_MATCH", 25, 450, 42.5, 48.0, 44.0, 24.0, 138.0)
        );
        assertThat(pfReport.source()).isEqualTo("STAGE1_DETERMINISTIC_FALLBACK");
        assertThat(pfReport.modelVersion()).isNull();
        assertThat(pfReport.pointEstimate()).isEqualTo(42.5);
        assertThat(pfReport.fallbackUsed()).isTrue();

        // TournamentIntelligenceService refuses stale ML and serves Stage 1 deterministic standings
        TournamentIntelligenceService tiService = new TournamentIntelligenceService(null, client);
        ReflectionTestUtils.setField(tiService, "registrySyncService", syncService);
        var tiReport = tiService.evaluateTournamentIntelligence(new TournamentEvaluationInput(
                "ipl-2026", "IPL 2026", "T20",
                List.of(new TeamStandingRow(1, "India", "IND", 4, 3, 1, 0, 0, 0, 6, 0.9, "+0.900", 600, "80.0", 528, "80.0", List.of("W"))),
                true, true, "STANDARD", "Stage 1",
                new MlInferenceClient.CompetitionRulesMlInput(2, 1, 1, 1, 20.0, 0.0, false, List.of("points", "nrr")),
                List.of(new MlInferenceClient.RemainingFixtureMlInput("f1", "India", "Australia", 0.6, 0.0, 170, 160, 20.0, false, false, false)),
                1000, 42
        ));
        assertThat(tiReport.source()).isEqualTo("STAGE1_DETERMINISTIC_STANDINGS");
        assertThat(tiReport.probabilisticSource()).isEqualTo("UNAVAILABLE");
        assertThat(tiReport.fallbackUsed()).isTrue();

        // MatchIntelligenceService serves HEURISTIC_FALLBACK cleanly without hitting Python ML
        MatchIntelligenceService matchService = new MatchIntelligenceService(
                null, null, new BowlingQuotaCalculator(), new BowlingAllocationPredictor(),
                new KeyOverAnalyzer(new WinProbabilityService()), new WinProbabilityService(),
                client, null
        );
        ReflectionTestUtils.setField(matchService, "registrySyncService", syncService);
        var intel = matchService.analyzeSituation(new MatchSituation(
                "m-fail", "Ind vs Aus", MatchFormat.T20, 1, "India", "Australia",
                65, 2, 42, 20, null, null, 9.28, null, false, null,
                List.of(), List.of(), List.of(), "LOCAL"
        ));
        assertThat(intel.modelSource()).isEqualTo(ModelSource.HEURISTIC_FALLBACK);
        assertThat(intel.modelVersion()).isNull();
        assertThat(intel.fallbackUsed()).isTrue();
        assertThat(mlPredictCalls.get()).isZero();
    }

    @Test
    void unreachableMlDuringRollbackFailsClosedWithoutLeakingEndpoints() {
        MlInferenceClient unreachable = new MlInferenceClient(
                new ObjectMapper(), true, "http://127.0.0.1:1", 150, 150, 3, 30000,
                Clock.systemUTC(), "", "secret-token-xyz"
        );
        ModelRegistrySyncService syncService = new ModelRegistrySyncService(
                unreachable, null, List.of("http://127.0.0.1:1"), 500, 20, Clock.systemUTC()
        );

        var res = syncService.orchestrateRollback(new RollbackCommand("win_probability", "T20", null, null, null));
        assertThat(res.status()).isEqualTo("ROLLBACK_FAILED");
        assertThat(res.mode()).isEqualTo("STAGE1_FALLBACK");
        assertThat(res.fallbackActive()).isTrue();
        assertThat(res.reason()).doesNotContain("127.0.0.1").doesNotContain("secret-token-xyz");
        assertThat(syncService.isDegradedFallbackActive()).isTrue();
    }
}
