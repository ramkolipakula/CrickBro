package com.crickbro.intelligence;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Reports ML inference dependency status on /actuator/health without exposing
 * internal URLs, credentials, or raw exception details.
 * When crickbro.ml.enabled=false, reports UP with mode=HEURISTIC_ONLY so core
 * application readiness is not degraded.
 */
@Component("ml")
public class MlHealthIndicator implements HealthIndicator {

    private final MlInferenceClient mlInferenceClient;

    public MlHealthIndicator(MlInferenceClient mlInferenceClient) {
        this.mlInferenceClient = mlInferenceClient;
    }

    @Override
    public Health health() {
        if (!mlInferenceClient.isEnabled()) {
            return Health.up()
                    .withDetail("mlEnabled", false)
                    .withDetail("mode", "HEURISTIC_ONLY")
                    .build();
        }
        boolean circuitOpen = mlInferenceClient.isCircuitOpen();
        if (circuitOpen) {
            return Health.down()
                    .withDetail("mlEnabled", true)
                    .withDetail("circuitOpen", true)
                    .build();
        }
        boolean reachable = mlInferenceClient.probeHealth();
        if (reachable) {
            return Health.up()
                    .withDetail("mlEnabled", true)
                    .withDetail("circuitOpen", false)
                    .build();
        }
        return Health.down()
                .withDetail("mlEnabled", true)
                .withDetail("circuitOpen", false)
                .build();
    }
}
