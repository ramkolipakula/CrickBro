package com.crickbro.intelligence;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.intelligence.IntelligenceModels.BowlerQuotaState;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import com.crickbro.intelligence.IntelligenceModels.ModelSource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Timeout-bounded HTTP client and circuit breaker for the Stage 2 Python FastAPI ML service.
 * Explicitly separates PYTHON_ML, INSUFFICIENT_DATA, and SERVICE_UNAVAILABLE outcomes.
 */
@Component
public class MlInferenceClient {

    private final ObjectMapper objectMapper;
    private final boolean enabled;
    private final String baseUrl;
    private final long readTimeoutMs;
    private final int failureThreshold;
    private final long openCooldownMs;
    private final Clock clock;
    private final HttpClient httpClient;

    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final AtomicLong circuitOpenedAtMs = new AtomicLong(0L);
    private final AtomicBoolean halfOpenProbeInFlight = new AtomicBoolean(false);

    @Autowired
    public MlInferenceClient(
            ObjectMapper objectMapper,
            @Value("${crickbro.ml.enabled:false}") boolean enabled,
            @Value("${crickbro.ml.base-url:http://localhost:8000}") String baseUrl,
            @Value("${crickbro.ml.connect-timeout-ms:1000}") long connectTimeoutMs,
            @Value("${crickbro.ml.read-timeout-ms:2000}") long readTimeoutMs,
            @Value("${crickbro.ml.circuit-failure-threshold:3}") int failureThreshold,
            @Value("${crickbro.ml.circuit-cooldown-ms:30000}") long openCooldownMs
    ) {
        this(objectMapper, enabled, baseUrl, connectTimeoutMs, readTimeoutMs, failureThreshold, openCooldownMs, Clock.systemUTC());
    }

