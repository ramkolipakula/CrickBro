package com.crickbro.intelligence;

import com.crickbro.historical.HistoricalIngestionAuthorizationService;
import com.crickbro.intelligence.BallInsightService.BallInsightReport;
import com.crickbro.intelligence.IntelligenceModels.TacticalIntelligenceReport;
import com.crickbro.intelligence.MlInferenceClient.DriftEvaluationMlOutcome;
import com.crickbro.intelligence.MlInferenceClient.DriftEvaluationMlRequest;
import com.crickbro.intelligence.ModelDriftMonitoringService.DriftOperationalStatusDto;
import com.crickbro.intelligence.ModelRegistrySyncService.RegistryRefreshResult;
import com.crickbro.intelligence.ModelRegistrySyncService.RollbackCommand;
import com.crickbro.intelligence.ModelRegistrySyncService.RollbackOrchestrationResult;
import com.crickbro.intelligence.PlayerForecastService.PlayerForecastReport;
import com.crickbro.intelligence.TournamentIntelligenceService.TournamentEvaluationInput;
import com.crickbro.intelligence.TournamentIntelligenceService.TournamentIntelligenceReport;
import com.crickbro.intelligence.WinProbabilityEvaluator.WinProbabilityEvaluationReport;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api")
@Tag(name = "Intelligence", description = "CrickBro probabilistic tactical analysis, bowling quotas, key over detection, win probability, and backtesting calibration")
public class IntelligenceController {

    private final MatchIntelligenceService intelligenceService;
    private final WinProbabilityEvaluator winProbabilityEvaluator;
    private final BallInsightService ballInsightService;
    private final MlPredictionPersistenceService mlPredictionPersistenceService;
    @Autowired(required = false)
    private ModelCalibrationService modelCalibrationService;
    @Autowired(required = false)
    private PlayerForecastService playerForecastService;
    @Autowired(required = false)
    private TournamentIntelligenceService tournamentIntelligenceService;
    @Autowired(required = false)
    private ModelRegistrySyncService modelRegistrySyncService;
    @Autowired(required = false)
    private ModelDriftMonitoringService modelDriftMonitoringService;
    @Autowired(required = false)
    private HistoricalIngestionAuthorizationService authorizationService;

    public IntelligenceController(
            MatchIntelligenceService intelligenceService,
            WinProbabilityEvaluator winProbabilityEvaluator,
            BallInsightService ballInsightService
    ) {
        this(intelligenceService, winProbabilityEvaluator, ballInsightService, null);
    }

    @Autowired
    public IntelligenceController(
            MatchIntelligenceService intelligenceService,
            WinProbabilityEvaluator winProbabilityEvaluator,
            BallInsightService ballInsightService,
            @Autowired(required = false) MlPredictionPersistenceService mlPredictionPersistenceService
    ) {
        this.intelligenceService = intelligenceService;
        this.winProbabilityEvaluator = winProbabilityEvaluator;
        this.ballInsightService = ballInsightService;
        this.mlPredictionPersistenceService = mlPredictionPersistenceService;
    }

    @GetMapping("/live-matches/{matchId}/intelligence")
    @Operation(summary = "Analyze a live provider match situation")
    public TacticalIntelligenceReport analyzeLiveMatch(@PathVariable String matchId) {
        return intelligenceService.analyzeLiveMatch(matchId);
    }

    @GetMapping("/matches/{matchId}/intelligence")
    @Operation(summary = "Analyze a local/replayed match situation")
    public TacticalIntelligenceReport analyzeLocalMatch(@PathVariable UUID matchId) {
        return intelligenceService.analyzeLocalMatch(matchId);
    }

    @GetMapping("/live-matches/{matchId}/ball-insights")
    @Operation(summary = "Compute Why This Ball Matters, probable moves, partnerships, and fall of wickets for a live match")
    public BallInsightReport getLiveBallInsights(
            @PathVariable String matchId,
            @RequestParam(required = false) Integer over,
            @RequestParam(required = false) Integer ball,
            @RequestParam(required = false) Integer innings
    ) {
        return ballInsightService.analyzeLiveMatch(matchId, over, ball, innings);
    }

    @GetMapping("/matches/{matchId}/ball-insights")
    @Operation(summary = "Compute Why This Ball Matters, probable moves, partnerships, and fall of wickets for a local/replayed match")
    public BallInsightReport getLocalBallInsights(
            @PathVariable UUID matchId,
            @RequestParam(required = false) Integer eventSequence,
            @RequestParam(required = false) Integer innings
    ) {
        return ballInsightService.analyzeLocalMatch(matchId, eventSequence, innings);
    }

    @GetMapping("/intelligence/win-probability/evaluation")
    @Operation(summary = "Evaluate win probability model Brier score, log loss, and decile calibration against archived matches")
    public WinProbabilityEvaluationReport getWinProbabilityEvaluation(
            @RequestParam(required = false) String format
    ) {
        return winProbabilityEvaluator.evaluateArchive(format);
    }

