package com.crickbro.intelligence;

import com.crickbro.intelligence.MlInferenceClient.RegistryHealthOutcome;
import com.crickbro.intelligence.MlInferenceClient.RegistryRefreshOutcome;
import com.crickbro.intelligence.MlInferenceClient.RegistryRollbackMlRequest;
import com.crickbro.intelligence.MlInferenceClient.RegistryRollbackOutcome;
import com.crickbro.intelligence.MlInferenceClient.RegistrySlotSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Synchronizes Spring Boot ML metadata/cache state with the Phase 20 Python multi-slot
 * ModelRegistry, invalidates caches on registry generation or version changes, and
 * orchestrates < 5s multi-instance rollback with fail-closed recovery.
 */
@Service
public class ModelRegistrySyncService {

    private static final Logger log = LoggerFactory.getLogger(ModelRegistrySyncService.class);
    private static final Set<String> SUPPORTED_FAMILIES = Set.of(
            "win_probability", "bowling_imitation", "bowling_outcome", "player_forecast"
    );
    private static final Set<String> SUPPORTED_FORMATS = Set.of("T20", "ODI", "TEST");

    private final MlInferenceClient mlInferenceClient;
    private final CacheManager cacheManager;
    private final List<String> replicaBaseUrls;
    private final long convergenceTimeoutMs;
    private final long pollIntervalMs;
    private final Clock clock;

    private final AtomicLong lastObservedGeneration = new AtomicLong(-1L);
    private final ConcurrentMap<String, String> lastObservedSlotVersions = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, RegistrySlotSummary> cachedSlots = new ConcurrentHashMap<>();
    private final AtomicLong cacheEpoch = new AtomicLong(0L);
    private final AtomicBoolean degradedFallbackActive = new AtomicBoolean(false);
    private final AtomicReference<String> lastFailureReason = new AtomicReference<>(null);
    private final CopyOnWriteArrayList<Runnable> invalidationListeners = new CopyOnWriteArrayList<>();

    @Autowired
    public ModelRegistrySyncService(
            MlInferenceClient mlInferenceClient,
            @Autowired(required = false) CacheManager cacheManager,
            @Value("${crickbro.ml.replica-base-urls:}") String rawReplicaBaseUrls,
            @Value("${crickbro.ml.rollback-convergence-timeout-ms:4000}") long convergenceTimeoutMs
    ) {
        this(
                mlInferenceClient,
                cacheManager,
                parseReplicaUrls(rawReplicaBaseUrls),
                convergenceTimeoutMs,
                40L,
                Clock.systemUTC()
        );
    }

