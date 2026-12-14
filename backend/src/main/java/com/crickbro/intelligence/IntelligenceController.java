package com.crickbro.intelligence;

import com.crickbro.intelligence.BallInsightService.BallInsightReport;
import com.crickbro.intelligence.IntelligenceModels.TacticalIntelligenceReport;
import com.crickbro.intelligence.WinProbabilityEvaluator.WinProbabilityEvaluationReport;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
}
