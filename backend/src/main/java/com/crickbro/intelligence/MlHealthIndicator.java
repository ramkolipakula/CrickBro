package com.crickbro.intelligence;

import com.crickbro.intelligence.MlInferenceClient.RegistryHealthOutcome;
import com.crickbro.intelligence.MlInferenceClient.RegistrySlotSummary;
import com.crickbro.intelligence.ModelRegistrySyncService.RegistryStatusReport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Reports ML inference dependency and registry integrity status on /actuator/health
 * without exposing internal URLs, filesystem paths, credentials, or raw exception details.
 * Synchronizes registry generation and all active model slots via {@link ModelRegistrySyncService}
 * in a single upstream health probe when configured.
 */
@Component("ml")
public class MlHealthIndicator implements HealthIndicator {

    private final MlInferenceClient mlInferenceClient;
    private final ModelRegistrySyncService registrySyncService;

    public MlHealthIndicator(MlInferenceClient mlInferenceClient) {
        this(mlInferenceClient, null);
    }

    @Autowired
    public MlHealthIndicator(
            MlInferenceClient mlInferenceClient,
            @Autowired(required = false) ModelRegistrySyncService registrySyncService
    ) {
        this.mlInferenceClient = mlInferenceClient;
        this.registrySyncService = registrySyncService;
    }

    @Override
    public Health health() {
        if (!mlInferenceClient.isEnabled()) {
            return Health.up()
                    .withDetail("mlEnabled", false)
                    .withDetail("mode", "HEURISTIC_ONLY")
                    .build();
        }
        if (mlInferenceClient.isCircuitOpen()) {
            return Health.down()
                    .withDetail("mlEnabled", true)
                    .withDetail("circuitOpen", true)
                    .build();
        }

        if (registrySyncService != null) {
            RegistryStatusReport report = registrySyncService.syncHealth();
            Map<String, RegistrySlotSummary> slots = report.slots() != null ? report.slots() : Map.of();
            long promotedCount = slots.values().stream()
                    .filter(RegistrySlotSummary::promoted)
                    .count();
            if (report.degradedFallbackActive()
                    || "DEGRADED".equalsIgnoreCase(report.mode())
                    || "FAILED".equalsIgnoreCase(report.integrityStatus())) {
                return Health.down()
                        .withDetail("mlEnabled", true)
                        .withDetail("circuitOpen", false)
                        .withDetail("integrityStatus", report.integrityStatus())
                        .withDetail("registryGeneration", report.registryGeneration())
                        .withDetail("activeSlotCount", slots.size())
                        .build();
            }
            return Health.up()
                    .withDetail("mlEnabled", true)
                    .withDetail("circuitOpen", false)
                    .withDetail("integrityStatus", report.integrityStatus())
                    .withDetail("registryGeneration", report.registryGeneration())
                    .withDetail("activeSlotCount", slots.size())
                    .withDetail("promotedSlotCount", promotedCount)
                    .build();
        }

        RegistryHealthOutcome upstream = mlInferenceClient.fetchRegistryHealth();
        if (!upstream.reachable() || !upstream.httpOk()) {
            return Health.down()
                    .withDetail("mlEnabled", true)
                    .withDetail("circuitOpen", false)
                    .build();
        }

        long promotedCount = upstream.slots().values().stream()
                .filter(RegistrySlotSummary::promoted)
                .count();

        if (!upstream.isHealthy() || "FAILED".equalsIgnoreCase(upstream.integrityStatus())) {
            return Health.down()
                    .withDetail("mlEnabled", true)
                    .withDetail("circuitOpen", false)
                    .withDetail("integrityStatus", upstream.integrityStatus())
                    .withDetail("registryGeneration", upstream.registryGeneration())
                    .withDetail("activeSlotCount", upstream.slots().size())
                    .build();
        }

        return Health.up()
                .withDetail("mlEnabled", true)
                .withDetail("circuitOpen", false)
                .withDetail("integrityStatus", upstream.integrityStatus())
                .withDetail("registryGeneration", upstream.registryGeneration())
                .withDetail("activeSlotCount", upstream.slots().size())
                .withDetail("promotedSlotCount", promotedCount)
                .build();
    }
}