    public ModelRegistrySyncService(
            MlInferenceClient mlInferenceClient,
            CacheManager cacheManager,
            List<String> replicaBaseUrls,
            long convergenceTimeoutMs,
            long pollIntervalMs,
            Clock clock
    ) {
        this.mlInferenceClient = mlInferenceClient;
        this.cacheManager = cacheManager;
        this.replicaBaseUrls = replicaBaseUrls != null ? List.copyOf(replicaBaseUrls) : List.of();
        this.convergenceTimeoutMs = Math.max(200L, Math.min(4800L, convergenceTimeoutMs));
        this.pollIntervalMs = Math.max(10L, Math.min(250L, pollIntervalMs));
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    private static List<String> parseReplicaUrls(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .distinct()
                .toList();
    }

    public void addInvalidationListener(Runnable listener) {
        if (listener != null) {
            invalidationListeners.addIfAbsent(listener);
        }
    }

    public long getCacheEpoch() {
        return cacheEpoch.get();
    }

    public long getLastObservedGeneration() {
        return lastObservedGeneration.get();
    }

    public boolean isDegradedFallbackActive() {
        return degradedFallbackActive.get();
    }

    public String getLastFailureReason() {
        return lastFailureReason.get();
    }

    public Map<String, RegistrySlotSummary> getCachedSlots() {
        return Map.copyOf(cachedSlots);
    }

    public void evictModelCaches() {
        cachedSlots.clear();
        cacheEpoch.incrementAndGet();
        if (cacheManager != null) {
            for (String cacheName : cacheManager.getCacheNames()) {
                Cache cache = cacheManager.getCache(cacheName);
                if (cache != null) {
                    cache.clear();
                }
            }
        }
        for (Runnable listener : invalidationListeners) {
            try {
                listener.run();
            } catch (Exception ex) {
                log.debug("Model cache invalidation listener failed: {}", ex.getMessage());
            }
        }
    }

    public boolean onObservedModelVersion(String slotKey, String observedVersion) {
        if (slotKey == null || slotKey.isBlank()) {
            return false;
        }
        String prev = lastObservedSlotVersions.get(slotKey);
        if (observedVersion == null || observedVersion.isBlank()) {
            if (prev != null) {
                lastObservedSlotVersions.remove(slotKey);
                evictModelCaches();
                return true;
            }
            return false;
        }
        if (!observedVersion.equals(prev)) {
            lastObservedSlotVersions.put(slotKey, observedVersion);
            evictModelCaches();
            return true;
        }
        return false;
    }

    public String resolveActiveSlotVersionOrNone(String modelFamily, String format, String task, String horizon) {
        String key = canonicalSlotKey(modelFamily, format, task, horizon);
        RegistrySlotSummary slot = cachedSlots.get(key);
        if (slot != null && slot.version() != null && !slot.version().isBlank()) {
            return slot.version();
        }
        String tracked = lastObservedSlotVersions.get(key);
        return (tracked != null && !tracked.isBlank()) ? tracked : "none";
    }

    public RegistryStatusReport syncHealth() {
        if (mlInferenceClient == null || !mlInferenceClient.isEnabled()) {
            degradedFallbackActive.set(false);
            lastFailureReason.set(null);
            return new RegistryStatusReport(
                    false, "HEURISTIC_ONLY", "OK", 0L, Map.of(),
                    false, cacheEpoch.get(), null
            );
        }

        RegistryHealthOutcome health = mlInferenceClient.fetchRegistryHealth();
        if (!health.reachable() || !health.httpOk() || !health.isHealthy()) {
            degradedFallbackActive.set(true);
            String reason = health.message() != null
                    ? health.message()
                    : ("FAILED".equalsIgnoreCase(health.integrityStatus())
                            ? "ML artifact integrity verification failed."
                            : "Python ML service unhealthy or unreachable.");
            lastFailureReason.set(reason);
            evictModelCaches();
            return new RegistryStatusReport(
                    true, "DEGRADED", health.integrityStatus(),
                    health.registryGeneration(), health.slots(),
                    true, cacheEpoch.get(), reason
            );
        }

        applyHealthySnapshot(health.registryGeneration(), health.slots());
        return new RegistryStatusReport(
                true, "OK", health.integrityStatus(),
                health.registryGeneration(), health.slots(),
                false, cacheEpoch.get(), null
        );
    }

    public RegistryRefreshResult triggerRefresh() {
        if (mlInferenceClient == null || !mlInferenceClient.isEnabled()) {
            return new RegistryRefreshResult(
                    "UNAVAILABLE", 0L, "OK", Map.of(),
                    true, cacheEpoch.get(), "Python ML integration is disabled; Stage 1 deterministic fallback active."
            );
        }

        List<String> targets = resolveInstanceUrls();
        if (targets.isEmpty()) {
            degradedFallbackActive.set(true);
            evictModelCaches();
            return new RegistryRefreshResult(
                    "FAILED", lastObservedGeneration.get(), "FAILED", Map.of(),
                    true, cacheEpoch.get(), "No configured ML base URL."
            );
        }

        RegistryRefreshOutcome primaryOutcome = mlInferenceClient.triggerRegistryRefreshAt(targets.get(0));
        if (!primaryOutcome.success()) {
            degradedFallbackActive.set(true);
            lastFailureReason.set(primaryOutcome.reason());
            evictModelCaches();
            return new RegistryRefreshResult(
                    "FAILED", primaryOutcome.registryGeneration(), primaryOutcome.integrityStatus(),
                    primaryOutcome.slots(), true, cacheEpoch.get(), primaryOutcome.reason()
            );
        }

        for (int i = 1; i < targets.size(); i++) {
            RegistryRefreshOutcome rep = mlInferenceClient.triggerRegistryRefreshAt(targets.get(i));
            if (!rep.success()) {
                degradedFallbackActive.set(true);
                lastFailureReason.set(rep.reason());
                evictModelCaches();
                return new RegistryRefreshResult(
                        "DEGRADED", primaryOutcome.registryGeneration(), rep.integrityStatus(),
                        primaryOutcome.slots(), true, cacheEpoch.get(),
                        "Replica registry refresh failed: " + (rep.reason() != null ? rep.reason() : "error")
                );
            }
        }

        applyHealthySnapshot(primaryOutcome.registryGeneration(), primaryOutcome.slots());
        return new RegistryRefreshResult(
                primaryOutcome.status(), primaryOutcome.registryGeneration(), primaryOutcome.integrityStatus(),
                primaryOutcome.slots(), false, cacheEpoch.get(), primaryOutcome.reason()
        );
    }

    public RollbackOrchestrationResult orchestrateRollback(RollbackCommand cmd) {
        if (cmd == null) {
            throw new IllegalArgumentException("Rollback request body is required.");
        }
        String family = cmd.modelFamily() != null ? cmd.modelFamily().trim().toLowerCase(Locale.ROOT) : "";
        String format = cmd.format() != null ? cmd.format().trim().toUpperCase(Locale.ROOT) : "";
        if (!SUPPORTED_FAMILIES.contains(family)) {
            throw new IllegalArgumentException("Unsupported modelFamily: " + family);
        }
        if (!SUPPORTED_FORMATS.contains(format)) {
            throw new IllegalArgumentException("Unsupported format: " + format);
        }
        String task = cmd.task() != null && !cmd.task().isBlank() ? cmd.task().trim().toUpperCase(Locale.ROOT) : null;
        String horizon = cmd.horizon() != null && !cmd.horizon().isBlank() ? cmd.horizon().trim().toUpperCase(Locale.ROOT) : null;
        if ("player_forecast".equals(family) && (task == null || horizon == null)) {
            throw new IllegalArgumentException("player_forecast rollback requires task and horizon.");
        }

        String slotKey = canonicalSlotKey(family, format, task, horizon);

        if (mlInferenceClient == null || !mlInferenceClient.isEnabled()) {
            return new RollbackOrchestrationResult(
                    "ROLLBACK_FAILED", slotKey, null, null,
                    Math.max(0L, lastObservedGeneration.get()), "STAGE1_FALLBACK",
                    false, 0L, 0, resolveInstanceUrls().size(),
                    true, "Python ML integration is disabled; Stage 1 deterministic fallback remains active."
            );
        }

        List<String> targets = resolveInstanceUrls();
        long tStart = clock.millis();

        RegistryRollbackOutcome primary = mlInferenceClient.triggerRollbackAt(
                targets.get(0),
                new RegistryRollbackMlRequest(family, format, task, horizon, cmd.targetVersion())
        );
        if (!primary.success()) {
            long elapsedMs = Math.max(0L, clock.millis() - tStart);
            degradedFallbackActive.set(true);
            String failMsg = primary.reason() != null ? primary.reason() : "Rollback rejected by ML service.";
            lastFailureReason.set(failMsg);
            evictModelCaches();
            return new RollbackOrchestrationResult(
                    "ROLLBACK_FAILED", slotKey, null, primary.previousVersion(),
                    primary.registryGeneration(), "STAGE1_FALLBACK",
                    true, elapsedMs, 0, targets.size(), true, failMsg
            );
        }

        String expectedVersion = primary.activeVersion();
        long minGeneration = primary.registryGeneration();
        long deadline = tStart + convergenceTimeoutMs;

        boolean[] converged = new boolean[targets.size()];
        boolean[] refreshNudged = new boolean[targets.size()];
        Map<String, RegistrySlotSummary> latestSlots = Map.of();
        long latestGen = minGeneration;

        while (true) {
            int convergedCount = 0;
            for (int i = 0; i < targets.size(); i++) {
                RegistryHealthOutcome health = mlInferenceClient.fetchRegistryHealthAt(targets.get(i));
                if (!health.reachable() || !health.httpOk()) {
                    converged[i] = false;
                    continue;
                }
                if (!health.isHealthy() || "FAILED".equalsIgnoreCase(health.integrityStatus())) {
                    long elapsedMs = Math.max(0L, clock.millis() - tStart);
                    degradedFallbackActive.set(true);
                    String failMsg = "Instance reported integrity failure during rollback convergence; Stage 1 fallback activated.";
                    lastFailureReason.set(failMsg);
                    evictModelCaches();
                    return new RollbackOrchestrationResult(
                            "ROLLBACK_FAILED", slotKey, null, primary.previousVersion(),
                            health.registryGeneration(), "STAGE1_FALLBACK",
                            true, elapsedMs, convergedCount, targets.size(), true, failMsg
                    );
                }
                RegistrySlotSummary slot = health.slots().get(slotKey);
                String observedVer = slot != null ? slot.version() : null;
                boolean genOk = health.registryGeneration() >= minGeneration;
                boolean verMatches = Objects.equals(expectedVersion, observedVer);
                if (genOk && verMatches) {
                    converged[i] = true;
                    convergedCount++;
                    if (i == 0) {
                        latestSlots = health.slots();
                        latestGen = health.registryGeneration();
                    }
                } else {
                    converged[i] = false;
                    if (!refreshNudged[i]) {
                        refreshNudged[i] = true;
                        mlInferenceClient.triggerRegistryRefreshAt(targets.get(i));
                    }
                }
            }

            if (convergedCount == targets.size()) {
                long elapsedMs = Math.max(0L, clock.millis() - tStart);
                applyHealthySnapshot(latestGen, latestSlots);
                degradedFallbackActive.set(false);
                lastFailureReason.set(null);
                return new RollbackOrchestrationResult(
                        "ROLLED_BACK", slotKey, expectedVersion, primary.previousVersion(),
                        latestGen, expectedVersion != null ? "MODEL_ACTIVE" : "STAGE1_FALLBACK",
                        true, elapsedMs, convergedCount, targets.size(), false, null
                );
            }

            if (clock.millis() >= deadline) {
                long elapsedMs = Math.max(0L, clock.millis() - tStart);
                degradedFallbackActive.set(true);
                String failMsg = "Multi-instance rollback convergence timed out (" + convergedCount + "/" + targets.size()
                        + " instances converged within " + convergenceTimeoutMs + " ms); Stage 1 fallback active.";
                lastFailureReason.set(failMsg);
                evictModelCaches();
                return new RollbackOrchestrationResult(
                        "ROLLBACK_FAILED", slotKey, null, primary.previousVersion(),
                        minGeneration, "STAGE1_FALLBACK",
                        true, elapsedMs, convergedCount, targets.size(), true, failMsg
                );
            }

            try {
                Thread.sleep(pollIntervalMs);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                long elapsedMs = Math.max(0L, clock.millis() - tStart);
                degradedFallbackActive.set(true);
                evictModelCaches();
                return new RollbackOrchestrationResult(
                        "ROLLBACK_FAILED", slotKey, null, primary.previousVersion(),
                        minGeneration, "STAGE1_FALLBACK",
                        true, elapsedMs, convergedCount, targets.size(), true,
                        "Rollback convergence interrupted; Stage 1 fallback active."
                );
            }
        }
    }

    private List<String> resolveInstanceUrls() {
        List<String> urls = new ArrayList<>();
        if (mlInferenceClient != null && mlInferenceClient.getPrimaryBaseUrl() != null
                && !mlInferenceClient.getPrimaryBaseUrl().isBlank()) {
            urls.add(mlInferenceClient.getPrimaryBaseUrl());
        }
        for (String r : replicaBaseUrls) {
            if (!urls.contains(r)) {
                urls.add(r);
            }
        }
        return urls;
    }

    private void applyHealthySnapshot(long generation, Map<String, RegistrySlotSummary> slots) {
        boolean changed = generation != lastObservedGeneration.get();
        Map<String, String> incomingVersions = new LinkedHashMap<>();
        if (slots != null) {
            for (var e : slots.entrySet()) {
                if (e.getValue() != null && e.getValue().version() != null) {
                    incomingVersions.put(e.getKey(), e.getValue().version());
                }
            }
        }
        if (!incomingVersions.equals(lastObservedSlotVersions)) {
            changed = true;
        }
        lastObservedGeneration.set(generation);
        degradedFallbackActive.set(false);
        lastFailureReason.set(null);
        if (changed) {
            lastObservedSlotVersions.clear();
            lastObservedSlotVersions.putAll(incomingVersions);
            evictModelCaches();
        }
        cachedSlots.clear();
        if (slots != null) {
            cachedSlots.putAll(slots);
        }
    }

    public static String canonicalSlotKey(String modelFamily, String format, String task, String horizon) {
        String fam = modelFamily != null ? modelFamily.trim().toLowerCase(Locale.ROOT) : "win_probability";
        String fmt = format != null ? format.trim().toUpperCase(Locale.ROOT) : "T20";
        String resolvedTask = switch (fam) {
            case "win_probability" -> "WIN_PROBABILITY";
            case "bowling_imitation" -> "IMITATION";
            case "bowling_outcome" -> "OUTCOME";
            case "player_forecast" -> (task != null && !task.isBlank() ? task.trim().toUpperCase(Locale.ROOT) : "BATTING");
            default -> (task != null && !task.isBlank() ? task.trim().toUpperCase(Locale.ROOT) : "MATCH");
        };
        String resolvedHorizon = switch (fam) {
            case "win_probability" -> "MATCH";
            case "bowling_imitation", "bowling_outcome" -> "NEXT_OVER";
            case "player_forecast" -> (horizon != null && !horizon.isBlank() ? horizon.trim().toUpperCase(Locale.ROOT) : "NEXT_1_MATCH");
            default -> (horizon != null && !horizon.isBlank() ? horizon.trim().toUpperCase(Locale.ROOT) : "MATCH");
        };
        return fam + ":" + fmt + ":" + resolvedTask + ":" + resolvedHorizon;
    }

    public record RollbackCommand(
            String modelFamily,
            String format,
            String task,
            String horizon,
            String targetVersion
    ) {}

    public record RegistryStatusReport(
            boolean mlEnabled,
            String mode,
            String integrityStatus,
            long registryGeneration,
            Map<String, RegistrySlotSummary> slots,
            boolean degradedFallbackActive,
            long cacheEpoch,
            String reason
    ) {}

    public record RegistryRefreshResult(
            String status,
            long registryGeneration,
            String integrityStatus,
            Map<String, RegistrySlotSummary> slots,
            boolean degradedFallbackActive,
            long cacheEpoch,
            String reason
    ) {}

    public record RollbackOrchestrationResult(
            String status,
            String slot,
            String activeVersion,
            String previousVersion,
            long registryGeneration,
            String mode,
            boolean cacheEvicted,
            long elapsedMs,
            int instancesConverged,
            int instancesTotal,
            boolean fallbackActive,
            String reason
    ) {}
}
