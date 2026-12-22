package com.crickbro.intelligence;

import com.crickbro.cricketdata.CricketDataCacheService;
import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchCentre;
import com.crickbro.domain.MatchState;
import com.crickbro.intelligence.BowlingAllocationPredictor.AllocationPredictionResult;
import com.crickbro.intelligence.IntelligenceModels.BowlingMlSummary;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import com.crickbro.intelligence.IntelligenceModels.ModelSource;
import com.crickbro.intelligence.IntelligenceModels.TacticalIntelligenceReport;
import com.crickbro.intelligence.IntelligenceModels.WinProbabilityReport;
import com.crickbro.intelligence.KeyOverAnalyzer.KeyOverAnalysisResult;
import com.crickbro.intelligence.MlInferenceClient.BowlingAllocationMlOutcome;
import com.crickbro.intelligence.MlInferenceClient.MlInferenceOutcome;
import com.crickbro.service.MatchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class MatchIntelligenceService {

    private final CricketDataCacheService cricketDataCacheService;
    private final MatchService matchService;
    private final BowlingQuotaCalculator quotaCalculator;
    private final BowlingAllocationPredictor allocationPredictor;
    private final KeyOverAnalyzer keyOverAnalyzer;
    private final WinProbabilityService winProbabilityService;
    private final MlInferenceClient mlInferenceClient;
    private final MlPredictionPersistenceService predictionPersistenceService;
    @Autowired(required = false)
    private ModelRegistrySyncService registrySyncService;

    public MatchIntelligenceService(
            CricketDataCacheService cricketDataCacheService,
            MatchService matchService,
            BowlingQuotaCalculator quotaCalculator,
            BowlingAllocationPredictor allocationPredictor,
            KeyOverAnalyzer keyOverAnalyzer,
            WinProbabilityService winProbabilityService
    ) {
        this(cricketDataCacheService, matchService, quotaCalculator, allocationPredictor,
                keyOverAnalyzer, winProbabilityService, null, null);
    }

    @Autowired
    public MatchIntelligenceService(
            CricketDataCacheService cricketDataCacheService,
            MatchService matchService,
            BowlingQuotaCalculator quotaCalculator,
            BowlingAllocationPredictor allocationPredictor,
            KeyOverAnalyzer keyOverAnalyzer,
            WinProbabilityService winProbabilityService,
            @Autowired(required = false) MlInferenceClient mlInferenceClient,
            @Autowired(required = false) MlPredictionPersistenceService predictionPersistenceService
    ) {
        this.cricketDataCacheService = cricketDataCacheService;
        this.matchService = matchService;
        this.quotaCalculator = quotaCalculator;
        this.allocationPredictor = allocationPredictor;
        this.keyOverAnalyzer = keyOverAnalyzer;
        this.winProbabilityService = winProbabilityService;
        this.mlInferenceClient = mlInferenceClient;
        this.predictionPersistenceService = predictionPersistenceService;
    }

    public TacticalIntelligenceReport analyzeLiveMatch(String providerMatchId) {
        NormalizedMatchCentre centre = cricketDataCacheService.getMatchCentre(providerMatchId, false);
        MatchSituation situation = quotaCalculator.fromMatchCentre(centre);
        return analyzeSituation(situation);
    }

    public TacticalIntelligenceReport analyzeLocalMatch(UUID matchId) {
        MatchState state = matchService.reconstructState(matchId);
        MatchSituation situation = quotaCalculator.fromLocalMatchState(state);
        return analyzeSituationWithLocalState(state, situation);
    }

    public TacticalIntelligenceReport analyzeSituation(MatchSituation situation) {
        return analyzeSituationWithLocalState(null, situation);
    }

    private TacticalIntelligenceReport analyzeSituationWithLocalState(MatchState state, MatchSituation situation) {
        WinProbabilityReport winProb = resolveWinProbability(state, situation);
        if (predictionPersistenceService != null) {
            predictionPersistenceService.persistPrediction(situation.matchId(), situation.inningsNumber(), winProb);
        }
        AllocationPredictionResult allocation = allocationPredictor.predict(situation);
        BowlingMlSummary bowlingMl = resolveBowlingMlSummary(situation);
        KeyOverAnalysisResult keyOverResult = keyOverAnalyzer.analyze(situation, allocation);

        return new TacticalIntelligenceReport(
                situation.matchId(),
                situation.matchTitle(),
                situation.dataSource(),
                allocation.confidence(),
                allocation.confidenceReason(),
                winProb,
                situation.bowlers(),
                allocation.allocations(),
                keyOverResult.keyOver(),
                keyOverResult.projections(),
                keyOverResult.tacticalExplanation(),
                Instant.now(),
                winProb.modelSource(),
                winProb.modelVersion(),
                winProb.fallbackUsed(),
                bowlingMl
        );
    }

    private BowlingMlSummary resolveBowlingMlSummary(MatchSituation situation) {
        if (mlInferenceClient == null || !mlInferenceClient.isEnabled()) {
            return null;
        }
        if (registrySyncService != null && registrySyncService.isDegradedFallbackActive()) {
            String reason = registrySyncService.getLastFailureReason() != null
                    ? registrySyncService.getLastFailureReason()
                    : "ML registry integrity/rollback failure active";
            return new BowlingMlSummary(
                    ModelSource.HEURISTIC_FALLBACK,
                    "UNAVAILABLE",
                    null,
                    null,
                    null,
                    "UNAVAILABLE",
                    List.of(),
                    null,
                    true,
                    "ML unavailable (" + reason + "); Stage 1 BowlingAllocationPredictor priors remain authoritative."
            );
        }
        BowlingAllocationMlOutcome outcome = mlInferenceClient.predictBowlingAllocation(situation);
        if (registrySyncService != null && outcome.source() != ModelSource.SERVICE_UNAVAILABLE) {
            String fmt = situation.format() != null ? situation.format().name() : "T20";
            registrySyncService.onObservedModelVersion(
                    ModelRegistrySyncService.canonicalSlotKey("bowling_imitation", fmt, null, null),
                    outcome.imitationModelVersion()
            );
            registrySyncService.onObservedModelVersion(
                    ModelRegistrySyncService.canonicalSlotKey("bowling_outcome", fmt, null, null),
                    outcome.outcomeModelVersion()
            );
        }
        boolean fallbackUsed = outcome.source() != ModelSource.PYTHON_ML;
        return new BowlingMlSummary(
                outcome.source(),
                outcome.imitationStatus(),
                outcome.imitationTopRole(),
                outcome.imitationEntropy(),
                outcome.imitationModelVersion(),
                outcome.outcomeStatus(),
                outcome.outcomeEstimates(),
                outcome.outcomeModelVersion(),
                fallbackUsed,
                outcome.message()
        );
    }

    private WinProbabilityReport resolveWinProbability(MatchState state, MatchSituation situation) {
        if (mlInferenceClient == null || !mlInferenceClient.isEnabled()) {
            return state != null
                    ? winProbabilityService.evaluateLocalState(state, situation)
                    : winProbabilityService.evaluate(situation);
        }

        if (registrySyncService != null && registrySyncService.isDegradedFallbackActive()) {
            return buildHeuristicOrUnavailableFallback(
                    state,
                    situation,
                    registrySyncService.getLastFailureReason() != null
                            ? registrySyncService.getLastFailureReason()
                            : "ML registry integrity/rollback failure active"
            );
        }

        int priorLead = computePriorLead(state);
        MlInferenceOutcome outcome = mlInferenceClient.predictWinProbability(situation, priorLead);

        if (outcome.source() == ModelSource.PYTHON_ML && outcome.battingWinProb() != null && outcome.bowlingWinProb() != null) {
            if (registrySyncService != null) {
                String fmt = situation.format() != null ? situation.format().name() : "T20";
                registrySyncService.onObservedModelVersion(
                        ModelRegistrySyncService.canonicalSlotKey("win_probability", fmt, null, null),
                        outcome.modelVersion()
                );
            }
            double batPct = Math.round(outcome.battingWinProb() * 1000.0) / 10.0;
            double bowlPct = Math.round(outcome.bowlingWinProb() * 1000.0) / 10.0;
            Double drawPct = outcome.drawProb() != null ? Math.round(outcome.drawProb() * 1000.0) / 10.0 : null;
            return new WinProbabilityReport(
                    batPct,
                    bowlPct,
                    drawPct,
                    0.0,
                    List.of(),
                    List.of(),
                    "Python ML calibrated Win Probability (" + outcome.modelVersion() + ")",
                    "Evaluated out-of-sample ECE: " + outcome.calibrationEce(),
                    ModelSource.PYTHON_ML,
                    outcome.modelVersion(),
                    false,
                    outcome.calibrationEce()
            );
        }

        if (outcome.source() == ModelSource.INSUFFICIENT_DATA) {
            return new WinProbabilityReport(
                    0.0,
                    0.0,
                    null,
                    0.0,
                    List.of(),
                    List.of(),
                    "Insufficient data for ML prediction.",
                    outcome.message(),
                    ModelSource.INSUFFICIENT_DATA,
                    outcome.modelVersion(),
                    false,
                    null
            );
        }

        // SERVICE_UNAVAILABLE: use Stage 1 heuristic ONLY if heuristic has sufficient valid data
        return buildHeuristicOrUnavailableFallback(state, situation, outcome.message());
    }

    private WinProbabilityReport buildHeuristicOrUnavailableFallback(
            MatchState state,
            MatchSituation situation,
            String reason
    ) {
        if (hasValidHeuristicData(situation)) {
            WinProbabilityReport base = state != null
                    ? winProbabilityService.evaluateLocalState(state, situation)
                    : winProbabilityService.evaluate(situation);
            return new WinProbabilityReport(
                    base.battingWinProbability(),
                    base.bowlingWinProbability(),
                    base.drawProbability(),
                    base.pressureIndex(),
                    base.trend(),
                    base.turningPoints(),
                    base.modelNote(),
                    "Python ML unavailable (" + reason + "); using Stage 1 heuristic fallback.",
                    ModelSource.HEURISTIC_FALLBACK,
                    null,
                    true,
                    null
            );
        }

        return new WinProbabilityReport(
                0.0,
                0.0,
                null,
                0.0,
                List.of(),
                List.of(),
                "ML inference service unavailable and insufficient data for heuristic fallback.",
                reason,
                ModelSource.SERVICE_UNAVAILABLE,
                null,
                false,
                null
        );
    }

    private boolean hasValidHeuristicData(MatchSituation situation) {
        if (situation == null || situation.format() == null || situation.legalBalls() < 0) {
            return false;
        }
        if (situation.format() != MatchFormat.TEST && situation.inningsNumber() == 2 && situation.target() == null) {
            return false;
        }
        return true;
    }

    private int computePriorLead(MatchState state) {
        if (state == null || state.format() != MatchFormat.TEST) {
            return 0;
        }
        int innNum = state.currentInningsNumber();
        if (innNum == 2) {
            return -state.innings(1).totalRuns();
        }
        if (innNum >= 3) {
            String batTeam = state.currentInnings().battingTeam();
            int batTotal = 0;
            int bowlTotal = 0;
            for (int prev = 1; prev < innNum; prev++) {
                var prevInn = state.innings(prev);
                if (prevInn != null) {
                    if (prevInn.battingTeam().equals(batTeam)) {
                        batTotal += prevInn.totalRuns();
                    } else {
                        bowlTotal += prevInn.totalRuns();
                    }
                }
            }
            return batTotal - bowlTotal;
        }
        return 0;
    }
}
