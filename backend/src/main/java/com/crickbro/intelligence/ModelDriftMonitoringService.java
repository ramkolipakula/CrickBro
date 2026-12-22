package com.crickbro.intelligence;

import com.crickbro.intelligence.MlInferenceClient.DriftEvaluationMlOutcome;
import com.crickbro.intelligence.MlInferenceClient.DriftEvaluationMlRequest;
import com.crickbro.intelligence.MlInferenceClient.RegistrySlotSummary;
import com.crickbro.intelligence.ModelCalibrationService.ModelCalibrationReport;
import com.crickbro.intelligence.ModelRegistrySyncService.RegistryStatusReport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Coordinates Phase 20-B PSI drift evaluation and read-only operational status
 * reporting paired with V1-V10 ModelCalibrationService timing caveats.
 * Drift checks (even PSI > 0.20 INVESTIGATION_REQUIRED) never trigger automatic
 * model demotion or silent retraining.
 */
@Service
public class ModelDriftMonitoringService {

    private static final String HONESTY_NOTE =
            "PSI drift threshold >= 0.20 triggers investigation only and never auto-demotes an active model. "
                    + "Sample count < 100 reports INSUFFICIENT_DATA cleanly.";

    private final MlInferenceClient mlInferenceClient;
    private final ModelCalibrationService modelCalibrationService;
    private final ModelRegistrySyncService registrySyncService;
    private final ConcurrentMap<String, RecordedDriftSnapshot> latestDriftBySlot = new ConcurrentHashMap<>();

    @Autowired
    public ModelDriftMonitoringService(
            @Autowired(required = false) MlInferenceClient mlInferenceClient,
            @Autowired(required = false) ModelCalibrationService modelCalibrationService,
            @Autowired(required = false) ModelRegistrySyncService registrySyncService
    ) {
        this.mlInferenceClient = mlInferenceClient;
        this.modelCalibrationService = modelCalibrationService;
        this.registrySyncService = registrySyncService;
        if (this.registrySyncService != null) {
            this.registrySyncService.addInvalidationListener(latestDriftBySlot::clear);
        }
    }

    public DriftEvaluationMlOutcome evaluateAndRecordDrift(DriftEvaluationMlRequest req) {
        if (mlInferenceClient == null || !mlInferenceClient.isEnabled()) {
            return DriftEvaluationMlOutcome.unavailable(
                    "Python ML integration is disabled (crickbro.ml.enabled=false)."
            );
        }
        DriftEvaluationMlOutcome outcome = mlInferenceClient.evaluateDrift(req);
        if (outcome != null && outcome.slotKey() != null && !outcome.slotKey().isBlank()) {
            latestDriftBySlot.put(outcome.slotKey(), new RecordedDriftSnapshot(outcome, Instant.now()));
        }
        return outcome;
    }

    public DriftOperationalStatusDto getDriftStatus(
            String rawModelFamily,
            String rawFormat,
            String rawTask,
            String rawHorizon
    ) {
        boolean mlEnabled = mlInferenceClient != null && mlInferenceClient.isEnabled();
        String slotKey = ModelRegistrySyncService.canonicalSlotKey(rawModelFamily, rawFormat, rawTask, rawHorizon);

        RegistryStatusReport regStatus = registrySyncService != null
                ? registrySyncService.syncHealth()
                : new RegistryStatusReport(mlEnabled, mlEnabled ? "OK" : "HEURISTIC_ONLY", "OK", 0L, Map.of(), false, 0L, null);

        ModelCalibrationReport calReport = modelCalibrationService != null
                ? modelCalibrationService.getCalibrationReport(rawFormat, false)
                : null;
        String timingStatus = calReport != null ? calReport.predictionTimingStatus() : "NOT_VERIFIABLE";
        String timingNote = calReport != null
                ? calReport.predictionTimingNote()
                : "V1-V10 matches schema lacks result_finalized_at / completed_at; pre-result calibration timing is NOT_VERIFIABLE.";

        RecordedDriftSnapshot snapshot = latestDriftBySlot.get(slotKey);
        if (snapshot == null && !latestDriftBySlot.isEmpty() && rawModelFamily == null) {
            snapshot = latestDriftBySlot.values().stream()
                    .max((a, b) -> a.evaluatedAt().compareTo(b.evaluatedAt()))
                    .orElse(null);
        }

        List<SlotReadinessDto> slotDtos = regStatus.slots().values().stream()
                .map(s -> new SlotReadinessDto(
                        s.slotKey(), s.version(), s.promoted(), s.gatesPassed(), s.integrityStatus()
                ))
                .toList();

        if (snapshot == null) {
            String reason = !mlEnabled
                    ? "Python ML is disabled (crickbro.ml.enabled=false); drift telemetry unavailable, Stage 1 heuristics active."
                    : "Fewer than 100 drift observations submitted for slot " + slotKey + ".";
            return new DriftOperationalStatusDto(
                    "INSUFFICIENT_DATA",
                    slotKey,
                    null,
                    mlEnabled,
                    regStatus.integrityStatus(),
                    regStatus.registryGeneration(),
                    false,
                    false,
                    0,
                    100,
                    null,
                    timingStatus,
                    timingNote,
                    slotDtos,
                    List.of(),
                    null,
                    reason,
                    HONESTY_NOTE,
                    null
            );
        }

        DriftEvaluationMlOutcome o = snapshot.outcome();
        return new DriftOperationalStatusDto(
                o.status(),
                o.slotKey(),
                o.modelVersion(),
                mlEnabled,
                regStatus.integrityStatus(),
                regStatus.registryGeneration(),
                o.investigationRequired(),
                false,
                o.sampleCount(),
                o.minSampleCount(),
                o.maxPsi(),
                timingStatus,
                timingNote,
                slotDtos,
                o.features(),
                o.settledPerformance(),
                o.reason(),
                HONESTY_NOTE,
                snapshot.evaluatedAt()
        );
    }

    private record RecordedDriftSnapshot(DriftEvaluationMlOutcome outcome, Instant evaluatedAt) {}

    public record SlotReadinessDto(
            String slotKey,
            String version,
            boolean promoted,
            boolean gatesPassed,
            String integrityStatus
    ) {}

    public record DriftOperationalStatusDto(
            String status,
            String slotKey,
            String modelVersion,
            boolean mlEnabled,
            String integrityStatus,
            long registryGeneration,
            boolean investigationRequired,
            boolean autoDemote,
            int sampleCount,
            int minSampleCount,
            Double maxPsi,
            String predictionTimingStatus,
            String predictionTimingNote,
            List<SlotReadinessDto> slots,
            List<Map<String, Object>> features,
            Map<String, Object> settledPerformance,
            String reason,
            String honestyNote,
            Instant evaluatedAt
    ) {}
}