    public MlInferenceClient(
            ObjectMapper objectMapper,
            boolean enabled,
            String baseUrl,
            long connectTimeoutMs,
            long readTimeoutMs,
            int failureThreshold,
            long openCooldownMs,
            Clock clock
    ) {
        this.objectMapper = objectMapper;
        this.enabled = enabled;
        this.baseUrl = baseUrl != null && baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.readTimeoutMs = Math.max(50L, readTimeoutMs);
        this.failureThreshold = Math.max(1, failureThreshold);
        this.openCooldownMs = Math.max(100L, openCooldownMs);
        this.clock = clock;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(50L, connectTimeoutMs)))
                .build();
    }

    public boolean isEnabled() {
        return enabled && baseUrl != null && !baseUrl.isBlank();
    }

    public boolean isCircuitOpen() {
        long openedAt = circuitOpenedAtMs.get();
        if (openedAt == 0L) {
            return false;
        }
        if (clock.millis() - openedAt >= openCooldownMs) {
            return false;
        }
        return true;
    }

    public boolean probeHealth() {
        if (!isEnabled()) {
            return false;
        }
        try {
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/health"))
                    .timeout(Duration.ofMillis(Math.min(readTimeoutMs, 2000L)))
                    .GET();
            String correlationId = MDC.get("correlationId");
            if (correlationId != null && !correlationId.isBlank()) {
                reqBuilder.header("X-Correlation-Id", correlationId);
            }
            HttpResponse<String> response = httpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString());
            return response.statusCode() >= 200 && response.statusCode() < 300;
        } catch (Exception ex) {
            return false;
        }
    }

    private boolean tryAcquireInferenceSlot() {
        long openedAt = circuitOpenedAtMs.get();
        if (openedAt == 0L) {
            return true;
        }
        if (clock.millis() - openedAt < openCooldownMs) {
            return false;
        }
        return halfOpenProbeInFlight.compareAndSet(false, true);
    }

    public MlInferenceOutcome predictWinProbability(MatchSituation situation, int priorLead) {
        if (!isEnabled()) {
            return MlInferenceOutcome.serviceUnavailable("Python ML integration is disabled.");
        }
        if (!tryAcquireInferenceSlot()) {
            return MlInferenceOutcome.serviceUnavailable("Python ML circuit breaker is OPEN.");
        }

        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("format", (situation.format() != null ? situation.format() : MatchFormat.T20).name());
            payload.put("innings_number", Math.max(1, Math.min(4, situation.inningsNumber())));
            payload.put("runs", Math.max(0, situation.runs()));
            payload.put("wickets", Math.max(0, Math.min(10, situation.wickets())));
            payload.put("legal_balls", Math.max(0, situation.legalBalls()));
            payload.put("max_overs", situation.maxOvers());
            payload.put("target", situation.target());
            payload.put("prior_lead", priorLead);

            String jsonBody = objectMapper.writeValueAsString(payload);
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/predict/win-probability"))
                    .timeout(Duration.ofMillis(readTimeoutMs))
                    .header("Content-Type", "application/json");
            String correlationId = MDC.get("correlationId");
            if (correlationId != null && !correlationId.isBlank()) {
                reqBuilder.header("X-Correlation-Id", correlationId);
            }
            HttpRequest request = reqBuilder
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                recordFailure();
                return MlInferenceOutcome.serviceUnavailable("Python ML HTTP " + response.statusCode());
            }

            JsonNode root = objectMapper.readTree(response.body());
            String status = root.path("status").asText("");
            String version = root.hasNonNull("model_version") ? root.get("model_version").asText().trim() : null;

            if ("INSUFFICIENT_DATA".equalsIgnoreCase(status)) {
                resetCircuit();
                String reason = root.hasNonNull("reason")
                        ? root.get("reason").asText()
                        : "Python ML reported INSUFFICIENT_DATA.";
                return MlInferenceOutcome.insufficientData(version, reason);
            }

            if ("OK".equalsIgnoreCase(status)
                    && root.path("batting_win_prob").isNumber()
                    && root.path("bowling_win_prob").isNumber()
                    && version != null && !version.isBlank()) {
                double batProb = root.get("batting_win_prob").asDouble();
                double bowlProb = root.get("bowling_win_prob").asDouble();
                Double drawProb = null;
                if (root.hasNonNull("draw_prob")) {
                    if (!root.path("draw_prob").isNumber()) {
                        recordFailure();
                        return MlInferenceOutcome.serviceUnavailable("Invalid non-numeric draw_prob in Python ML response.");
                    }
                    drawProb = root.get("draw_prob").asDouble();
                }
                Double calEce = null;
                if (root.hasNonNull("calibration_ece")) {
                    if (!root.path("calibration_ece").isNumber()) {
                        recordFailure();
                        return MlInferenceOutcome.serviceUnavailable("Invalid non-numeric calibration_ece in Python ML response.");
                    }
                    calEce = root.get("calibration_ece").asDouble();
                }

                if (!isValidProb(batProb) || !isValidProb(bowlProb) || (drawProb != null && !isValidProb(drawProb))) {
                    recordFailure();
                    return MlInferenceOutcome.serviceUnavailable("Out-of-range probability in Python ML response.");
                }
                double sum = batProb + bowlProb + (drawProb != null ? drawProb : 0.0);
                if (Math.abs(sum - 1.0) > 0.02) {
                    recordFailure();
                    return MlInferenceOutcome.serviceUnavailable("Probability sum invariant violated: " + sum);
                }
                resetCircuit();
                return MlInferenceOutcome.success(batProb, bowlProb, drawProb, version, calEce);
            }

            recordFailure();
            return MlInferenceOutcome.serviceUnavailable("Unexpected or incomplete Python ML response status: " + status);
        } catch (Exception ex) {
            recordFailure();
            return MlInferenceOutcome.serviceUnavailable("Python ML request failed: " + ex.getClass().getSimpleName());
        } finally {
            halfOpenProbeInFlight.set(false);
        }
    }

    private static boolean isValidProb(double p) {
        return Double.isFinite(p) && p >= 0.0 && p <= 1.0;
    }

    private void recordFailure() {
        int count = consecutiveFailures.incrementAndGet();
        if (count >= failureThreshold) {
            circuitOpenedAtMs.set(clock.millis());
        }
    }

    private void resetCircuit() {
        consecutiveFailures.set(0);
        circuitOpenedAtMs.set(0L);
    }

    public record MlInferenceOutcome(
            ModelSource source,
            Double battingWinProb,
            Double bowlingWinProb,
            Double drawProb,
            String modelVersion,
            Double calibrationEce,
            String message
    ) {
        public static MlInferenceOutcome success(
                double batProb,
                double bowlProb,
                Double drawProb,
                String modelVersion,
                Double calibrationEce
        ) {
            return new MlInferenceOutcome(ModelSource.PYTHON_ML, batProb, bowlProb, drawProb, modelVersion, calibrationEce, null);
        }

        public static MlInferenceOutcome insufficientData(String modelVersion, String reason) {
            return new MlInferenceOutcome(ModelSource.INSUFFICIENT_DATA, null, null, null, modelVersion, null, reason);
        }

        public static MlInferenceOutcome serviceUnavailable(String reason) {
            return new MlInferenceOutcome(ModelSource.SERVICE_UNAVAILABLE, null, null, null, null, null, reason);
        }
    }

    public BowlingAllocationMlOutcome predictBowlingAllocation(MatchSituation situation) {
        if (!isEnabled()) {
            return BowlingAllocationMlOutcome.serviceUnavailable("Python ML integration is disabled.");
        }
        if (!tryAcquireInferenceSlot()) {
            return BowlingAllocationMlOutcome.serviceUnavailable("Python ML circuit breaker is OPEN.");
        }

        try {
            MatchFormat fmt = situation.format() != null ? situation.format() : MatchFormat.T20;
            int legalBalls = Math.max(0, situation.legalBalls());
            int overNumber = legalBalls / 6;

            List<Map<String, Object>> candidates = new java.util.ArrayList<>();
            if (situation.bowlers() != null) {
                for (BowlerQuotaState b : situation.bowlers()) {
                    int ovBowled = b.legalBallsBowled() / 6;
                    int remOvers = b.maxOversAllowed() != null
                            ? Math.max(0, b.legalBallsRemaining() / 6)
                            : 4;
                    Map<String, Object> cand = new LinkedHashMap<>();
                    cand.put("name", b.name());
                    cand.put("role", "UNKNOWN");
                    cand.put("overs_bowled", ovBowled);
                    cand.put("remaining_overs", remOvers);
                    cand.put("runs_conceded_prior", Math.max(0, b.runsConceded()));
                    cand.put("wickets_prior", Math.max(0, b.wickets()));
                    boolean bowledPrev = b.currentlyMidOver()
                            || (situation.lastCompletedOverBowler() != null
                            && b.name() != null
                            && b.name().trim().equalsIgnoreCase(situation.lastCompletedOverBowler().trim()));
                    cand.put("bowled_previous_over", bowledPrev);
                    candidates.add(cand);
                }
            }

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("format", fmt.name());
            payload.put("innings_number", Math.max(1, Math.min(2, situation.inningsNumber())));
            payload.put("over_number", Math.max(0, Math.min(50, overNumber)));
            payload.put("runs_prior", Math.max(0, situation.runs()));
            payload.put("wickets_prior", Math.max(0, Math.min(10, situation.wickets())));
            payload.put("legal_balls_prior", legalBalls);
            payload.put("max_overs", situation.maxOvers());
            payload.put("target", situation.target());
            payload.put("candidates", candidates);

            String jsonBody = objectMapper.writeValueAsString(payload);
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/predict/bowling-allocation"))
                    .timeout(Duration.ofMillis(readTimeoutMs))
                    .header("Content-Type", "application/json");
            String correlationId = MDC.get("correlationId");
            if (correlationId != null && !correlationId.isBlank()) {
                reqBuilder.header("X-Correlation-Id", correlationId);
            }
            HttpRequest request = reqBuilder
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                recordFailure();
                return BowlingAllocationMlOutcome.serviceUnavailable("Python ML HTTP " + response.statusCode());
            }

            JsonNode root = objectMapper.readTree(response.body());
            String status = root.path("status").asText("");
            JsonNode imNode = root.path("historical_decision_imitation");
            JsonNode outNode = root.path("tactical_outcomes");

            String imStatus = imNode.path("status").asText("INSUFFICIENT_DATA");
            String imTopRole = imNode.hasNonNull("top_role") ? imNode.get("top_role").asText() : null;
            Double imEntropy = imNode.path("entropy").isNumber() ? imNode.get("entropy").asDouble() : null;
            String imVersion = imNode.hasNonNull("model_version") ? imNode.get("model_version").asText() : null;

            String outStatus = outNode.path("status").asText("INSUFFICIENT_DATA");
            String outVersion = outNode.hasNonNull("model_version") ? outNode.get("model_version").asText() : null;
            List<BowlerOutcomeEstimateDto> estimates = new java.util.ArrayList<>();
            if (outNode.path("estimates").isArray()) {
                for (JsonNode e : outNode.path("estimates")) {
                    estimates.add(new BowlerOutcomeEstimateDto(
                            e.path("bowler").asText(""),
                            e.path("role").asText("UNKNOWN"),
                            e.path("expected_runs").asDouble(0.0),
                            e.path("wicket_prob").asDouble(0.0)
                    ));
                }
            }

            if ("INSUFFICIENT_DATA".equalsIgnoreCase(status)) {
                resetCircuit();
                String reason = root.hasNonNull("reason")
                        ? root.get("reason").asText()
                        : "Python ML bowling allocation reported INSUFFICIENT_DATA.";
                return new BowlingAllocationMlOutcome(
                        ModelSource.INSUFFICIENT_DATA, imStatus, imTopRole, imEntropy, imVersion,
                        outStatus, List.copyOf(estimates), outVersion, reason
                );
            }

            if ("OK".equalsIgnoreCase(status)) {
                resetCircuit();
                return new BowlingAllocationMlOutcome(
                        ModelSource.PYTHON_ML, imStatus, imTopRole, imEntropy, imVersion,
                        outStatus, List.copyOf(estimates), outVersion, null
                );
            }

            recordFailure();
            return BowlingAllocationMlOutcome.serviceUnavailable("Unexpected bowling allocation status: " + status);
        } catch (Exception ex) {
            recordFailure();
            return BowlingAllocationMlOutcome.serviceUnavailable("Python ML request failed: " + ex.getClass().getSimpleName());
        } finally {
            halfOpenProbeInFlight.set(false);
        }
    }

    public record BowlerOutcomeEstimateDto(
            String bowler,
            String role,
            double expectedRuns,
            double wicketProb
    ) {}

    public record BowlingAllocationMlOutcome(
            ModelSource source,
            String imitationStatus,
            String imitationTopRole,
            Double imitationEntropy,
            String imitationModelVersion,
            String outcomeStatus,
            List<BowlerOutcomeEstimateDto> outcomeEstimates,
            String outcomeModelVersion,
            String message
    ) {
        public static BowlingAllocationMlOutcome serviceUnavailable(String reason) {
            return new BowlingAllocationMlOutcome(
                    ModelSource.SERVICE_UNAVAILABLE, "INSUFFICIENT_DATA", null, null, null,
                    "INSUFFICIENT_DATA", List.of(), null, reason
            );
        }
    }
}