    @PostMapping("/intelligence/win-probability/evaluate")
    @Operation(summary = "Recompute win probability backtesting calibration report against archived matches")
    public WinProbabilityEvaluationReport runWinProbabilityEvaluation(
            @RequestParam(required = false) String format
    ) {
        return winProbabilityEvaluator.evaluateArchive(format);
    }

    @GetMapping("/intelligence/ml/evaluations")
    @Operation(summary = "List persisted Stage 2 Python ML model versions and out-of-sample evaluation benchmarks")
    public List<Map<String, Object>> getMlEvaluations() {
        return mlPredictionPersistenceService != null ? mlPredictionPersistenceService.listModelEvaluations() : List.of();
    }

    @GetMapping("/intelligence/calibration")
    @Operation(summary = "Evaluate persisted ML predictions against decided public canonical matches with strict heuristic separation")
    public ModelCalibrationService.ModelCalibrationReport getModelCalibration(
            @RequestParam(required = false) String format,
            @RequestParam(defaultValue = "false") boolean includeHeuristicBacktest
    ) {
        if (modelCalibrationService == null) {
            return new ModelCalibrationService.ModelCalibrationReport(
                    "INSUFFICIENT_DATA",
                    "ModelCalibrationService unavailable.",
                    false,
                    "NOT_VERIFIABLE",
                    "V1-V9 matches schema lacks result_finalized_at / completed_at.",
                    false,
                    0,
                    null,
                    new ModelCalibrationService.PredictionCoverageDto(0, 0, 0, 0.0),
                    new ModelCalibrationService.ExclusionBreakdownDto(0, 0, 0, 0, 0, 0, 0, 0),
                    null,
                    List.of(),
                    null,
                    "Persisted ML calibration and heuristic backtests are strictly separated."
            );
        }
        return modelCalibrationService.getCalibrationReport(format, includeHeuristicBacktest);
    }

    @GetMapping("/intelligence/player-forecast")
    @Operation(summary = "Forecast player batting or bowling output with independent eligibility and Stage 1 deterministic fallback")
    public ResponseEntity<PlayerForecastReport> getPlayerForecast(
            @RequestParam String playerName,
            @RequestParam(defaultValue = "T20") String format,
            @RequestParam(defaultValue = "BATTING") String task,
            @RequestParam(defaultValue = "NEXT_1_MATCH") String horizon
    ) {
        PlayerForecastReport report = playerForecastService != null
                ? playerForecastService.forecastForPlayer(playerName, format, task, horizon)
                : new PlayerForecastReport(
                        "UNAVAILABLE", "UNAVAILABLE", playerName, format, task, horizon,
                        0, 0, null, null, null, null, false,
                        "PlayerForecastService unavailable.",
                        "Stage 1 deterministic historical per-innings average; not an ML prediction or guarantee."
                );
        String modelVersion = report.modelVersion() != null && !report.modelVersion().isBlank()
                ? report.modelVersion()
                : "none";
        return ResponseEntity.ok()
                .header("X-Model-Source", report.source())
                .header("X-Model-Version", modelVersion)
                .body(report);
    }

    @GetMapping("/intelligence/tournament/{seriesId}")
    @Operation(summary = "Retrieve Stage 1 deterministic standings and gated probabilistic tournament projections")
    public ResponseEntity<TournamentIntelligenceReport> getTournamentIntelligence(
            @PathVariable UUID seriesId,
            @RequestParam(required = false) String season
    ) {
        TournamentIntelligenceReport report = tournamentIntelligenceService != null
                ? tournamentIntelligenceService.getTournamentIntelligence(seriesId, season)
                : new TournamentIntelligenceReport(
                        "UNAVAILABLE", "UNAVAILABLE", seriesId.toString(), null, null,
                        List.of(), false, false, "UNAVAILABLE", "TournamentIntelligenceService unavailable.",
                        "UNAVAILABLE", "UNAVAILABLE", "TournamentIntelligenceService unavailable.",
                        null, null, List.of(), List.of(), true,
                        "Stage 1 standings reflect completed matches only."
                );
        return ResponseEntity.ok()
                .header("X-Model-Source", report.source())
                .header("X-Model-Version", resolveTournamentModelVersion(report))
                .body(report);
    }

    @PostMapping("/intelligence/tournament/simulate")
    @Operation(summary = "Evaluate deterministic standings and gated probabilistic tournament simulation with explicit rules and fixtures")
    public ResponseEntity<TournamentIntelligenceReport> simulateTournamentIntelligence(
            @RequestBody TournamentEvaluationInput request
    ) {
        TournamentIntelligenceReport report = tournamentIntelligenceService != null
                ? tournamentIntelligenceService.evaluateTournamentIntelligence(request)
                : new TournamentIntelligenceReport(
                        "UNAVAILABLE", "UNAVAILABLE", request != null ? request.competitionId() : null,
                        null, null, List.of(), false, false, "UNAVAILABLE", "TournamentIntelligenceService unavailable.",
                        "UNAVAILABLE", "UNAVAILABLE", "TournamentIntelligenceService unavailable.",
                        null, null, List.of(), List.of(), true,
                        "Stage 1 standings reflect completed matches only."
                );
        return ResponseEntity.ok()
                .header("X-Model-Source", report.source())
                .header("X-Model-Version", resolveTournamentModelVersion(report))
                .body(report);
    }

