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
    private final String tournamentSimAuthToken;

    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final AtomicLong circuitOpenedAtMs = new AtomicLong(0L);
    private final AtomicBoolean halfOpenProbeInFlight = new AtomicBoolean(false);
    private final String registryAdminToken;

    @Autowired
    public MlInferenceClient(
            ObjectMapper objectMapper,
            @Value("${crickbro.ml.enabled:false}") boolean enabled,
            @Value("${crickbro.ml.base-url:http://localhost:8000}") String baseUrl,
            @Value("${crickbro.ml.connect-timeout-ms:1000}") long connectTimeoutMs,
            @Value("${crickbro.ml.read-timeout-ms:2000}") long readTimeoutMs,
            @Value("${crickbro.ml.circuit-failure-threshold:3}") int failureThreshold,
            @Value("${crickbro.ml.circuit-cooldown-ms:30000}") long openCooldownMs,
            @Value("${crickbro.ml.tournament-sim-auth-token:}") String tournamentSimAuthToken,
            @Value("${crickbro.ml.registry-admin-token:}") String registryAdminToken
    ) {
        this(objectMapper, enabled, baseUrl, connectTimeoutMs, readTimeoutMs, failureThreshold, openCooldownMs,
                Clock.systemUTC(), tournamentSimAuthToken, registryAdminToken);
    }

    public MlInferenceClient(
            ObjectMapper objectMapper,
            boolean enabled,
            String baseUrl,
            long connectTimeoutMs,
            long readTimeoutMs,
            int failureThreshold,
            long openCooldownMs
    ) {
        this(objectMapper, enabled, baseUrl, connectTimeoutMs, readTimeoutMs, failureThreshold, openCooldownMs, Clock.systemUTC(), "", "");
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
        this(objectMapper, enabled, baseUrl, connectTimeoutMs, readTimeoutMs, failureThreshold, openCooldownMs, clock, "", "");
    }

    public MlInferenceClient(
            ObjectMapper objectMapper,
            boolean enabled,
            String baseUrl,
            long connectTimeoutMs,
            long readTimeoutMs,
            int failureThreshold,
            long openCooldownMs,
            Clock clock,
            String tournamentSimAuthToken
    ) {
        this(objectMapper, enabled, baseUrl, connectTimeoutMs, readTimeoutMs, failureThreshold, openCooldownMs,
                clock, tournamentSimAuthToken, "");
    }

    public MlInferenceClient(
            ObjectMapper objectMapper,
            boolean enabled,
            String baseUrl,
            long connectTimeoutMs,
            long readTimeoutMs,
            int failureThreshold,
            long openCooldownMs,
            Clock clock,
            String tournamentSimAuthToken,
            String registryAdminToken
    ) {
        this.objectMapper = objectMapper;
        this.enabled = enabled;
        this.baseUrl = normalizeBaseUrl(baseUrl);
        this.readTimeoutMs = Math.max(50L, readTimeoutMs);
        this.failureThreshold = Math.max(1, failureThreshold);
        this.openCooldownMs = Math.max(100L, openCooldownMs);
        this.clock = clock;
        this.tournamentSimAuthToken = tournamentSimAuthToken != null ? tournamentSimAuthToken.trim() : "";
        this.registryAdminToken = registryAdminToken != null ? registryAdminToken.trim() : "";
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(50L, connectTimeoutMs)))
                .build();
    }

    private static String normalizeBaseUrl(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }

    public String getPrimaryBaseUrl() {
        return baseUrl;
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
        RegistryHealthOutcome health = fetchRegistryHealth();
        return health.reachable() && health.httpOk() && health.isHealthy();
    }

    public RegistryHealthOutcome fetchRegistryHealth() {
        return fetchRegistryHealthAt(baseUrl);
    }

    public RegistryHealthOutcome fetchRegistryHealthAt(String targetBaseUrl) {
        if (!isEnabled()) {
            return RegistryHealthOutcome.disabled();
        }
        String normalized = normalizeBaseUrl(targetBaseUrl);
        if (normalized == null || normalized.isBlank()) {
            return RegistryHealthOutcome.unreachable("Invalid ML endpoint configuration.");
        }
        try {
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(normalized + "/health"))
                    .timeout(Duration.ofMillis(Math.min(readTimeoutMs, 2000L)))
                    .GET();
            appendCorrelationHeader(reqBuilder);
            HttpResponse<String> response = httpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return RegistryHealthOutcome.httpError(response.statusCode());
            }
            JsonNode root = objectMapper.readTree(response.body());
            String status = root.path("status").asText("ok");
            boolean mlEnabled = root.path("ml_enabled").asBoolean(true);
            boolean simEnabled = root.path("tournament_sim_enabled").asBoolean(false);
            long generation = root.path("registry_generation").asLong(0L);
            String integrity = root.path("integrity_status").asText("degraded".equalsIgnoreCase(status) ? "FAILED" : "OK");
            Map<String, RegistrySlotSummary> slots = parseSlotsMap(root.path("slots"));
            String legacyVersion = root.hasNonNull("model_version") ? root.get("model_version").asText().trim() : null;
            boolean promoted = root.path("promoted").asBoolean(false);
            return new RegistryHealthOutcome(
                    true, true, status, mlEnabled, simEnabled, generation, integrity,
                    slots, legacyVersion, promoted, null
            );
        } catch (Exception ex) {
            return RegistryHealthOutcome.unreachable("ML health check failed: " + ex.getClass().getSimpleName());
        }
    }

    public RegistryRefreshOutcome triggerRegistryRefresh() {
        return triggerRegistryRefreshAt(baseUrl);
    }

    public RegistryRefreshOutcome triggerRegistryRefreshAt(String targetBaseUrl) {
        if (!isEnabled()) {
            return RegistryRefreshOutcome.failed(503, "FAILED", 0L, "FAILED", Map.of(), "Python ML integration is disabled.");
        }
        String normalized = normalizeBaseUrl(targetBaseUrl);
        if (normalized == null || normalized.isBlank()) {
            return RegistryRefreshOutcome.failed(400, "FAILED", 0L, "FAILED", Map.of(), "Invalid ML endpoint configuration.");
        }
        try {
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(normalized + "/registry/refresh"))
                    .timeout(Duration.ofMillis(readTimeoutMs))
                    .header("Content-Type", "application/json");
            if (!registryAdminToken.isBlank()) {
                reqBuilder.header("Authorization", "Bearer " + registryAdminToken);
            }
            appendCorrelationHeader(reqBuilder);
            HttpResponse<String> response = httpClient.send(
                    reqBuilder.POST(HttpRequest.BodyPublishers.ofString("{}")).build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            JsonNode root = tryReadJson(response.body());
            String status = root != null ? root.path("status").asText("FAILED") : "FAILED";
            long gen = root != null ? root.path("registry_generation").asLong(0L) : 0L;
            String integrity = root != null ? root.path("integrity_status").asText("FAILED") : "FAILED";
            Map<String, RegistrySlotSummary> slots = root != null ? parseSlotsMap(root.path("slots")) : Map.of();
            String reason = root != null && root.hasNonNull("reason") ? root.get("reason").asText() : null;

            if (response.statusCode() == 401 || response.statusCode() == 403) {
                return RegistryRefreshOutcome.failed(response.statusCode(), "FAILED", gen, integrity, slots,
                        reason != null ? reason : "Registry refresh authorization rejected (" + response.statusCode() + ").");
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return RegistryRefreshOutcome.failed(response.statusCode(), status, gen, integrity, slots,
                        reason != null ? reason : "Registry refresh HTTP " + response.statusCode());
            }
            boolean ok = !"FAILED".equalsIgnoreCase(status) && !"FAILED".equalsIgnoreCase(integrity);
            return new RegistryRefreshOutcome(ok, response.statusCode(), status, gen, integrity, slots, reason);
        } catch (Exception ex) {
            return RegistryRefreshOutcome.failed(503, "FAILED", 0L, "FAILED", Map.of(),
                    "Registry refresh request failed: " + ex.getClass().getSimpleName());
        }
    }

    public RegistryRollbackOutcome triggerRollback(RegistryRollbackMlRequest req) {
        return triggerRollbackAt(baseUrl, req);
    }

    public RegistryRollbackOutcome triggerRollbackAt(String targetBaseUrl, RegistryRollbackMlRequest req) {
        if (!isEnabled()) {
            return RegistryRollbackOutcome.failed(503, "unavailable", 0L, "FAILED", "Python ML integration is disabled.");
        }
        if (req == null || req.modelFamily() == null || req.format() == null) {
            return RegistryRollbackOutcome.failed(400, "invalid", 0L, "FAILED", "modelFamily and format are required for rollback.");
        }
        String normalized = normalizeBaseUrl(targetBaseUrl);
        if (normalized == null || normalized.isBlank()) {
            return RegistryRollbackOutcome.failed(400, "invalid", 0L, "FAILED", "Invalid ML endpoint configuration.");
        }
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model_family", req.modelFamily());
            payload.put("format", req.format());
            if (req.task() != null && !req.task().isBlank()) {
                payload.put("task", req.task());
            }
            if (req.horizon() != null && !req.horizon().isBlank()) {
                payload.put("horizon", req.horizon());
            }
            if (req.targetVersion() != null && !req.targetVersion().isBlank()) {
                payload.put("target_version", req.targetVersion());
            }
            String jsonBody = objectMapper.writeValueAsString(payload);
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(normalized + "/registry/rollback"))
                    .timeout(Duration.ofMillis(readTimeoutMs))
                    .header("Content-Type", "application/json");
            if (!registryAdminToken.isBlank()) {
                reqBuilder.header("Authorization", "Bearer " + registryAdminToken);
            }
            appendCorrelationHeader(reqBuilder);

            HttpResponse<String> response = httpClient.send(
                    reqBuilder.POST(HttpRequest.BodyPublishers.ofString(jsonBody)).build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            JsonNode root = tryReadJson(response.body());
            String status = root != null ? root.path("status").asText("ROLLBACK_FAILED") : "ROLLBACK_FAILED";
            String slot = root != null ? root.path("slot").asText(req.modelFamily() + ":" + req.format()) : req.modelFamily() + ":" + req.format();
            String activeVer = root != null && root.hasNonNull("active_version") ? root.get("active_version").asText() : null;
            String prevVer = root != null && root.hasNonNull("previous_version") ? root.get("previous_version").asText() : null;
            long gen = root != null ? root.path("registry_generation").asLong(0L) : 0L;
            String mode = root != null ? root.path("mode").asText("FAILED") : "FAILED";
            String reason = root != null && root.hasNonNull("reason") ? root.get("reason").asText() : null;

            boolean ok = response.statusCode() >= 200 && response.statusCode() < 300
                    && "ROLLED_BACK".equalsIgnoreCase(status);
            if (!ok && reason == null) {
                reason = "Rollback request returned HTTP " + response.statusCode();
            }
            return new RegistryRollbackOutcome(ok, response.statusCode(), status, slot, activeVer, prevVer, gen, mode, reason);
        } catch (Exception ex) {
            return RegistryRollbackOutcome.failed(503, req.modelFamily() + ":" + req.format(), 0L, "FAILED",
                    "Rollback request failed: " + ex.getClass().getSimpleName());
        }
    }

    public DriftEvaluationMlOutcome evaluateDrift(DriftEvaluationMlRequest req) {
        if (!isEnabled()) {
            return DriftEvaluationMlOutcome.unavailable("Python ML integration is disabled.");
        }
        if (req == null || req.modelFamily() == null || req.format() == null) {
            return DriftEvaluationMlOutcome.insufficientData("invalid", req != null ? req.minSamples() : 100,
                    "modelFamily and format are required for drift monitoring.");
        }
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model_family", req.modelFamily());
            payload.put("format", req.format());
            if (req.task() != null && !req.task().isBlank()) payload.put("task", req.task());
            if (req.horizon() != null && !req.horizon().isBlank()) payload.put("horizon", req.horizon());
            payload.put("reference_bins", req.referenceBins() != null ? req.referenceBins() : Map.of());
            payload.put("current_features", req.currentFeatures() != null ? req.currentFeatures() : Map.of());
            payload.put("min_samples", req.minSamples());
            payload.put("min_settled_samples", req.minSettledSamples());
            if (req.settledYTrue() != null) payload.put("settled_y_true", req.settledYTrue());
            if (req.settledYPred() != null) payload.put("settled_y_pred", req.settledYPred());
            if (req.settledIntervalLow() != null) payload.put("settled_interval_low", req.settledIntervalLow());
            if (req.settledIntervalHigh() != null) payload.put("settled_interval_high", req.settledIntervalHigh());

            String jsonBody = objectMapper.writeValueAsString(payload);
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/monitoring/drift"))
                    .timeout(Duration.ofMillis(readTimeoutMs))
                    .header("Content-Type", "application/json");
            if (!registryAdminToken.isBlank()) {
                reqBuilder.header("Authorization", "Bearer " + registryAdminToken);
            }
            appendCorrelationHeader(reqBuilder);

            HttpResponse<String> response = httpClient.send(
                    reqBuilder.POST(HttpRequest.BodyPublishers.ofString(jsonBody)).build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            JsonNode root = tryReadJson(response.body());
            if (response.statusCode() == 401 || response.statusCode() == 403) {
                String reason = root != null && root.hasNonNull("reason")
                        ? root.get("reason").asText()
                        : "Drift endpoint authorization rejected (" + response.statusCode() + ").";
                return DriftEvaluationMlOutcome.unavailable(reason);
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300 || root == null) {
                String detail = root != null && root.hasNonNull("detail") ? root.get("detail").asText() : null;
                return DriftEvaluationMlOutcome.unavailable(detail != null ? detail : "Drift monitoring HTTP " + response.statusCode());
            }

            String slotKey = root.path("slot_key").asText("");
            String modelVersion = root.hasNonNull("model_version") ? root.get("model_version").asText() : null;
            String status = root.path("status").asText("INSUFFICIENT_DATA");
            boolean investigationRequired = root.path("investigation_required").asBoolean(false);
            int sampleCount = root.path("sample_count").asInt(0);
            int minSampleCount = root.path("min_sample_count").asInt(req.minSamples());
            Double maxPsi = root.hasNonNull("max_psi") && root.path("max_psi").isNumber() ? root.get("max_psi").asDouble() : null;
            String reason = root.hasNonNull("reason") ? root.get("reason").asText() : null;
            List<Map<String, Object>> features = root.path("features").isArray()
                    ? objectMapper.convertValue(root.path("features"), new com.fasterxml.jackson.core.type.TypeReference<>() {})
                    : List.of();
            Map<String, Object> settledPerf = root.hasNonNull("settled_performance") && root.path("settled_performance").isObject()
                    ? objectMapper.convertValue(root.path("settled_performance"), new com.fasterxml.jackson.core.type.TypeReference<>() {})
                    : null;

            return new DriftEvaluationMlOutcome(
                    status, slotKey, modelVersion, investigationRequired, false,
                    sampleCount, minSampleCount, maxPsi, features, settledPerf, reason
            );
        } catch (Exception ex) {
            return DriftEvaluationMlOutcome.unavailable("Drift evaluation failed: " + ex.getClass().getSimpleName());
        }
    }

    private void appendCorrelationHeader(HttpRequest.Builder reqBuilder) {
        String correlationId = MDC.get("correlationId");
        if (correlationId != null && !correlationId.isBlank()) {
            reqBuilder.header("X-Correlation-Id", correlationId);
        }
    }

    private JsonNode tryReadJson(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(body);
        } catch (Exception ignored) {
            return null;
        }
    }

    private Map<String, RegistrySlotSummary> parseSlotsMap(JsonNode slotsNode) {
        if (slotsNode == null || !slotsNode.isObject()) {
            return Map.of();
        }
        Map<String, RegistrySlotSummary> parsed = new LinkedHashMap<>();
        var fields = slotsNode.fields();
        while (fields.hasNext()) {
            var entry = fields.next();
            JsonNode v = entry.getValue();
            if (v != null && v.isObject()) {
                parsed.put(entry.getKey(), new RegistrySlotSummary(
                        entry.getKey(),
                        v.hasNonNull("version") ? v.get("version").asText() : null,
                        v.path("promoted").asBoolean(false),
                        v.path("gates_passed").asBoolean(false),
                        v.hasNonNull("sha256") ? v.get("sha256").asText() : null,
                        v.path("integrity_status").asText("OK")
                ));
            }
        }
        return Map.copyOf(parsed);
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

    public PlayerForecastMlOutcome predictPlayerForecast(PlayerForecastMlRequest req) {
        if (!isEnabled()) {
            return PlayerForecastMlOutcome.unavailable("Python ML integration is disabled.");
        }
        if (req == null) {
            return PlayerForecastMlOutcome.insufficientData(null, "Player forecast request is missing.");
        }
        if (!tryAcquireInferenceSlot()) {
            return PlayerForecastMlOutcome.unavailable("Python ML circuit breaker is OPEN.");
        }

        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("player_id", req.playerId());
            payload.put("format", req.format());
            payload.put("task", req.task());
            payload.put("horizon", req.horizon());
            payload.put("innings_count", Math.max(0, req.inningsCount()));
            payload.put("balls_count", Math.max(0, req.ballsCount()));
            payload.put("career_mean", req.careerMean());
            payload.put("last5_mean", req.last5Mean());
            payload.put("last10_mean", req.last10Mean());
            payload.put("prior_balls_mean", req.priorBallsMean());
            payload.put("secondary_rate", req.secondaryRate());

            String jsonBody = objectMapper.writeValueAsString(payload);
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/predict/player-forecast"))
                    .timeout(Duration.ofMillis(readTimeoutMs))
                    .header("Content-Type", "application/json");
            String correlationId = MDC.get("correlationId");
            if (correlationId != null && !correlationId.isBlank()) {
                reqBuilder.header("X-Correlation-Id", correlationId);
            }

            HttpResponse<String> response = httpClient.send(
                    reqBuilder.POST(HttpRequest.BodyPublishers.ofString(jsonBody)).build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                recordFailure();
                return PlayerForecastMlOutcome.unavailable("Python ML HTTP " + response.statusCode());
            }

            JsonNode root = objectMapper.readTree(response.body());
            String status = root.path("status").asText("");
            String source = root.path("source").asText("");
            String version = root.hasNonNull("model_version") ? root.get("model_version").asText().trim() : null;
            String reason = root.hasNonNull("reason") ? root.get("reason").asText() : null;
            String disclaimer = root.hasNonNull("disclaimer")
                    ? root.get("disclaimer").asText()
                    : "Probabilistic out-of-sample projection; not a causal explanation or guarantee.";

            if ("INSUFFICIENT_DATA".equalsIgnoreCase(status) || "NO_PROMOTED_MODEL".equalsIgnoreCase(source)) {
                resetCircuit();
                return PlayerForecastMlOutcome.insufficientData(
                        version,
                        reason != null ? reason : "Python ML reported INSUFFICIENT_DATA."
                );
            }

            if ("OK".equalsIgnoreCase(status) && "STAGE1_DETERMINISTIC_FALLBACK".equalsIgnoreCase(source)) {
                resetCircuit();
                if (!root.path("point_estimate").isNumber()) {
                    recordFailure();
                    return PlayerForecastMlOutcome.unavailable("Missing numeric point_estimate in fallback response.");
                }
                double point = root.get("point_estimate").asDouble();
                if (!Double.isFinite(point)) {
                    recordFailure();
                    return PlayerForecastMlOutcome.unavailable("Non-finite point_estimate in fallback response.");
                }
                return PlayerForecastMlOutcome.deterministicFallback(point, reason, disclaimer);
            }

            if ("OK".equalsIgnoreCase(status)
                    && "ML_MODEL".equalsIgnoreCase(source)
                    && root.path("point_estimate").isNumber()
                    && version != null && !version.isBlank()) {
                double point = root.get("point_estimate").asDouble();
                Double low = root.hasNonNull("interval_low") && root.path("interval_low").isNumber()
                        ? root.get("interval_low").asDouble() : null;
                Double high = root.hasNonNull("interval_high") && root.path("interval_high").isNumber()
                        ? root.get("interval_high").asDouble() : null;
                if (!Double.isFinite(point)
                        || (low != null && !Double.isFinite(low))
                        || (high != null && !Double.isFinite(high))
                        || (low != null && high != null && low > high)) {
                    recordFailure();
                    return PlayerForecastMlOutcome.unavailable("Invalid numeric estimate or interval bounds in Python ML response.");
                }
                resetCircuit();
                return PlayerForecastMlOutcome.mlModel(point, low, high, version, reason, disclaimer);
            }

            recordFailure();
            return PlayerForecastMlOutcome.unavailable("Unexpected Python ML player forecast response status/source: " + status + "/" + source);
        } catch (Exception ex) {
            recordFailure();
            return PlayerForecastMlOutcome.unavailable("Python ML request failed: " + ex.getClass().getSimpleName());
        } finally {
            halfOpenProbeInFlight.set(false);
        }
    }

    public TournamentIntelligenceMlOutcome predictTournamentIntelligence(TournamentIntelligenceMlRequest req) {
        if (!isEnabled()) {
            return TournamentIntelligenceMlOutcome.unavailable("Python ML integration is disabled.");
        }
        if (req == null) {
            return TournamentIntelligenceMlOutcome.insufficientData("Tournament intelligence request is missing.");
        }
        if (!tryAcquireInferenceSlot()) {
            return TournamentIntelligenceMlOutcome.unavailable("Python ML circuit breaker is OPEN.");
        }

        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("competition_id", req.competitionId());
            if (req.rules() != null) {
                Map<String, Object> rulesMap = new LinkedHashMap<>();
                rulesMap.put("points_win", req.rules().pointsWin());
                rulesMap.put("points_tie", req.rules().pointsTie());
                rulesMap.put("points_no_result", req.rules().pointsNoResult());
                rulesMap.put("qualification_slots", req.rules().qualificationSlots());
                rulesMap.put("allotted_overs", req.rules().allottedOvers());
                rulesMap.put("p_abandoned", req.rules().pAbandoned());
                rulesMap.put("super_over_tie_break", req.rules().superOverTieBreak());
                rulesMap.put("tie_break_order", req.rules().tieBreakOrder());
                payload.put("rules", rulesMap);
            } else {
                payload.put("rules", null);
            }
            payload.put("standings", req.standings() != null ? req.standings().stream().map(s -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("team", s.team());
                m.put("points", s.points());
                m.put("wins", s.wins());
                m.put("runs_for", s.runsFor());
                m.put("overs_faced", s.oversFaced());
                m.put("runs_against", s.runsAgainst());
                m.put("overs_bowled", s.oversBowled());
                return m;
            }).toList() : List.of());
            payload.put("fixtures", req.fixtures() != null ? req.fixtures().stream().map(f -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("match_id", f.matchId());
                m.put("team_a", f.teamA());
                m.put("team_b", f.teamB());
                m.put("p_team_a_win", f.pTeamAWin());
                m.put("p_tie", f.pTie());
                m.put("expected_runs_a", f.expectedRunsA());
                m.put("expected_runs_b", f.expectedRunsB());
                m.put("overs_limit", f.oversLimit());
                m.put("all_out_a", f.allOutA());
                m.put("all_out_b", f.allOutB());
                m.put("is_dls", f.isDls());
                return m;
            }).toList() : List.of());
            payload.put("n_simulations", req.nSimulations());
            payload.put("seed", req.seed());

            String jsonBody = objectMapper.writeValueAsString(payload);
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/predict/tournament-intelligence"))
                    .timeout(Duration.ofMillis(readTimeoutMs))
                    .header("Content-Type", "application/json");
            if (!tournamentSimAuthToken.isBlank()) {
                reqBuilder.header("Authorization", "Bearer " + tournamentSimAuthToken);
            }
            String correlationId = MDC.get("correlationId");
            if (correlationId != null && !correlationId.isBlank()) {
                reqBuilder.header("X-Correlation-Id", correlationId);
            }

            HttpResponse<String> response = httpClient.send(
                    reqBuilder.POST(HttpRequest.BodyPublishers.ofString(jsonBody)).build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            if (response.statusCode() == 401 || response.statusCode() == 403) {
                resetCircuit();
                return TournamentIntelligenceMlOutcome.unavailable(
                        "Tournament simulation endpoint authorization rejected (" + response.statusCode() + ")."
                );
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                recordFailure();
                return TournamentIntelligenceMlOutcome.unavailable("Python ML HTTP " + response.statusCode());
            }

            JsonNode root = objectMapper.readTree(response.body());
            String status = root.path("status").asText("");
            String reason = root.hasNonNull("reason") ? root.get("reason").asText() : null;

            if ("UNAVAILABLE".equalsIgnoreCase(status)) {
                resetCircuit();
                return TournamentIntelligenceMlOutcome.unavailable(
                        reason != null ? reason : "Python tournament simulation is disabled."
                );
            }
            if ("INSUFFICIENT_DATA".equalsIgnoreCase(status)) {
                resetCircuit();
                return TournamentIntelligenceMlOutcome.insufficientData(
                        reason != null ? reason : "Tournament simulation reported INSUFFICIENT_DATA."
                );
            }
            if ("OK".equalsIgnoreCase(status) && root.path("teams").isArray()) {
                List<TournamentTeamProjectionDto> teamProjs = new java.util.ArrayList<>();
                for (JsonNode t : root.path("teams")) {
                    if (!t.path("qualification_probability").isNumber()
                            || !t.path("uncertainty_ci_low").isNumber()
                            || !t.path("uncertainty_ci_high").isNumber()) {
                        recordFailure();
                        return TournamentIntelligenceMlOutcome.unavailable("Invalid numeric qualification fields in Python ML response.");
                    }
                    double pQual = t.get("qualification_probability").asDouble();
                    double ciLow = t.get("uncertainty_ci_low").asDouble();
                    double ciHigh = t.get("uncertainty_ci_high").asDouble();
                    if (!isValidProb(pQual) || !isValidProb(ciLow) || !isValidProb(ciHigh) || ciLow > ciHigh) {
                        recordFailure();
                        return TournamentIntelligenceMlOutcome.unavailable("Out-of-range qualification probability or CI in Python ML response.");
                    }
                    teamProjs.add(new TournamentTeamProjectionDto(
                            t.path("team").asText(""),
                            t.path("current_points").asInt(0),
                            t.path("current_nrr").asDouble(0.0),
                            pQual,
                            ciLow,
                            ciHigh
                    ));
                }

                List<TournamentLeaderProjectionDto> leaderProjs = new java.util.ArrayList<>();
                if (root.path("leader_projections").isArray()) {
                    for (JsonNode lp : root.path("leader_projections")) {
                        leaderProjs.add(new TournamentLeaderProjectionDto(
                                lp.path("player_id").asText(""),
                                lp.path("team").asText(""),
                                lp.path("status").asText("INSUFFICIENT_DATA"),
                                lp.path("expected_remaining_total").isNumber() ? lp.get("expected_remaining_total").asDouble() : null,
                                lp.path("interval_low").isNumber() ? lp.get("interval_low").asDouble() : null,
                                lp.path("interval_high").isNumber() ? lp.get("interval_high").asDouble() : null,
                                lp.path("is_guaranteed_ranking").asBoolean(false)
                        ));
                    }
                }

                Integer nSims = root.path("n_simulations").isInt() ? root.get("n_simulations").asInt() : null;
                Integer seedVal = root.path("seed").isInt() ? root.get("seed").asInt() : null;
                String modelVersion = root.hasNonNull("model_version")
                        ? root.get("model_version").asText().trim()
                        : response.headers().firstValue("X-Model-Version").map(String::trim).filter(s -> !s.isBlank()).orElse(null);
                resetCircuit();
                return TournamentIntelligenceMlOutcome.ok(nSims, seedVal, List.copyOf(teamProjs), List.copyOf(leaderProjs), modelVersion);
            }

            recordFailure();
            return TournamentIntelligenceMlOutcome.unavailable("Unexpected Python tournament intelligence status: " + status);
        } catch (Exception ex) {
            recordFailure();
            return TournamentIntelligenceMlOutcome.unavailable("Python ML request failed: " + ex.getClass().getSimpleName());
        } finally {
            halfOpenProbeInFlight.set(false);
        }
    }

    public record PlayerForecastMlRequest(
            String playerId,
            String format,
            String task,
            String horizon,
            int inningsCount,
            int ballsCount,
            double careerMean,
            double last5Mean,
            double last10Mean,
            double priorBallsMean,
            double secondaryRate
    ) {}

    public record PlayerForecastMlOutcome(
            String status,
            String source,
            Double pointEstimate,
            Double intervalLow,
            Double intervalHigh,
            String modelVersion,
            String reason,
            String disclaimer
    ) {
        public static PlayerForecastMlOutcome mlModel(
                double pointEstimate, Double intervalLow, Double intervalHigh,
                String modelVersion, String reason, String disclaimer
        ) {
            return new PlayerForecastMlOutcome("OK", "ML_MODEL", pointEstimate, intervalLow, intervalHigh, modelVersion, reason, disclaimer);
        }

        public static PlayerForecastMlOutcome deterministicFallback(double pointEstimate, String reason, String disclaimer) {
            return new PlayerForecastMlOutcome("OK", "STAGE1_DETERMINISTIC_FALLBACK", pointEstimate, null, null, null, reason, disclaimer);
        }

        public static PlayerForecastMlOutcome insufficientData(String modelVersion, String reason) {
            return new PlayerForecastMlOutcome("INSUFFICIENT_DATA", "INSUFFICIENT_DATA", null, null, null, modelVersion, reason, null);
        }

        public static PlayerForecastMlOutcome unavailable(String reason) {
            return new PlayerForecastMlOutcome("UNAVAILABLE", "UNAVAILABLE", null, null, null, null, reason, null);
        }
    }

    public record CompetitionRulesMlInput(
            int pointsWin,
            int pointsTie,
            int pointsNoResult,
            int qualificationSlots,
            double allottedOvers,
            double pAbandoned,
            boolean superOverTieBreak,
            List<String> tieBreakOrder
    ) {}

    public record TeamStandingMlInput(
            String team,
            int points,
            int wins,
            int runsFor,
            double oversFaced,
            int runsAgainst,
            double oversBowled
    ) {}

    public record RemainingFixtureMlInput(
            String matchId,
            String teamA,
            String teamB,
            double pTeamAWin,
            double pTie,
            double expectedRunsA,
            double expectedRunsB,
            Double oversLimit,
            boolean allOutA,
            boolean allOutB,
            boolean isDls
    ) {}

    public record TournamentIntelligenceMlRequest(
            String competitionId,
            CompetitionRulesMlInput rules,
            List<TeamStandingMlInput> standings,
            List<RemainingFixtureMlInput> fixtures,
            int nSimulations,
            int seed
    ) {}

    public record TournamentTeamProjectionDto(
            String team,
            int currentPoints,
            double currentNrr,
            double qualificationProbability,
            double uncertaintyCiLow,
            double uncertaintyCiHigh
    ) {}

    public record TournamentLeaderProjectionDto(
            String playerId,
            String team,
            String status,
            Double expectedRemainingTotal,
            Double intervalLow,
            Double intervalHigh,
            boolean isGuaranteedRanking
    ) {}

    public record TournamentIntelligenceMlOutcome(
            String status,
            String source,
            Integer nSimulations,
            Integer seed,
            List<TournamentTeamProjectionDto> teams,
            List<TournamentLeaderProjectionDto> leaderProjections,
            String reason,
            String modelVersion
    ) {
        public TournamentIntelligenceMlOutcome(
                String status,
                String source,
                Integer nSimulations,
                Integer seed,
                List<TournamentTeamProjectionDto> teams,
                List<TournamentLeaderProjectionDto> leaderProjections,
                String reason
        ) {
            this(status, source, nSimulations, seed, teams, leaderProjections, reason, null);
        }

        public static TournamentIntelligenceMlOutcome ok(
                Integer nSimulations,
                Integer seed,
                List<TournamentTeamProjectionDto> teams,
                List<TournamentLeaderProjectionDto> leaderProjections
        ) {
            return ok(nSimulations, seed, teams, leaderProjections, null);
        }

        public static TournamentIntelligenceMlOutcome ok(
                Integer nSimulations,
                Integer seed,
                List<TournamentTeamProjectionDto> teams,
                List<TournamentLeaderProjectionDto> leaderProjections,
                String modelVersion
        ) {
            return new TournamentIntelligenceMlOutcome("OK", "ML_MODEL", nSimulations, seed, teams, leaderProjections, null, modelVersion);
        }

        public static TournamentIntelligenceMlOutcome insufficientData(String reason) {
            return new TournamentIntelligenceMlOutcome("INSUFFICIENT_DATA", "INSUFFICIENT_DATA", null, null, List.of(), List.of(), reason, null);
        }

        public static TournamentIntelligenceMlOutcome unavailable(String reason) {
            return new TournamentIntelligenceMlOutcome("UNAVAILABLE", "UNAVAILABLE", null, null, List.of(), List.of(), reason, null);
        }
    }

    public record RegistrySlotSummary(
            String slotKey,
            String version,
            boolean promoted,
            boolean gatesPassed,
            String sha256,
            String integrityStatus
    ) {}

    public record RegistryHealthOutcome(
            boolean reachable,
            boolean httpOk,
            String status,
            boolean mlEnabled,
            boolean tournamentSimEnabled,
            long registryGeneration,
            String integrityStatus,
            Map<String, RegistrySlotSummary> slots,
            String legacyModelVersion,
            boolean promoted,
            String message
    ) {
        public boolean isHealthy() {
            return reachable && httpOk
                    && !"degraded".equalsIgnoreCase(status)
                    && !"FAILED".equalsIgnoreCase(integrityStatus);
        }

        public static RegistryHealthOutcome disabled() {
            return new RegistryHealthOutcome(false, false, "disabled", false, false, 0L, "OK", Map.of(), null, false,
                    "Python ML integration is disabled.");
        }

        public static RegistryHealthOutcome unreachable(String reason) {
            return new RegistryHealthOutcome(false, false, "unreachable", true, false, 0L, "FAILED", Map.of(), null, false, reason);
        }

        public static RegistryHealthOutcome httpError(int statusCode) {
            return new RegistryHealthOutcome(true, false, "http_error", true, false, 0L, "FAILED", Map.of(), null, false,
                    "ML health HTTP " + statusCode);
        }
    }

    public record RegistryRefreshOutcome(
            boolean success,
            int httpStatus,
            String status,
            long registryGeneration,
            String integrityStatus,
            Map<String, RegistrySlotSummary> slots,
            String reason
    ) {
        public static RegistryRefreshOutcome failed(
                int httpStatus,
                String status,
                long generation,
                String integrityStatus,
                Map<String, RegistrySlotSummary> slots,
                String reason
        ) {
            return new RegistryRefreshOutcome(false, httpStatus, status, generation, integrityStatus, slots, reason);
        }
    }

    public record RegistryRollbackMlRequest(
            String modelFamily,
            String format,
            String task,
            String horizon,
            String targetVersion
    ) {}

    public record RegistryRollbackOutcome(
            boolean success,
            int httpStatus,
            String status,
            String slot,
            String activeVersion,
            String previousVersion,
            long registryGeneration,
            String mode,
            String reason
    ) {
        public static RegistryRollbackOutcome failed(int httpStatus, String slot, long generation, String mode, String reason) {
            return new RegistryRollbackOutcome(false, httpStatus, "ROLLBACK_FAILED", slot, null, null, generation, mode, reason);
        }
    }

    public record DriftFeatureBaselineInput(
            List<Double> bin_edges,
            List<Double> proportions
    ) {}

    public record DriftEvaluationMlRequest(
            String modelFamily,
            String format,
            String task,
            String horizon,
            Map<String, DriftFeatureBaselineInput> referenceBins,
            Map<String, List<Double>> currentFeatures,
            int minSamples,
            int minSettledSamples,
            List<Double> settledYTrue,
            List<Double> settledYPred,
            List<Double> settledIntervalLow,
            List<Double> settledIntervalHigh
    ) {}

    public record DriftEvaluationMlOutcome(
            String status,
            String slotKey,
            String modelVersion,
            boolean investigationRequired,
            boolean autoDemote,
            int sampleCount,
            int minSampleCount,
            Double maxPsi,
            List<Map<String, Object>> features,
            Map<String, Object> settledPerformance,
            String reason
    ) {
        public static DriftEvaluationMlOutcome insufficientData(String slotKey, int minSampleCount, String reason) {
            return new DriftEvaluationMlOutcome(
                    "INSUFFICIENT_DATA", slotKey, null, false, false, 0, minSampleCount, null, List.of(), null, reason
            );
        }

        public static DriftEvaluationMlOutcome unavailable(String reason) {
            return new DriftEvaluationMlOutcome(
                    "INSUFFICIENT_DATA", null, null, false, false, 0, 100, null, List.of(), null, reason
            );
        }
    }
}
