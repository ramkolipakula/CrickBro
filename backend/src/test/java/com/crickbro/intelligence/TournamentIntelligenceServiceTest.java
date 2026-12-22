package com.crickbro.intelligence;

import com.crickbro.discovery.SeriesStandingsCalculator.TeamStandingRow;
import com.crickbro.intelligence.MlInferenceClient.CompetitionRulesMlInput;
import com.crickbro.intelligence.MlInferenceClient.RemainingFixtureMlInput;
import com.crickbro.intelligence.TournamentIntelligenceService.TournamentEvaluationInput;
import com.crickbro.intelligence.TournamentIntelligenceService.TournamentIntelligenceReport;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class TournamentIntelligenceServiceTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    private static List<TeamStandingRow> sampleStandings() {
        return List.of(
                new TeamStandingRow(1, "Team A", "TA", 4, 3, 1, 0, 0, 0, 6, 0.85, "+0.850", 650, "80.0", 582, "80.0", List.of("W", "W")),
                new TeamStandingRow(2, "Team B", "TB", 4, 2, 2, 0, 0, 0, 4, 0.10, "+0.100", 610, "80.0", 602, "80.0", List.of("W", "L"))
        );
    }

    private static CompetitionRulesMlInput sampleRules() {
        return new CompetitionRulesMlInput(2, 1, 1, 1, 20.0, 0.0, false, List.of("points", "wins", "nrr"));
    }

    private static List<RemainingFixtureMlInput> sampleFixtures() {
        return List.of(
                new RemainingFixtureMlInput("m-rem-1", "Team A", "Team B", 0.65, 0.0, 170.0, 155.0, 20.0, false, false, false)
        );
    }

    @Test
    void disabledMlReturnsStage1DeterministicStandingsAndUnavailableProbabilities() throws Exception {
        AtomicInteger calls = new AtomicInteger(0);
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/predict/tournament-intelligence", exchange -> {
            calls.incrementAndGet();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();

        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        MlInferenceClient disabled = new MlInferenceClient(
                new ObjectMapper(), false, baseUrl, 300, 300, 3, 30000, Clock.systemUTC(), "token-123"
        );
        TournamentIntelligenceService svc = new TournamentIntelligenceService(null, disabled);

        TournamentIntelligenceReport report = svc.evaluateTournamentIntelligence(new TournamentEvaluationInput(
                "ipl-2026", "IPL 2026", "T20", sampleStandings(),
                true, true, "STANDARD_LIMITED_OVERS_2_1_0", "Stage 1 standings",
                sampleRules(), sampleFixtures(), 500, 42
        ));

        assertThat(calls.get()).isZero();
        assertThat(report.status()).isEqualTo("OK");
        assertThat(report.source()).isEqualTo("STAGE1_DETERMINISTIC_STANDINGS");
        assertThat(report.probabilisticStatus()).isEqualTo("UNAVAILABLE");
        assertThat(report.probabilisticSource()).isEqualTo("UNAVAILABLE");
        assertThat(report.standings()).hasSize(2);
        assertThat(report.qualificationProjections()).isEmpty();
        assertThat(report.fallbackUsed()).isTrue();
    }

    @Test
    void missingRulesOrFixturesReturnsInsufficientDataForProbabilisticProjections() {
        MlInferenceClient enabled = new MlInferenceClient(
                new ObjectMapper(), true, "http://localhost:8000", 300, 300, 3, 30000, Clock.systemUTC(), "token-123"
        );
        TournamentIntelligenceService svc = new TournamentIntelligenceService(null, enabled);

        TournamentIntelligenceReport missingFixtures = svc.evaluateTournamentIntelligence(new TournamentEvaluationInput(
                "ipl-2026", "IPL 2026", "T20", sampleStandings(),
                true, true, "STANDARD_LIMITED_OVERS_2_1_0", "Stage 1 standings",
                null, List.of(), 500, 42
        ));

        assertThat(missingFixtures.status()).isEqualTo("OK");
        assertThat(missingFixtures.source()).isEqualTo("STAGE1_DETERMINISTIC_STANDINGS");
        assertThat(missingFixtures.probabilisticStatus()).isEqualTo("INSUFFICIENT_DATA");
        assertThat(missingFixtures.probabilisticSource()).isEqualTo("INSUFFICIENT_DATA");
        assertThat(missingFixtures.standings()).hasSize(2);
        assertThat(missingFixtures.qualificationProjections()).isEmpty();
    }

    @Test
    void handlesAuthorizedMlSimulationPythonUnavailableAndTimeoutFailClosed() throws Exception {
        AtomicReference<String> seenAuth = new AtomicReference<>();
        AtomicReference<Integer> statusCode = new AtomicReference<>(200);
        AtomicReference<Long> delayMs = new AtomicReference<>(0L);
        AtomicReference<String> body = new AtomicReference<>("""
                {
                  "status": "OK",
                  "competition_id": "ipl-2026",
                  "n_simulations": 500,
                  "seed": 42,
                  "teams": [
                    {"team": "Team A", "current_points": 6, "current_nrr": 0.85, "qualification_probability": 0.82, "uncertainty_ci_low": 0.78, "uncertainty_ci_high": 0.86},
                    {"team": "Team B", "current_points": 4, "current_nrr": 0.10, "qualification_probability": 0.18, "uncertainty_ci_low": 0.14, "uncertainty_ci_high": 0.22}
                  ],
                  "leader_projections": [
                    {"player_id": "p1", "team": "Team A", "status": "OK", "expected_remaining_total": 140.0, "interval_low": 95.0, "interval_high": 185.0, "is_guaranteed_ranking": false}
                  ]
                }
                """);

        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/predict/tournament-intelligence", exchange -> {
            seenAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            long d = delayMs.get();
            if (d > 0) {
                try {
                    Thread.sleep(d);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] bytes = body.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(statusCode.get(), bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();

        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        MlInferenceClient client = new MlInferenceClient(
                new ObjectMapper(), true, baseUrl, 300, 120, 3, 30000, Clock.systemUTC(), "sim-secret-token"
        );
        TournamentIntelligenceService svc = new TournamentIntelligenceService(null, client);
        TournamentEvaluationInput input = new TournamentEvaluationInput(
                "ipl-2026", "IPL 2026", "T20", sampleStandings(),
                true, true, "STANDARD_LIMITED_OVERS_2_1_0", "Stage 1 standings",
                sampleRules(), sampleFixtures(), 500, 42
        );

        // 1. Authorized OK simulation
        TournamentIntelligenceReport ok = svc.evaluateTournamentIntelligence(input);
        assertThat(seenAuth.get()).isEqualTo("Bearer sim-secret-token");
        assertThat(ok.status()).isEqualTo("OK");
        assertThat(ok.source()).isEqualTo("ML_MODEL");
        assertThat(ok.probabilisticStatus()).isEqualTo("OK");
        assertThat(ok.probabilisticSource()).isEqualTo("ML_MODEL");
        assertThat(ok.qualificationProjections()).hasSize(2);
        assertThat(ok.leaderProjections()).hasSize(1);
        assertThat(ok.leaderProjections().get(0).isGuaranteedRanking()).isFalse();
        assertThat(ok.fallbackUsed()).isFalse();

        // 2. Python returns UNAVAILABLE (feature flag disabled on Python side)
        body.set("""
                {"status":"UNAVAILABLE","competition_id":"ipl-2026","reason":"CRICKBRO_TOURNAMENT_SIM_ENABLED=false","teams":[],"leader_projections":[]}
                """);
        TournamentIntelligenceReport pyDisabled = svc.evaluateTournamentIntelligence(input);
        assertThat(pyDisabled.source()).isEqualTo("STAGE1_DETERMINISTIC_STANDINGS");
        assertThat(pyDisabled.probabilisticStatus()).isEqualTo("UNAVAILABLE");
        assertThat(pyDisabled.qualificationProjections()).isEmpty();
        assertThat(pyDisabled.fallbackUsed()).isTrue();

        // 3. Timeout fails closed back to Stage 1 deterministic standings
        delayMs.set(300L);
        TournamentIntelligenceReport timedOut = svc.evaluateTournamentIntelligence(input);
        assertThat(timedOut.source()).isEqualTo("STAGE1_DETERMINISTIC_STANDINGS");
        assertThat(timedOut.probabilisticStatus()).isEqualTo("UNAVAILABLE");
        assertThat(timedOut.qualificationProjections()).isEmpty();
        assertThat(timedOut.fallbackUsed()).isTrue();
    }
}