    @GetMapping("/intelligence/ml/drift")
    @Operation(summary = "Read-only ML PSI drift investigation status and V1-V10 calibration timing caveats")
    public DriftOperationalStatusDto getMlDriftStatus(
            @RequestParam(required = false) String modelFamily,
            @RequestParam(required = false) String format,
            @RequestParam(required = false) String task,
            @RequestParam(required = false) String horizon
    ) {
        if (modelDriftMonitoringService == null) {
            return new DriftOperationalStatusDto(
                    "INSUFFICIENT_DATA",
                    ModelRegistrySyncService.canonicalSlotKey(modelFamily, format, task, horizon),
                    null,
                    false,
                    "OK",
                    0L,
                    false,
                    false,
                    0,
                    100,
                    null,
                    "NOT_VERIFIABLE",
                    "V1-V10 matches schema lacks result_finalized_at / completed_at.",
                    List.of(),
                    List.of(),
                    null,
                    "ModelDriftMonitoringService unavailable.",
                    "PSI >= 0.20 triggers investigation only and never auto-demotes an active model.",
                    null
            );
        }
        return modelDriftMonitoringService.getDriftStatus(modelFamily, format, task, horizon);
    }

    @PostMapping("/intelligence/ml/drift")
    @Operation(summary = "Evaluate PSI feature drift against reference baseline bins (operator-only)")
    public ResponseEntity<DriftEvaluationMlOutcome> evaluateMlDrift(
            @RequestBody DriftEvaluationMlRequest request
    ) {
        requireOperatorRole();
        if (modelDriftMonitoringService == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(DriftEvaluationMlOutcome.unavailable("ModelDriftMonitoringService unavailable."));
        }
        return ResponseEntity.ok(modelDriftMonitoringService.evaluateAndRecordDrift(request));
    }

    @PostMapping("/intelligence/ml/refresh")
    @Operation(summary = "Trigger ML registry refresh and Spring cache invalidation (operator-only)")
    public ResponseEntity<RegistryRefreshResult> refreshMlRegistry() {
        requireOperatorRole();
        if (modelRegistrySyncService == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new RegistryRefreshResult(
                            "FAILED", 0L, "FAILED", Map.of(), true, 0L,
                            "ModelRegistrySyncService unavailable."
                    ));
        }
        RegistryRefreshResult res = modelRegistrySyncService.triggerRefresh();
        HttpStatus status = switch (res.status()) {
            case "OK" -> HttpStatus.OK;
            case "UNAVAILABLE" -> HttpStatus.SERVICE_UNAVAILABLE;
            default -> HttpStatus.UNPROCESSABLE_ENTITY;
        };
        return ResponseEntity.status(status).body(res);
    }

    @PostMapping("/intelligence/ml/rollback")
    @Operation(summary = "Rollback an ML model slot across instances and evict caches (operator-only)")
    public ResponseEntity<RollbackOrchestrationResult> rollbackMlRegistry(
            @RequestBody RollbackCommand request
    ) {
        requireOperatorRole();
        if (modelRegistrySyncService == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new RollbackOrchestrationResult(
                            "ROLLBACK_FAILED", "unknown", null, null, 0L,
                            "STAGE1_FALLBACK", false, 0L, 0, 0, true,
                            "ModelRegistrySyncService unavailable."
                    ));
        }
        RollbackOrchestrationResult res = modelRegistrySyncService.orchestrateRollback(request);
        String outVersion = res.activeVersion() != null && !res.activeVersion().isBlank() ? res.activeVersion() : "none";
        HttpStatus httpStatus = "ROLLED_BACK".equalsIgnoreCase(res.status())
                ? HttpStatus.OK
                : HttpStatus.UNPROCESSABLE_ENTITY;
        return ResponseEntity.status(httpStatus)
                .header("X-Model-Source", "MODEL_ACTIVE".equals(res.mode()) ? "ML_MODEL" : "STAGE1_DETERMINISTIC_FALLBACK")
                .header("X-Model-Version", outVersion)
                .body(res);
    }

    private void requireOperatorRole() {
        if (authorizationService == null) {
            throw new AccessDeniedException("Operator authorization service unavailable.");
        }
        authorizationService.requireAuthorizedOperator();
    }

    private static String resolveTournamentModelVersion(TournamentIntelligenceReport report) {
        if (report != null
                && "ML_MODEL".equals(report.probabilisticSource())
                && report.modelVersion() != null
                && !report.modelVersion().isBlank()) {
            return report.modelVersion();
        }
        return "none";
    }
}
